package com.blazify.video.desktop

import com.blazify.video.core.net.Diagnostics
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
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.ConnectionPool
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

    /** A video's pieces in order, by what they are kept under, with where each ends: to say how far ahead they have come. */
    private class Run(val keys: List<String>, val urls: List<String>, val endsMs: LongArray, val header: String?, val userAgent: String) {
        /** Whether VLC has asked for this list itself, rather than it being fetched ahead for it. */
        @Volatile var asked = false

        /** The piece VLC asked for last, to leave alone what a jump has since left behind. */
        @Volatile var at = 0

        /** The piece playing at [ms] of the video. */
        fun indexAt(ms: Long): Int = endsMs.indexOfFirst { it > ms }.coerceAtLeast(0)

        companion object {
            /** The pieces of the video's list [text], from [base], with where each ends; null for a list with none. */
            fun read(text: String, base: String, userAgent: String): Run? {
                val keys = mutableListOf<String>()
                val urls = mutableListOf<String>()
                val ends = mutableListOf<Long>()
                var header: String? = null
                var at = 0.0
                for (line in text.lineSequence()) {
                    when {
                        line.startsWith("#EXTINF:") -> at += line.removePrefix("#EXTINF:").substringBefore(',').toDoubleOrNull() ?: 0.0
                        line.startsWith("#EXT-X-MAP") -> header = URI_ATTRIBUTE.find(line)?.groupValues?.get(1)?.let { URI(base).resolve(it.trim()).toString() }
                        line.isNotBlank() && !line.startsWith("#") -> {
                            val url = URI(base).resolve(line.trim()).toString()
                            urls += url
                            keys += pieceKey(url, null)
                            ends += (at * 1000).toLong()
                        }
                    }
                }
                return if (keys.isEmpty()) null else Run(keys, urls, ends.toLongArray(), header, userAgent)
            }
        }
    }

    /** The lists of the video playing, its picture's and its sound's, that have an end. */
    private val runs = ConcurrentHashMap<String, Run>()

    /** Which list each piece of the video playing belongs to, and its place there. */
    private val places = ConcurrentHashMap<String, Pair<Run, Int>>()

    /** The lists VLC is about to ask for, fetched as soon as the video is known. */
    private val listsAhead = ConcurrentHashMap<String, CompletableFuture<String?>>()

    /** The lists of pieces of videos got ready before they play, by address, for when they do or are come back to. */
    private val warmLists = Recent<String>(WARM_LISTS_KEPT)

    /** The pieces on their way here. */
    private val fetches = ConcurrentHashMap<String, Fetch>()
    private val fetchers = Executors.newCachedThreadPool { work -> Thread(work, "pieces").apply { isDaemon = true } }

    /** Moves on each time what is playing is let go, so what was waiting to be fetched for it is dropped. */
    private val turn = AtomicLong()

    /** How many of VLC's stops are under way. */
    private val stopping = AtomicInteger()
    private val lists = ConcurrentHashMap<String, String>()
    private val fetched = Recent<String>(FOUND_LISTS_KEPT)
    private val counter = AtomicLong()

    /** A list served here: its [address], and the tallest picture it holds by its shorter side. */
    class Listing(val address: String, val quality: Int)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            // Starting a connection to a far server takes three trips there and back, so those made for the first pieces are kept.
            .connectionPool(ConnectionPool(CONNECTIONS_KEPT, 5, TimeUnit.MINUTES))
            .build()
    }

    private val server: HttpServer by lazy {
        // Unset, each write can wait on the answer to the last for 40 ms, which holds what is handed to VLC back.
        System.setProperty("sun.net.httpserver.nodelay", "true")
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
    fun list(url: String, userAgent: String, maxQuality: Int, codecs: List<String>, atMs: Long = 0): Listing? {
        fetchAhead(url, userAgent)
        val text = fetched[url] ?: return null
        val (cut, quality) = cutList(text, maxQuality, codecs) ?: return null
        runs.clear()
        places.clear()
        listsAhead.clear()
        val name = counter.incrementAndGet().toString()
        if (lists.size >= KEPT) lists.clear()
        // Every piece comes through here, so it can be kept: VLC holds on to almost nothing behind where it plays, and
        // would fetch the same pieces again from the service at each jump back.
        lists[name] = throughHere(cut, url, userAgent)
        startAhead(cut, url, userAgent, atMs)
        return Listing("http://127.0.0.1:${server.address.port}/l/$name.m3u8", quality)
    }

    /**
     * VLC asks for what a video starts with one thing at a time, some eight of them before its first picture, each
     * waiting for the one before. From a far server that answers in two seconds, that was a quarter of a minute of
     * loading. All of it is known from the list [text], from [base], so it is asked for here at once: the sharpest
     * picture's list and its sound's, what each starts with, and the piece each plays first, at [atMs].
     */
    private fun startAhead(text: String, base: String, userAgent: String, atMs: Long) {
        val now = turn.get()
        playedFrom(text, base).forEach { address ->
            val coming = CompletableFuture<String?>()
            listsAhead[address] = coming
            fetchers.execute {
                // A video got ready before it played has its lists here already.
                val list = warmLists[address] ?: runCatching { fetch(address, userAgent) }.getOrNull()
                if (turn.get() == now && list != null && "#EXT-X-ENDLIST" in list) noteRun(list, address, userAgent)
                coming.complete(list)
                val run = runs[address]
                if (turn.get() == now && run != null) {
                    run.at = run.indexAt(atMs)
                    // What it starts with may be here already, got ready before it played.
                    run.header?.let { header -> if (!KeptPieces.has(header)) fetchOf(header, header, userAgent, null) }
                    keepAhead(run)
                }
            }
        }
    }

    /** The lists VLC plays from the list of qualities [text], from [base]: the sharpest picture's, and its sound's. */
    private fun playedFrom(text: String, base: String): List<String> {
        val lines = text.lines()
        val top = lines.indices.filter { lines[it].startsWith("#EXT-X-STREAM-INF") && it + 1 < lines.size }
            .maxByOrNull { BANDWIDTH.find(lines[it])?.groupValues?.get(1)?.toLongOrNull() ?: 0 } ?: return emptyList()
        val group = AUDIO_GROUP.find(lines[top])?.groupValues?.get(1)
        val sound = lines.firstOrNull { it.startsWith("#EXT-X-MEDIA") && "TYPE=AUDIO" in it && group != null && "GROUP-ID=\"$group\"" in it }
            ?.let { URI_ATTRIBUTE.find(it)?.groupValues?.get(1) }
        return listOfNotNull(lines[top + 1], sound).map { URI(base).resolve(it.trim()).toString() }
    }

    /**
     * Gets the video of the list of qualities at [url] ready to start the moment it plays, as the next short videos are:
     * the lists VLC will play from it, cut as [list] cuts them to [maxQuality] and [codecs], what each starts with and
     * their first pieces, all kept here for VLC to find. What plays comes first: [spare] says how much of it is here to
     * play on from, below nothing while that can't be told, and each of these waits until that is enough to share the
     * connection, and gives way should it run short while one comes. Letting go of what plays, as a swipe does, leaves
     * them be, since the short swiped to is about to want them. Blocks on the network; cancelled, it stops before the
     * next piece.
     */
    suspend fun warm(url: String, userAgent: String, maxQuality: Int, codecs: List<String>, spare: () -> Long) {
        if (!awaitSpare(spare)) return
        fetchAhead(url, userAgent)
        val text = fetched[url] ?: return
        val (cut, _) = cutList(text, maxQuality, codecs) ?: return
        val ready = mutableListOf<Run>()
        for (address in playedFrom(cut, url)) {
            if (!awaitSpare(spare)) return
            val list = warmLists[address] ?: fetch(address, userAgent)?.also { warmLists[address] = it } ?: continue
            if ("#EXT-X-ENDLIST" in list) Run.read(list, address, userAgent)?.let { ready += it }
        }
        // What each starts with, then the first pieces in turn, the picture's and the sound's side by side, so that even
        // if this stops partway both have their start here.
        val pieces = ready.mapNotNull { it.header } + (0 until PIECES_WARMED).flatMap { index -> ready.mapNotNull { it.urls.getOrNull(index) } }
        for (piece in pieces) {
            if (KeptPieces.has(piece)) continue
            if (!awaitSpare(spare)) return
            val fetch = fetchOf(piece, piece, userAgent, null, early = true)
            while (!fetch.ended && !fetch.cancelled) {
                if (fetch.early && spare() in 0 until GIVES_BACK_BELOW_MS) return giveWay(fetch)
                delay(SHARE_CHECK_MS)
            }
        }
    }

    /** Until what plays has enough here for another video to share the connection; false if that doesn't come within a minute. */
    private suspend fun awaitSpare(spare: () -> Long): Boolean =
        withTimeoutOrNull(SHARE_WAIT_MOST_MS) { while (spare() < SHARES_FROM_MS) delay(SHARE_CHECK_MS) } != null

    /** Lets go of [fetch], a piece of a video still to come, as what plays needs the connection back. */
    private fun giveWay(fetch: Fetch) {
        if (!fetch.early) return
        fetch.cancelled = true
        fetch.changed()
        fetchers.execute { runCatching { fetch.call?.cancel() } }
    }

    /**
     * VLC is about to stop: until [vlcStopped], what it asks for here is refused at once. It goes on asking while it
     * stops, and waiting on the answer to that held the next video back just as long as what was let go of.
     */
    fun vlcStopping() {
        stopping.incrementAndGet()
    }

    fun vlcStopped() {
        stopping.decrementAndGet()
    }

    /** Whether VLC is stopping, so what it says now is about the video gone rather than the one coming. */
    val vlcIsStopping: Boolean get() = stopping.get() > 0

    /**
     * Lets go of everything being fetched for what was playing. VLC can't stop while it waits on a piece, and held the
     * next video back for as long as a far server took to answer; handed nothing more, it stops at once.
     */
    fun letGo() {
        turn.incrementAndGet()
        runs.clear()
        places.clear()
        // Not what is being got ready for videos still to come: the next short, swiped to, wants it.
        val going = fetches.values.filter { !it.early }
        going.forEach { it.cancelled = true; it.changed() }
        if (going.isNotEmpty()) fetchers.execute { going.forEach { fetch -> runCatching { fetch.call?.cancel() } } }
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

    private fun relay(url: String, userAgent: String, list: Boolean): String {
        val name = relayedNames.getOrPut("$list|$url") { counter.incrementAndGet().also { relayed[it] = Relayed(url, userAgent, list) } }
        // A long live broadcast names new pieces for hours; the oldest, long played, are let go.
        if (relayed.size > RELAYED_KEPT) {
            relayed.keys.sorted().take(relayed.size - RELAYED_KEPT).forEach { gone ->
                relayed.remove(gone)?.let { relayedNames.remove("${it.list}|${it.url}") }
            }
        }
        return "http://127.0.0.1:${server.address.port}/${if (list) "v" else "p"}/$name"
    }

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

    /** Takes the video's list [text], from [base], as one of those playing, with where each of its pieces ends. */
    private fun noteRun(text: String, base: String, userAgent: String) {
        val run = Run.read(text, base, userAgent) ?: return
        runs[base] = run
        run.keys.forEachIndexed { index, key -> places[key] = run to index }
    }

    private fun pieceKey(url: String, range: String?) = if (range == null || range == "bytes=0-") url else "$url|$range"

    /**
     * How far the video has loaded from [positionMs], for the seek bar: the end of the pieces in a row that are here,
     * of its picture and its sound alike. No more than where it plays when that isn't known, as for a video in files.
     */
    fun loadedTo(positionMs: Long): Long {
        val playing = runs.values.filter { it.asked }
        if (playing.isEmpty()) return 0
        return playing.minOf { run ->
            var index = run.endsMs.indexOfFirst { it > positionMs }
            var until = positionMs
            while (index >= 0 && index < run.keys.size && KeptPieces.has(run.keys[index])) {
                until = run.endsMs[index]
                index++
            }
            until
        }
    }

    private fun serveRelayedList(exchange: HttpExchange) {
        if (vlcIsStopping) return exchange.sendResponseHeaders(UNAVAILABLE, -1)
        val source = relayed[exchange.requestURI.path.removePrefix("/v/").toLongOrNull()] ?: return exchange.sendResponseHeaders(404, -1)
        // Fetched afresh each time, as VLC asks again for a live broadcast's list to find its newest pieces; only one
        // fetched ahead as the video started is taken, once.
        val text = listsAhead.remove(source.url)?.get()
            ?: fetch(source.url, source.userAgent)
            ?: return exchange.sendResponseHeaders(502, -1)
        if ("#EXT-X-ENDLIST" in text) {
            if (runs[source.url] == null) noteRun(text, source.url, source.userAgent)
            runs[source.url]?.asked = true
        }
        val bytes = throughHere(text, source.url, source.userAgent).encodeToByteArray()
        exchange.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun serveRelayedPiece(exchange: HttpExchange) {
        if (vlcIsStopping) return exchange.sendResponseHeaders(UNAVAILABLE, -1)
        val source = relayed[exchange.requestURI.path.removePrefix("/p/").toLongOrNull()] ?: return exchange.sendResponseHeaders(404, -1)
        val range = exchange.requestHeaders.getFirst("Range")
        val key = pieceKey(source.url, range)
        try {
            comingAfter(key)
            KeptPieces.get(key)?.let { kept ->
                kept.headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
                exchange.sendResponseHeaders(kept.code, kept.file.length())
                exchange.responseBody.use { out -> kept.file.inputStream().use { it.copyTo(out, BUFFER) } }
                return
            }
            if (!handOver(exchange, fetchOf(key, source.url, source.userAgent, range))) relayWithoutKeeping(exchange, source, range)
        } catch (_: IOException) {
            // VLC let go of the piece, as after a jump, or what it was for has been let go.
        }
    }

    /**
     * The piece under [key] being fetched, started now if it isn't. One let go a moment ago is finished with, though the
     * same video may have just been asked for again. [early] for a video still to come; one wanted by what plays is its
     * own from then on, no longer giving way, and let go when it is.
     */
    private fun fetchOf(key: String, url: String, userAgent: String, range: String?, early: Boolean = false): Fetch {
        var fresh: Fetch? = null
        val fetch = fetches.compute(key) { _, going ->
            going?.takeUnless { it.cancelled } ?: Fetch(key, KeptPieces.newFile(), url, userAgent, range).also {
                it.early = early
                fresh = it
            }
        }!!
        if (!early) fetch.early = false
        fresh?.let { fetchers.execute { fetchIn(it) } }
        return fetch
    }

    /** Gives VLC [fetch] as it comes in, each part the moment it is here. False if it can't be kept, leaving it to be fetched plainly. */
    private fun handOver(exchange: HttpExchange, fetch: Fetch): Boolean {
        fetch.awaitAnswer()
        if (fetch.noRoom) return false
        if (fetch.cancelled) return true
        if (fetch.code == 0) {
            exchange.sendResponseHeaders(BAD_GATEWAY, -1)
            return true
        }
        fetch.headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
        exchange.sendResponseHeaders(fetch.code, if (fetch.length >= 0) fetch.length else 0)
        if (fetch.code !in 200..299) return true
        exchange.responseBody.use { out ->
            fetch.file.inputStream().use { input ->
                val buffer = ByteArray(BUFFER)
                var sent = 0L
                while (!fetch.cancelled) {
                    // In this order: anything written before it ended is seen.
                    val over = fetch.ended
                    val have = fetch.written
                    if (sent < have) {
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), have - sent).toInt())
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        sent += read
                    } else if (over) {
                        break
                    } else {
                        out.flush()
                        fetch.awaitMore(sent)
                    }
                }
            }
        }
        return true
    }

    /** Fetches [fetch] into its file, for whoever is reading it as it grows, and keeps it when it is whole. */
    private fun fetchIn(fetch: Fetch) {
        var whole = false
        try {
            if (!KeptPieces.hasRoom()) {
                fetch.noRoom = true
                return
            }
            fetch.file.outputStream().use { file ->
                val call = http.newCall(Request.Builder().url(fetch.url).header("User-Agent", fetch.userAgent).apply { fetch.range?.let { header("Range", it) } }.build())
                fetch.call = call
                if (fetch.cancelled) return
                call.execute().use { response ->
                    fetch.headers = listOf("Content-Type", "Content-Range", "Accept-Ranges").mapNotNull { name -> response.header(name)?.let { name to it } }
                    val body = response.body
                    fetch.length = body?.contentLength() ?: -1
                    fetch.code = response.code
                    fetch.changed()
                    val answeredMs = response.receivedResponseAtMillis - response.sentRequestAtMillis
                    if (PLAY_LOG && (!response.isSuccessful || answeredMs >= SLOW_ANSWER_MS)) {
                        println("PLAY piece answered ${response.code} after $answeredMs ms, ${fetch.length} bytes${if (fetch.early) ", for a video still to come" else ""}")
                    }
                    // For Report a problem: a piece of what plays refused, or one a far server was slow to start sending.
                    if (!fetch.early && (!response.isSuccessful || answeredMs >= NOTED_ANSWER_MS)) {
                        Diagnostics.warn("video", "a piece of what plays answered ${response.code} after $answeredMs ms")
                    }
                    if (!response.isSuccessful || body == null) return
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            file.write(buffer, 0, read)
                            fetch.written += read
                            fetch.changed()
                        }
                    }
                    whole = fetch.length < 0 || fetch.written == fetch.length
                }
            }
        } catch (_: IOException) {
            // Cut off or let go: whoever reads it stops where it stopped, and VLC asks again if it still wants it.
        } finally {
            if (whole && !fetch.cancelled) KeptPieces.keep(fetch.key, fetch.file, fetch.code, fetch.headers) else fetch.file.delete()
            fetch.ended = true
            fetches.remove(fetch.key, fetch)
            fetch.changed()
            if (whole && !fetch.cancelled) places[fetch.key]?.let { (run, _) -> keepAhead(run) }
        }
    }

    /** A piece for a disk with no room left to keep it: being kept costs nothing of the playing. */
    private fun relayWithoutKeeping(exchange: HttpExchange, source: Relayed, range: String?) {
        open(source.url, source.userAgent, range).use { response ->
            listOf("Content-Type", "Content-Range", "Accept-Ranges").forEach { name -> response.header(name)?.let { exchange.responseHeaders.add(name, it) } }
            val body = response.body
            val length = body?.contentLength() ?: -1
            exchange.sendResponseHeaders(response.code, if (length >= 0) length else 0)
            if (!response.isSuccessful || body == null) return
            exchange.responseBody.use { out -> body.byteStream().use { it.copyTo(out, BUFFER) } }
        }
    }

    /**
     * What VLC will want next, now that it has asked for the piece [key]. Its partner, the picture for the sound or the
     * sound for the picture, is started too if a jump has taken it somewhere new, so neither waits on the other to come.
     */
    private fun comingAfter(key: String) {
        val (run, index) = places[key] ?: return
        run.at = index
        keepAhead(run)
        val moment = if (index > 0) run.endsMs[index - 1] else 0
        runs.values.filter { it !== run && it.asked }.forEach { other ->
            val same = other.indexAt(moment)
            if (same !in other.at..other.at + PIECES_AHEAD) {
                other.at = same
                keepAhead(other)
            }
        }
    }

    /**
     * Fetches the next of the pieces [run] will want that isn't here, so VLC finds it here or on its way. One at a time
     * in each list, never more: several at once would share the connection, and the piece playing now, at 4K tens of
     * megabytes, would come later for the sake of those after it. Each carries on from the last as it finishes.
     */
    private fun keepAhead(run: Run) {
        for (index in run.at..run.at + PIECES_AHEAD) {
            val key = run.keys.getOrNull(index) ?: return
            if (KeptPieces.has(key)) continue
            fetchOf(key, run.urls[index], run.userAgent, null)
            return
        }
    }

    /** How much louder than the target the video of the list at [url] is, when that list was fetched and says. */
    fun loudness(url: String): Double? = fetched[url]?.let(::loudnessFromList)

    /** Fetches the list at [url] ahead, as the pointer rests on a video, so it starts without waiting for it. */
    fun fetchAhead(url: String, userAgent: String) {
        if (fetched.containsKey(url)) return
        fetch(url, userAgent)?.let { fetched[url] = it }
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
    private const val CONNECTIONS_KEPT = 8
    /** How many pieces past the one VLC asked for are fetched before it asks. */
    private const val PIECES_AHEAD = 2
    /** How many of a video's first pieces of each list are fetched before it plays: about what VLC wants to start. */
    private const val PIECES_WARMED = 2
    private const val WARM_LISTS_KEPT = 32
    /** How much of what plays must be here before a video still to come shares the connection, and how little before it gives it back. */
    private const val SHARES_FROM_MS = 10_000L
    private const val GIVES_BACK_BELOW_MS = 4_000L
    private const val SHARE_WAIT_MOST_MS = 60_000L
    private const val SHARE_CHECK_MS = 100L
    /** How many videos' lists of qualities are kept: those found ahead, as for the next shorts and the cards pointed at. */
    private const val FOUND_LISTS_KEPT = 64
    private const val BAD_GATEWAY = 502
    private const val UNAVAILABLE = 503
    /** BLAZIX_PLAY_LOG=1 tells of each piece the service refused or took this long to answer for. */
    private val PLAY_LOG = System.getenv("BLAZIX_PLAY_LOG") != null
    private const val SLOW_ANSWER_MS = 1_000L
    private const val NOTED_ANSWER_MS = 5_000L
    private val BANDWIDTH = Regex("BANDWIDTH=(\\d+)")
    private val AUDIO_GROUP = Regex("AUDIO=\"([^\"]*)\"")
    private val URI_ATTRIBUTE = Regex("URI=\"([^\"]*)\"")
}

