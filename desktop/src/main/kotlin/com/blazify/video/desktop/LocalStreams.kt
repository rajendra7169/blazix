package com.blazify.video.desktop

import com.blazify.video.core.video.Stream
import com.blazify.video.core.video.StreamKind
import com.blazify.video.core.video.StreamLink
import com.blazify.video.core.video.loudnessFromList
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * A relay on this computer between VLC and the service's servers. VLC asks for a stream in one request from
 * wherever it starts to the end, and the service sends a request like that at little more than the speed the
 * video plays, so a long video waited to start and a jump sat loading. Asked for a few megabytes at a time it
 * sends as fast as the connection goes, so the relay answers VLC's one request with many of those, one after
 * another. Only this computer can reach it.
 *
 * A video the service also hands out as a list of short pieces is played from that list instead, which this
 * serves cut down to the pictures VLC should choose from: VLC plays the picture and the sound of a list as one,
 * so a jump lands at once, where two separate streams lose the sound's place on every jump. A video with no such
 * list is described to VLC the same way from its two files, picture and sound, each with the index of where its
 * stretches of time start, which the service gives with them.
 */
object LocalStreams {

    private class Source(val url: String, val size: Long, val type: String, val userAgent: String)

    /** A list or a piece of one, fetched from the service through the proxy in use. */
    private class Relayed(val url: String, val userAgent: String, val list: Boolean)

    private val sources = ConcurrentHashMap<String, Source>()
    private val relayed = ConcurrentHashMap<Long, Relayed>()
    private val relayedNames = ConcurrentHashMap<String, Long>()

    /** A video's pieces in the order they play, and which of them is playing now. */
    private class Run(val pieces: LongArray) {
        @Volatile var at = 0
    }

    private class Place(val run: Run, val index: Int)

    /** Where each piece of a video that has an end stands among its pieces, for fetching what comes next ahead. */
    private val places = ConcurrentHashMap<Long, Place>()
    private val fetchingAhead = Executors.newFixedThreadPool(FETCHERS_AHEAD) { work -> Thread(work, "pieces-ahead").apply { isDaemon = true } }
    private val lists = ConcurrentHashMap<String, String>()
    private val fetched = ConcurrentHashMap<String, String>()
    private val counter = AtomicLong()