/**
 * A piece on its way from the service, written to a file as it comes. Whoever wants it reads that file as it grows, so
 * VLC gets each part the moment it is here, whether it asked first or the piece was fetched ahead of it. It never waits
 * for a whole piece: that had the picture wait on seconds of a large piece while the sound went on.
 */
private class Fetch(val key: String, val file: File, val url: String, val userAgent: String, val range: String?) {
    @Volatile var call: Call? = null
    @Volatile var code = 0
    @Volatile var headers: List<Pair<String, String>> = emptyList()
    @Volatile var length = -1L
    @Volatile var written = 0L
    @Volatile var ended = false
    @Volatile var cancelled = false
    @Volatile var noRoom = false

    /** Fetched for a video still to come, as the next short: it gives way to what plays, and isn't let go with it. */
    @Volatile var early = false
    private val signal = Object()

    fun changed() = synchronized(signal) { signal.notifyAll() }

    /** Until the service has answered, or it never will. */
    fun awaitAnswer() {
        while (code == 0 && !ended && !cancelled) synchronized(signal) { if (code == 0 && !ended && !cancelled) signal.wait(CHECK_MS) }
    }

    /** Until there is more than [seen] to read, or there won't be. */
    fun awaitMore(seen: Long) = synchronized(signal) { if (written == seen && !ended && !cancelled) signal.wait(CHECK_MS) }

    private companion object {
        const val CHECK_MS = 100L
    }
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
    private val names = AtomicLong()
    private var total = 0L

    fun newFile(): File = File(folder, names.incrementAndGet().toString())

    /** Whether a piece can be written at all. */
    fun hasRoom(): Boolean = folder.usableSpace > LEAST_ROOM_BYTES

    fun get(key: String): Kept? = synchronized(kept) { kept[key] }?.takeIf { it.file.exists() }

    fun has(key: String): Boolean = synchronized(kept) { kept.containsKey(key) }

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
    }

    private const val MOST_BYTES = 2L * 1024 * 1024 * 1024
    private const val LEAST_ROOM_BYTES = 256L * 1024 * 1024
}

/**
 * The last [most] things put here by name, the one put here longest ago let go first. Lists found ahead are kept this
 * way, rather than all dropped together once there are enough: that could drop the next short's list a moment before
 * it was swiped to, and it waited to be fetched again.
 */
private class Recent<V : Any>(private val most: Int) {
    private val kept = LinkedHashMap<String, V>()

    @Synchronized
    operator fun get(name: String): V? = kept[name]

    @Synchronized
    operator fun set(name: String, value: V) {
        kept.remove(name)
        kept[name] = value
        val names = kept.keys.iterator()
        while (kept.size > most && names.hasNext()) {
            names.next()
            names.remove()
        }
    }

    @Synchronized
    fun containsKey(name: String): Boolean = name in kept
}