    /** A list served here: its [address], and the tallest picture it holds by its shorter side. */
    class Listing(val address: String, val quality: Int)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .build()
    }

    private val server: HttpServer by lazy {
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/s/") { exchange -> runCatching { serve(exchange) }; exchange.close() }
            createContext("/l/") { exchange -> runCatching { serveList(exchange) }; exchange.close() }
            createContext("/v/") { exchange -> runCatching { serveRelayedList(exchange) }; exchange.close() }
            createContext("/p/") { exchange -> runCatching { serveRelayedPiece(exchange) }; exchange.close() }
            executor = Executors.newCachedThreadPool { work -> Thread(work, "local-streams").apply { isDaemon = true } }
            start()
        }
    }

    /** The address on this computer that plays [url], [size] bytes long, fetched as [userAgent]. */
    fun address(url: String, size: Long, type: String, userAgent: String): String {
        val name = counter.incrementAndGet().toString()
        sources[name] = Source(url, size, type, userAgent)
        // The few most recent are kept: a video's picture and sound, and the one before while it hands over.
        if (sources.size > KEPT) sources.keys.mapNotNull { it.toLongOrNull() }.sorted().dropLast(KEPT).forEach { sources.remove(it.toString()) }
        return "http://127.0.0.1:${server.address.port}/s/$name"
    }

    /**
     * The address on this computer of the service's list at [url], holding only the pictures in standard range
     * no taller than [maxQuality] by their shorter side, all in the first of [codecs] the list has, such as
     * "vp09": VLC can't show an HDR picture in its true colours here, and a list mixing codecs could switch
     * between them partway. Null when the list can't be fetched or holds no picture.
     */
    fun list(url: String, userAgent: String, maxQuality: Int, codecs: List<String>): Listing? {
        fetchAhead(url, userAgent)
        val text = fetched[url] ?: return null
        val (cut, quality) = cutList(text, maxQuality, codecs) ?: return null
        val name = counter.incrementAndGet().toString()
        if (lists.size >= KEPT) lists.clear()
        // Every piece comes through here, so it can be kept: VLC holds on to almost nothing behind where it plays, and
        // would fetch the same pieces again from the service at each jump back.
        lists[name] = throughHere(cut, url, userAgent)
        return Listing("http://127.0.0.1:${server.address.port}/l/$name.m3u8", quality)
    }

    /**
     * The address on this computer of a description of [video] and [audio] as one, the way the service's own site
     * plays them: each file through the relay, with where its header and its index of times are, so VLC plays the
     * two together and a jump lands in both. Null when either lacks those, or isn't the kind VLC reads this way.
     */
    fun together(video: Stream, audio: Stream, userAgent: String, durationMs: Long): String? {
        val parts = listOf(video, audio).map { stream ->
            val url = (stream.link as? StreamLink.Plain)?.url ?: return null
            val size = stream.sizeBytes?.takeIf { it > 0 } ?: return null
            val init = stream.initRange ?: return null
            val index = stream.indexRange ?: return null
            if (stream.container != "mp4") return null
            Triple(stream, address(url, size, stream.mimeType.substringBefore(';'), userAgent), init to index)
        }
        val seconds = durationMs / 1000.0
        val text = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
            append("""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011" type="static" """)
            append("""mediaPresentationDuration="PT${seconds}S" minBufferTime="PT1.5S">""").append('\n')
            append("<Period>\n")
            parts.forEach { (stream, address, ranges) ->
                val (init, index) = ranges
                val picture = stream.kind == StreamKind.VIDEO
                append("""<AdaptationSet mimeType="${stream.mimeType.substringBefore(';').trim()}" subsegmentAlignment="true">""").append('\n')
                append("""<Representation id="${stream.itag}" codecs="${stream.codecs.joinToString(",")}" bandwidth="${stream.bitrate ?: 1}"""")
                if (picture) append(""" width="${stream.width ?: 0}" height="${stream.height ?: 0}"""")
                if (!picture) stream.audioSampleRate?.let { append(""" audioSamplingRate="$it"""") }
                append(">\n")
                append("<BaseURL>").append(address).append("</BaseURL>\n")
                append("""<SegmentBase indexRange="${index.first}-${index.last}"><Initialization range="${init.first}-${init.last}"/></SegmentBase>""").append('\n')
                append("</Representation>\n</AdaptationSet>\n")
            }
            append("</Period>\n</MPD>\n")
        }
        val name = counter.incrementAndGet().toString()
        if (lists.size >= KEPT) lists.clear()
        lists[name] = text
        return "http://127.0.0.1:${server.address.port}/l/$name.mpd"
    }

    /**
     * The address VLC plays the list at [url] from: the list itself while no proxy is in use, else the list
     * through here, as VLC would go around the proxy.
     */
    fun playable(url: String, userAgent: String): String = if (AppProxy.inUse) relay(url, userAgent, list = true) else url

    /** The address VLC fetches the file at [url] from, as [playable] does for a list. */
    fun direct(url: String, userAgent: String): String = if (AppProxy.inUse) relay(url, userAgent, list = false) else url

    private fun relay(url: String, userAgent: String, list: Boolean): String =
        "http://127.0.0.1:${server.address.port}/${if (list) "v" else "p"}/${relayName(url, userAgent, list)}"

    private fun relayName(url: String, userAgent: String, list: Boolean): Long {
        val name = relayedNames.getOrPut("$list|$url") { counter.incrementAndGet().also { relayed[it] = Relayed(url, userAgent, list) } }
        // A long live broadcast names new pieces for hours; the oldest, long played, are let go.
        if (relayed.size > RELAYED_KEPT) {
            relayed.keys.sorted().take(relayed.size - RELAYED_KEPT).forEach { gone ->
                relayed.remove(gone)?.let { relayedNames.remove("${it.list}|${it.url}") }
                places.remove(gone)
            }
        }
        return name
    }

    /** Notes the order of the pieces [text], a video's list from [base], names, when it has an end: a live one has no next. */
    private fun noteOrder(text: String, base: String, userAgent: String) {
        if ("#EXT-X-ENDLIST" !in text) return
        val pieces = text.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
            .map { relayName(URI(base).resolve(it.trim()).toString(), userAgent, false) }.toList().toLongArray()
        val run = Run(pieces)
        pieces.forEachIndexed { index, name -> places[name] = Place(run, index) }
    }

    /**
     * Once the piece [name] has been handed over, fetches the next few ahead, so a short skip forward lands on what is
     * here. Each is taken up only when a fetcher is free for it: until then the player, asking for it itself, goes first.
     */
    private fun fetchAheadFrom(name: Long) {
        val place = places[name] ?: return
        for (ahead in 1..PIECES_AHEAD) {
            val index = place.index + ahead
            val next = relayed[place.run.pieces.getOrNull(index) ?: return] ?: continue
            val key = pieceKey(next.url, null)
            if (KeptPieces.has(key)) continue
            fetchingAhead.execute {
                // A jump since it was asked for may have left it behind.
                if (index - place.run.at in 1..PIECES_AHEAD && KeptPieces.claim(key)) {
                    if (runCatching { fetchWhole(next, key) }.isFailure) KeptPieces.release(key)
                }
            }
        }
    }

    private fun pieceKey(url: String, range: String?) = if (range == null || range == "bytes=0-") url else "$url|$range"

    /** Fetches a piece into what is kept, with no one waiting on it yet. */
    private fun fetchWhole(source: Relayed, key: String) {
        open(source.url, source.userAgent).use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) return KeptPieces.release(key)
            val file = KeptPieces.newFile()
            val length = body.contentLength()
            val written = file.outputStream().use { out -> body.byteStream().use { it.copyTo(out, BUFFER) } }
            if (length < 0 || written == length) {
                KeptPieces.keep(key, file, response.code, pieceHeaders(response))
            } else {
                file.delete()
                KeptPieces.release(key)
            }
        }
    }

    private fun pieceHeaders(response: Response) =
        listOf("Content-Type", "Content-Range", "Accept-Ranges").mapNotNull { name -> response.header(name)?.let { name to it } }

    /**
     * [text], a list from [base], with every address in it pointing through here: the lists a list of qualities
     * names, and the pieces, with their headers, a quality's list names.
     */
    private fun throughHere(text: String, base: String, userAgent: String): String {
        val ofLists = "#EXT-X-STREAM-INF" in text
        fun through(address: String, list: Boolean) = relay(URI(base).resolve(address.trim()).toString(), userAgent, list)
        return text.lines().joinToString("\n") { line ->
            when {
                line.isBlank() -> line
                !line.startsWith("#") -> through(line, ofLists)
                "URI=\"" in line -> URI_ATTRIBUTE.replace(line) { found ->
                    val list = line.startsWith("#EXT-X-MEDIA") || line.startsWith("#EXT-X-I-FRAME-STREAM-INF")
                    "URI=\"" + through(found.groupValues[1], list) + "\""
                }
                else -> line
            }
        }
    }

    private fun serveRelayedList(exchange: HttpExchange) {
        val source = relayed[exchange.requestURI.path.removePrefix("/v/").toLongOrNull()] ?: return exchange.sendResponseHeaders(404, -1)
        // Fetched afresh each time, as VLC asks again for a live broadcast's list to find its newest pieces.
        val text = fetch(source.url, source.userAgent) ?: return exchange.sendResponseHeaders(502, -1)
        if ("#EXT-X-STREAM-INF" !in text) noteOrder(text, source.url, source.userAgent)
        val bytes = throughHere(text, source.url, source.userAgent).encodeToByteArray()
        exchange.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun serveRelayedPiece(exchange: HttpExchange) {
        val name = exchange.requestURI.path.removePrefix("/p/").toLongOrNull()
        val source = relayed[name] ?: return exchange.sendResponseHeaders(404, -1)
        val range = exchange.requestHeaders.getFirst("Range")
        val key = pieceKey(source.url, range)
        if (name == null) return
        places[name]?.let { it.run.at = it.index }
        try {
            // On its way already: it is here in a moment, rather than fetched a second time beside it.
            val mine = KeptPieces.claim(key)
            if (!mine) KeptPieces.awaitComing(key)
            KeptPieces.get(key)?.let { kept ->
                kept.headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
                exchange.sendResponseHeaders(kept.code, kept.file.length())
                exchange.responseBody.use { out -> kept.file.inputStream().use { it.copyTo(out, BUFFER) } }
                return
            }
            var keptIt = false
            try {
            open(source.url, source.userAgent, range).use { response ->
                val headers = pieceHeaders(response)
                headers.forEach { (header, value) -> exchange.responseHeaders.add(header, value) }
                val body = response.body
                val length = body?.contentLength() ?: -1
                exchange.sendResponseHeaders(response.code, if (length >= 0) length else 0)
                if (!response.isSuccessful || body == null) return
                val file = KeptPieces.newFile()
                var keeping = runCatching { file.outputStream() }.getOrNull()
                var written = 0L
                try {
                    exchange.responseBody.use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(BUFFER)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                written += read
                                // A full disk costs the keeping of this piece, never the playing of it.
                                keeping?.let { kept ->
                                    if (runCatching { kept.write(buffer, 0, read) }.isFailure) {
                                        runCatching { kept.close() }
                                        keeping = null
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    val complete = keeping != null && (length < 0 || written == length)
                    keeping?.let { runCatching { it.close() } }
                    if (complete) {
                        KeptPieces.keep(key, file, response.code, headers)
                        keptIt = true
                    } else {
                        file.delete()
                    }
                }
            }
            } finally {
                if (mine && !keptIt) KeptPieces.release(key)
            }
        } catch (_: IOException) {
            // VLC let go of the piece, as after a jump.
        } finally {
            fetchAheadFrom(name)
        }
    }

    /** How much louder than the target the video of the list at [url] is, when that list was fetched and says. */
    fun loudness(url: String): Double? = fetched[url]?.let(::loudnessFromList)

    /** Fetches the list at [url] ahead, as the pointer rests on a video, so it starts without waiting for it. */
    fun fetchAhead(url: String, userAgent: String) {
        if (fetched.containsKey(url)) return
        fetch(url, userAgent)?.let {
            if (fetched.size >= KEPT) fetched.clear()
            fetched[url] = it
        }
    }

    private fun fetch(url: String, userAgent: String): String? =
        open(url, userAgent).use { response -> if (response.code == 200) response.body?.string() else null }

    /**
     * A request to the service, through the proxy in use if any. OkHttp names the site to a SOCKS proxy rather
     * than looking it up here first, so behind Tor even the lookups stay inside it.
     */
    private fun open(url: String, userAgent: String, range: String? = null): Response {
        val request = Request.Builder().url(url).header("User-Agent", userAgent).apply { range?.let { header("Range", it) } }.build()
        return http.newCall(request).execute()
    }

    private class Variant(val info: String, val uri: String, val quality: Int, val codecs: String, val standard: Boolean)

    /** [text] with only the pictures [list] keeps, and the tallest of them; null when none is left. */
    private fun cutList(text: String, maxQuality: Int, codecs: List<String>): Pair<String, Int>? {
        val lines = text.lines()
        val variants = mutableListOf<Variant>()
        val rest = mutableListOf<String>()
        var at = 0
        while (at < lines.size) {
            val line = lines[at]
            if (line.startsWith("#EXT-X-STREAM-INF") && at + 1 < lines.size) {
                val size = Regex("RESOLUTION=(\\d+)x(\\d+)").find(line)?.groupValues
                val quality = size?.let { minOf(it[1].toInt(), it[2].toInt()) } ?: 0
                val range = Regex("VIDEO-RANGE=([A-Z]+)").find(line)?.groupValues?.get(1) ?: "SDR"
                val codec = Regex("CODECS=\"([^\"]*)\"").find(line)?.groupValues?.get(1).orEmpty()
                // Its captions are the app's to draw, so the list's own are left out.
                variants += Variant(line.replace(Regex(",SUBTITLES=\"[^\"]*\""), ""), lines[at + 1], quality, codec, range == "SDR")
                at += 2
                continue
            }
            if (line.isNotBlank() && !(line.startsWith("#EXT-X-MEDIA") && "TYPE=SUBTITLES" in line)) rest += line
            at++
        }
        val standard = variants.filter { it.standard }.ifEmpty { variants }
        val codec = codecs.firstOrNull { wanted -> standard.any { it.codecs.startsWith(wanted) } }
        val ofCodec = if (codec == null) standard else standard.filter { it.codecs.startsWith(codec) }
        val kept = ofCodec.filter { it.quality <= maxQuality }.ifEmpty { listOfNotNull(ofCodec.minByOrNull { it.quality }) }
        if (kept.isEmpty()) return null
        val cut = (rest + kept.flatMap { listOf(it.info, it.uri) }).joinToString("\n", postfix = "\n")
        return cut to kept.maxOf { it.quality }
    }

    private fun serveList(exchange: HttpExchange) {
        val path = exchange.requestURI.path.removePrefix("/l/")
        val text = lists[path.substringBeforeLast('.')] ?: return exchange.sendResponseHeaders(404, -1)
        val bytes = text.encodeToByteArray()
        exchange.responseHeaders.add("Content-Type", if (path.endsWith(".mpd")) "application/dash+xml" else "application/vnd.apple.mpegurl")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun serve(exchange: HttpExchange) {
        val source = sources[exchange.requestURI.path.removePrefix("/s/")] ?: return exchange.sendResponseHeaders(404, -1)
        val asked = exchange.requestHeaders.getFirst("Range")
        val (from, to) = range(asked, source.size)
        if (from >= source.size || from > to) {
            exchange.responseHeaders.add("Content-Range", "bytes */${source.size}")
            return exchange.sendResponseHeaders(416, -1)
        }
        exchange.responseHeaders.add("Content-Type", source.type)
        exchange.responseHeaders.add("Accept-Ranges", "bytes")
        if (asked != null) exchange.responseHeaders.add("Content-Range", "bytes $from-$to/${source.size}")
        exchange.sendResponseHeaders(if (asked != null) 206 else 200, to - from + 1)
        val out = exchange.responseBody
        val buffer = ByteArray(BUFFER)
        var at = from
        try {
            while (at <= to) {
                val end = minOf(at + PIECE - 1, to)
                open(source.url, source.userAgent, "bytes=$at-$end").use { piece ->
                    if (!piece.isSuccessful) throw IOException("The service answered ${piece.code}")
                    piece.body?.byteStream()?.use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            at += read
                        }
                    }
                }
                if (at <= end) break
            }
        } catch (_: IOException) {
            // VLC let go of the stream, as after a jump; the next request carries on from wherever it asks.
        } finally {
            runCatching { out.close() }
        }
    }

    /** The bytes asked for by a Range header such as "bytes=1000-", as first and last, within [size]. */
    private fun range(header: String?, size: Long): Pair<Long, Long> {
        val spec = header?.removePrefix("bytes=")?.split(",")?.firstOrNull()?.trim() ?: return 0L to size - 1
        val dash = spec.indexOf('-')
        if (dash < 0) return 0L to size - 1
        val start = spec.substring(0, dash).toLongOrNull()
        val end = spec.substring(dash + 1).toLongOrNull()
        return when {
            start == null && end != null -> (size - end).coerceAtLeast(0) to size - 1
            start != null -> start to minOf(end ?: size - 1, size - 1)
            else -> 0L to size - 1
        }
    }

    /** How much is asked of the service at a time: well under where it starts to slow a request down. */
    private const val PIECE = 4L * 1024 * 1024
    private const val BUFFER = 64 * 1024
    private const val TIMEOUT_MS = 15_000
    private const val KEPT = 8
    private const val RELAYED_KEPT = 20_000

    /** How many pieces ahead of the one playing are fetched, about half a minute, and by how many fetchers. */
    private const val PIECES_AHEAD = 6
    private const val FETCHERS_AHEAD = 3
    private val URI_ATTRIBUTE = Regex("URI=\"([^\"]*)\"")
}

/**
 * The pieces of a video already played, on disk for as long as the app runs, the newest kept and the oldest let go, so
 * a jump back plays from here, as a browser does from what it has loaded, instead of asking the service again.
 */
private object KeptPieces {
    class Kept(val file: File, val code: Int, val headers: List<Pair<String, String>>)

    private val folder: File by lazy {
        val base = System.getenv("XDG_CACHE_HOME") ?: if (Computer.linux) "${System.getProperty("user.home")}/.cache" else System.getProperty("java.io.tmpdir")
        File(base, "blazix/pieces").apply {
            deleteRecursively()
            mkdirs()
            Runtime.getRuntime().addShutdownHook(Thread { deleteRecursively() })
        }
    }
    private val kept = LinkedHashMap<String, Kept>(256, 0.75f, true)
    private val coming = ConcurrentHashMap<String, java.util.concurrent.CountDownLatch>()
    private val names = AtomicLong()
    private var total = 0L

    fun newFile(): File = File(folder, names.incrementAndGet().toString())

    fun has(key: String): Boolean = coming.containsKey(key) || synchronized(kept) { kept.containsKey(key) }

    /** Takes on fetching [key]: false when it is already here or on its way. */
    fun claim(key: String): Boolean {
        if (synchronized(kept) { kept.containsKey(key) }) return false
        return coming.putIfAbsent(key, java.util.concurrent.CountDownLatch(1)) == null
    }

    /** Lets go of a claim that came to nothing. */
    fun release(key: String) {
        coming.remove(key)?.countDown()
    }

    /** Waits for [key] if it is on its way, no longer than a fetch may take. */
    fun awaitComing(key: String) {
        coming[key]?.await(COMING_WAIT_S, java.util.concurrent.TimeUnit.SECONDS)
    }

    fun get(key: String): Kept? = synchronized(kept) { kept[key] }?.takeIf { it.file.exists() }

    fun keep(key: String, file: File, code: Int, headers: List<Pair<String, String>>) = synchronized(kept) {
        kept.put(key, Kept(file, code, headers))?.let {
            total -= it.file.length()
            it.file.delete()
        }
        total += file.length()
        // At most a quarter of the room left on the disk, so a small one is never filled.
        val most = minOf(MOST_BYTES, folder.usableSpace / 4 + total)
        val oldest = kept.entries.iterator()
        while (total > most && oldest.hasNext()) {
            val gone = oldest.next()
            if (gone.value.file == file) continue
            total -= gone.value.file.length()
            gone.value.file.delete()
            oldest.remove()
        }
        release(key)
    }

    private const val MOST_BYTES = 2L * 1024 * 1024 * 1024
    private const val COMING_WAIT_S = 20L
}
