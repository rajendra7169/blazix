package com.blazify.video.tools.probe

import com.blazify.video.core.Engine
import com.blazify.video.core.VideoId
import com.blazify.video.core.browse.Item
import com.blazify.video.core.browse.SearchFeature
import com.blazify.video.core.browse.SearchOptions
import com.blazify.video.core.browse.SearchSort
import com.blazify.video.core.browse.VideoLength
import com.blazify.video.core.browse.Topic
import com.blazify.video.core.library.LibraryState
import com.blazify.video.core.library.SavedChannel
import com.blazify.video.core.library.SavedVideo
import com.blazify.video.core.net.Http
import com.blazify.video.core.script.Challenges
import com.blazify.video.core.script.ScriptRunner
import com.blazify.video.core.service.ClientProfiles
import com.blazify.video.core.service.PlayerResult
import com.blazify.video.core.service.PlayerScripts
import com.blazify.video.core.service.PlayerService
import com.blazify.video.core.service.Resolution
import com.blazify.video.core.service.StreamCheck
import com.blazify.video.core.service.StreamResolver
import com.blazify.video.core.service.streams
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.service.Visitor
import com.blazify.video.core.video.Playability
import com.blazify.video.core.video.StreamKind
import com.blazify.video.core.video.StreamLink
import kotlinx.coroutines.runBlocking
import kotlin.system.exitProcess

/**
 * Asks every door about one video and reports what came back from this
 * network: whether it plays, which formats, what kind of links, and whether the
 * best plain video and audio links really answer, at the start and halfway in.
 *
 *     ./gradlew :tools:probe:run --args="<video link or id> [--no-visitor]"
 *
 * With `search <words> [--newest] [--long] [--4k]` it shows the first two pages of a search instead, and
 * with `page <link>` the page under the player, and with `challenge` how long
 * the current player script takes to solve a throttling challenge. With
 * `through <door> <link>` it resolves the video through that door alone, the
 * way the app would. With `captions <link> [language]` it shows the caption
 * tracks and the first lines, translated when a language code is given. With
 * `channel <id>` it shows a channel's header, tabs, uploads and playlists, and
 * with `playlist <id>` a playlist's header and videos. With `topics` it shows
 * the shelves on every topic page, with `shorts <words>` a Shorts feed started
 * from a search, with `suggest <words>` what people search for, and with
 * `home [video id] [channel id]` Home as someone who watched and follows those.
 * With `time <ids…>` it times finding each video the way the app does.
 * With `comments <id>` it shows the first comments, a reply page, the dislike
 * count and the marked sponsor parts. With `live` it takes a video that is live
 * now and shows which doors hand out its live stream. With `cast <TV code> [id]` it links the TV
 * showing the code, plays the video there and pauses, seeks and sets the loudness, printing what
 * the TV says. With `formats <door> <link>` it lists every format that door gives, with its codec.
 */
fun main(args: Array<String>) = runBlocking {
    if (args.firstOrNull() == "tracking") return@runBlocking tracking(args.getOrNull(1) ?: "aqz-KE-bpKQ")
    if (args.firstOrNull() == "raw") return@runBlocking raw(args.getOrNull(1).orEmpty(), args.drop(2).dropLast(1).joinToString(",") { pair -> "\"${pair.substringBefore('=')}\":\"${pair.substringAfter('=')}\"" }, args.last())
    if (args.firstOrNull() == "formats") return@runBlocking formats(args.getOrNull(1).orEmpty(), args.getOrNull(2).orEmpty())
    if (args.firstOrNull() == "cast") return@runBlocking cast(args.getOrNull(1).orEmpty(), args.getOrNull(2) ?: "aqz-KE-bpKQ")
    if (args.firstOrNull() == "search") return@runBlocking search(args.drop(1).filterNot { it.startsWith("--") }.joinToString(" "), args.toList())
    if (args.firstOrNull() == "page") return@runBlocking page(args.getOrNull(1).orEmpty())
    if (args.firstOrNull() == "challenge") return@runBlocking challenge()
    if (args.firstOrNull() == "playlist") return@runBlocking playlist(args.getOrNull(1).orEmpty())
    if (args.firstOrNull() == "channel") return@runBlocking channel(args.getOrNull(1).orEmpty())
    if (args.firstOrNull() == "captions") return@runBlocking captions(args.getOrNull(1).orEmpty(), args.getOrNull(2))
    if (args.firstOrNull() == "time") return@runBlocking time(args.drop(1))
    if (args.firstOrNull() == "comments") return@runBlocking comments(args.getOrNull(1).orEmpty())
    if (args.firstOrNull() == "topics") return@runBlocking topics()
    if (args.firstOrNull() == "live") return@runBlocking live()
    if (args.firstOrNull() == "shorts") return@runBlocking shorts(args.drop(1).joinToString(" "))
    if (args.firstOrNull() == "suggest") return@runBlocking suggest(args.drop(1).joinToString(" "))
    if (args.firstOrNull() == "home") return@runBlocking home(args.getOrNull(1), args.getOrNull(2))
    if (args.firstOrNull() == "picks") return@runBlocking picks(args.getOrNull(1))
    if (args.firstOrNull() == "music") return@runBlocking music(args.drop(1).joinToString(" "))
    if (args.firstOrNull() == "musicplaylist") return@runBlocking musicPlaylist(args.getOrNull(1))
    if (args.firstOrNull() == "subs") return@runBlocking subs(args.drop(1))
    if (args.firstOrNull() == "storyboard") return@runBlocking storyboard(args.getOrNull(1).orEmpty())
    if (args.firstOrNull() == "through") return@runBlocking through(args.getOrNull(1).orEmpty(), args.getOrNull(2).orEmpty())
    if (args.firstOrNull() == "hls") return@runBlocking hls(args.getOrNull(1).orEmpty())
    if (args.firstOrNull() == "written") return@runBlocking written(args.drop(1).joinToString(" "))
    val id = args.firstOrNull()?.let(VideoId::fromLink) ?: run {
        System.err.println("Give a video link or id.")
        exitProcess(2)
    }
    val http = Http()
    val service = PlayerService(http)
    val check = StreamCheck(http)
    val script = PlayerScripts(http).current()
    println("player script ${script?.id ?: "not found"}, signature timestamp ${script?.signatureTimestamp ?: "-"}")
    val visitor = if ("--no-visitor" in args) null else Visitor(http).id()
    println("visitor id ${if (visitor != null) "sent" else "not sent"}")

    for (door in ClientProfiles.defaults.profiles) {
        print("%-12s ".format(door.key))
        val timestamp = script?.signatureTimestamp.takeIf { door.needsPlayerScript }
        when (val result = service.fetch(id, door, signatureTimestamp = timestamp, visitorData = visitor)) {
            is PlayerResult.Failed -> println("FAILED  ${result.problem}")
            is PlayerResult.Answered -> {
                val info = result.info
                val refused = info.playability as? Playability.Refused
                if (refused != null) {
                    println("REFUSED ${refused.status}: ${refused.reason.orEmpty()}")
                    continue
                }
                val streams = info.streams
                val plain = streams.count { it.link is StreamLink.Plain }
                val scrambled = streams.count { it.link is StreamLink.Scrambled }
                val missing = streams.count { it.link is StreamLink.None }
                val tallest = streams.filter { it.kind == StreamKind.VIDEO }.maxOfOrNull { it.height ?: 0 }
                println(
                    "OK      ${streams.size} formats (plain $plain, scrambled $scrambled, no link $missing), " +
                        "best video ${tallest ?: "-"}p" +
                        (if (info.hlsManifestUrl != null) ", HLS" else "") +
                        (if (info.adaptiveProtocolUrl != null) ", adaptive protocol" else ""),
                )
                val tracks = streams.mapNotNull { it.audioTrack }.distinctBy { it.id }
                if (tracks.isNotEmpty()) println("             audio tracks ${tracks.size}: ${tracks.joinToString { it.name ?: it.id.orEmpty() }.take(160)}")
                for (kind in listOf(StreamKind.VIDEO, StreamKind.AUDIO)) {
                    val best = streams
                        .filter { it.kind == kind && it.link is StreamLink.Plain }
                        .maxByOrNull { it.bitrate ?: 0 } ?: continue
                    val url = (best.link as StreamLink.Plain).url
                    val start = check.check(url, door.userAgent)
                    val middle = best.sizeBytes?.let { check.check(url, door.userAgent, fromByte = it / 2) }
                    println("             ${kind.name.lowercase()} itag ${best.itag}: start $start, middle ${middle ?: "size unknown"}")
                }
            }
        }
    }
    http.close()
}

private suspend fun search(query: String, flags: List<String> = emptyList()) {
    val engine = Engine()
    // --newest, --long and --4k narrow the search the way the filters sheet does.
    val options = SearchOptions(
        sort = if ("--newest" in flags) SearchSort.UploadDate else SearchSort.Relevance,
        length = if ("--long" in flags) VideoLength.OverTwenty else VideoLength.AnyLength,
        features = if ("--4k" in flags) setOf(SearchFeature.FourK) else emptySet(),
    )
    var page = engine.search.first(query, options)
    var number = 1
    while (page != null && number <= 2) {
        println("page $number: ${page.items.size} results")
        for (item in page.items) {
            println(
                "  " + when (item) {
                    is Item.Video -> "video    ${item.id} ${if (item.isShort) "short " else ""}${if (item.isLive) "live " else ""}" +
                        "${item.lengthSeconds ?: "-"}s  ${item.title.take(50)}  · ${item.channelName.orEmpty()}" +
                        "  · picture ${item.channelPicture?.take(60) ?: "none"}"
                    is Item.Channel -> "channel  ${item.id} ${item.name} ${item.handle.orEmpty()} ${item.subscribersText.orEmpty()}"
                    is Item.Playlist -> "playlist ${item.id} ${item.title.take(50)} (${item.sizeText.orEmpty()})"
                },
            )
        }
        page = page.next?.let { engine.search.more(it) }
        number++
    }
    engine.close()
}

private suspend fun page(link: String) {
    val engine = Engine()
    val id = VideoId.fromLink(link) ?: return println("Give a video link or id.")
    val page = engine.videos.get(id) ?: return println("No page.")
    println("${page.title}\n${page.viewsText} · ${page.dateText} (${page.relativeDateText}) · likes ${page.likesText} = ${page.likes}")
    println("channel ${page.channel?.name} ${page.channel?.id} ${page.channel?.subscribersText}")
    println("description: ${page.description.lines().first().take(80)} (${page.description.length} chars)")
    println("related ${page.related.items.size}, more: ${page.related.next != null}")
    page.related.items.take(5).forEach { item -> (item as? Item.Video)?.let { println("  ${it.id} ${it.lengthSeconds}s ${it.title.take(50)} · ${it.channelName} · ${it.viewsText} · ${it.publishedText}") } }
    val more = page.related.next?.let { engine.videos.moreRelated(it) }
    println("next related page: ${more?.items?.size}")
    engine.close()
}

private suspend fun challenge() {
    val http = Http()
    val script = PlayerScripts(http).current() ?: return println("No player script.")
    println("player ${script.id}: link routine ${if (Challenges(ScriptRunner()).canSolve(script)) "found" else "NOT FOUND"}")
    ScriptRunner(timeoutMillis = 60_000).use { runner ->
        val challenges = Challenges(runner)
        val url = "https://rr1---sn-test.googlevideo.com/videoplayback?id=1&n=ABCDEFGHIJKLMNOP"
        var started = System.currentTimeMillis()
        val first = challenges.solve(script, url, "sig", "AOq0QJ8wRQIhAKxyz0123456789abcdefghijklmnop")
        println("first solve (loads the script): ${System.currentTimeMillis() - started} ms -> n ${first?.n}, signature ${first?.signature?.take(20)}")
        started = System.currentTimeMillis()
        val second = challenges.solve(script, url.replace("ABCDEFGHIJKLMNOP", "QRSTUVWXYZabcdef"))
        println("next solve: ${System.currentTimeMillis() - started} ms -> n ${second?.n}")
    }
    http.close()
}

private suspend fun through(doorKey: String, link: String) {
    val door = ClientProfiles.defaults.profiles.firstOrNull { it.key == doorKey } ?: return println("No door $doorKey.")
    val id = VideoId.fromLink(link) ?: return println("Give a video link or id.")
    val http = Http()
    ScriptRunner().use { runner ->
        val resolver = StreamResolver(
            PlayerService(http), PlayerScripts(http), StreamCheck(http), Visitor(http), Challenges(runner),
        ) { listOf(door) }
        val started = System.currentTimeMillis()
        when (val result = resolver.resolve(id, PlaybackWish())) {
            is Resolution.Playable -> {
                println("playable through ${result.door.key} in ${System.currentTimeMillis() - started} ms, whole file: ${result.wholeFile}")
                val check = StreamCheck(http)
                result.choice.streams().forEach { stream ->
                    println("  itag ${stream.itag} ${stream.height?.let { h -> "${h}p " }.orEmpty()}${stream.codecs.joinToString()}, ${stream.sizeBytes ?: "-"} bytes")
                    // How far into the file its link still answers.
                    val url = (stream.link as? StreamLink.Plain)?.url ?: return@forEach
                    val size = stream.sizeBytes ?: return@forEach
                    for (part in listOf(0.0, 0.05, 0.1, 0.2, 0.3, 0.5, 0.9)) {
                        println("    from ${(part * 100).toInt()}%: ${check.check(url, result.userAgent, fromByte = (size * part).toLong())}")
                    }
                }
            }
            else -> println(result)
        }
    }
    http.close()
}

/** Prints the live-style manifest address each door gives for a video, with the door's user agent. */
private suspend fun hls(link: String) {
    val id = VideoId.fromLink(link) ?: return println("Give a video link or id.")
    val http = Http()
    val service = PlayerService(http)
    val visitor = Visitor(http).id()
    for (door in ClientProfiles.defaults.profiles) {
        val info = (service.fetch(id, door, visitorData = visitor) as? PlayerResult.Answered)?.info ?: continue
        info.hlsManifestUrl?.let { println("${door.key}\t${door.userAgent}\t$it") }
    }
    http.close()
}

private suspend fun captions(link: String, translateTo: String?) {
    val engine = Engine()
    val id = VideoId.fromLink(link) ?: return println("Give a video link or id.")
    val info = engine.captions.forVideo(id) ?: return println("No answer.")
    println("tracks: ${info.captionTracks.joinToString { "${it.languageCode} (${it.name})" }}")
    println("translatable into ${info.translationLanguages.size} languages")
    val track = info.captionTracks.firstOrNull() ?: return engine.close()
    val lines = engine.captions.lines(track, translateTo)
    println("${lines?.size} lines${translateTo?.let { " in $it" }.orEmpty()}:")
    lines?.take(4)?.forEach { println("  ${it.startMs / 1000.0}s  ${it.text}") }
    engine.close()
}

private suspend fun channel(id: String) {
    val engine = Engine()
    val page = engine.channels.get(id) ?: return println("No channel.")
    println("${page.name} ${page.handle} · ${page.subscribersText} · ${page.videosText}")
    println("description: ${page.description?.take(70)}")
    println("avatar ${page.avatar.firstOrNull()?.width}px, banner ${page.banner.firstOrNull()?.width}px")
    println("tabs: ${page.tabs.joinToString { it.title }}; opens on ${page.opening.items.size} items")
    for (title in listOf("Videos", "Playlists")) {
        val tab = page.tabs.firstOrNull { it.title == title } ?: continue
        val first = engine.channels.tab(id, tab)
        println("$title: ${first?.items?.size} items, more: ${first?.next != null}")
        first?.items?.take(3)?.forEach { item ->
            println("  " + when (item) {
                is Item.Video -> "${item.id} ${item.lengthSeconds}s ${item.title.take(50)} · ${item.viewsText} · ${item.publishedText}"
                is Item.Playlist -> "${item.id} ${item.title.take(50)} (${item.sizeText})"
                is Item.Channel -> item.name
            })
        }
        first?.next?.let { println("  next page: ${engine.channels.more(it)?.items?.size} items") }
    }
    println("verified ${page.verified} · links: ${page.linksText} · featured: ${page.featured?.title}")
    println("home shelves: " + page.sections.joinToString { "${it.title} (${it.items.size}${if (it.playlistId != null) ", playlist" else ""})" })
    println("tab kinds: " + page.tabs.joinToString { "${it.title}=${it.kind}" })
    page.tabs.firstOrNull { it.kind == com.blazify.video.core.browse.ChannelTabKind.Videos }?.let { tab ->
        val opened = engine.channels.open(id, tab)
        println("sorts: " + opened?.sorts?.joinToString { "${it.title}${if (it.selected) "*" else ""}" })
        opened?.sorts?.firstOrNull { !it.selected }?.let { sort ->
            println("  ${sort.title} first: " + engine.channels.sorted(sort)?.items?.take(3)?.joinToString { (it as? Item.Video)?.title?.take(30).orEmpty() })
        }
    }
    page.tabs.firstOrNull { it.kind == com.blazify.video.core.browse.ChannelTabKind.Posts }?.let { tab ->
        val posts = engine.channels.posts(id, tab)
        println("posts: ${posts?.posts?.size}, more: ${posts?.next != null}; first: ${posts?.posts?.firstOrNull()?.let { "${it.text.take(40)} · ${it.likesText} · ${it.commentsText} · ${it.images.size} pictures · video ${it.video?.title?.take(20)}" }}")
    }
    val about = engine.channels.about(page)
    println("about: ${about?.joinedText} · ${about?.viewsText} · ${about?.country} · ${about?.address} · ${about?.links?.size} links, first ${about?.links?.firstOrNull()}")
    println("search 'nodes': " + engine.channels.search(page, "nodes")?.items?.take(3)?.joinToString { (it as? Item.Video)?.title?.take(30).orEmpty() })
    engine.close()
}

private suspend fun playlist(id: String) {
    val engine = Engine()
    val page = engine.playlists.get(id) ?: return println("No playlist.")
    println("${page.title} by ${page.ownerName} (${page.ownerId}) · ${page.sizeText} · ${page.viewsText}")
    println("description: ${page.description?.take(70)}; cover ${page.cover.firstOrNull()?.width}px")
    println("videos: ${page.items.items.size}, more: ${page.items.next != null}")
    page.items.items.take(3).forEach { (it as? Item.Video)?.let { v -> println("  ${v.id} ${v.lengthSeconds}s ${v.title.take(50)} · ${v.viewsText}") } }
    page.items.next?.let { println("next page: ${engine.playlists.more(it)?.items?.size} videos") }
    engine.close()
}

private suspend fun topics() {
    val engine = Engine()
    Topic.entries.forEach { topic ->
        val shelves = engine.topics.get(topic)
        println("${topic.title}: ${shelves?.size ?: "no answer"} shelves")
        shelves.orEmpty().take(4).forEach { println("  ${it.title.take(40)} · ${it.items.size} items") }
    }
    engine.close()
}

private suspend fun live() {
    val engine = Engine()
    val live = engine.topics.get(Topic.Live).orEmpty().flatMap { it.items }.filterIsInstance<Item.Video>()
    println("videos on the Live page: ${live.size}")
    val id = live.firstOrNull()?.id ?: return println("Nothing live.")
    val http = Http()
    val service = PlayerService(http)
    val visitor = Visitor(http).id()
    val script = PlayerScripts(http).current()
    for (door in ClientProfiles.defaults.profiles) {
        val timestamp = script?.signatureTimestamp.takeIf { door.needsPlayerScript }
        when (val result = service.fetch(id, door, signatureTimestamp = timestamp, visitorData = visitor)) {
            is PlayerResult.Failed -> println("%-12s failed: %s".format(door.key, result.problem))
            is PlayerResult.Answered -> {
                val info = result.info
                println("%-12s live %s, hls %s, dash %s, streams %d, %s".format(
                    door.key, info.isLive, info.hlsManifestUrl != null, info.dashManifestUrl != null, info.streams.size, info.playability,
                ))
            }
        }
    }
    engine.close()
}

private suspend fun shorts(query: String) {
    val engine = Engine()
    val seeds = engine.shorts.seeds(query.ifBlank { "shorts" })
    println("seeds: ${seeds.size}")
    val seed = seeds.firstOrNull() ?: return println("No short videos found.")
    val first = engine.shorts.after(seed) ?: return println("No feed.")
    println("after the seed: ${first.ids.size}, more: ${first.next != null}")
    first.next?.let { println("next page: ${engine.shorts.more(it)?.ids?.size} more") }
    engine.close()
}

private suspend fun suggest(typed: String) {
    val engine = Engine()
    println(engine.suggestions.of(typed))
    engine.close()
}

private suspend fun picks(videoId: String?) {
    val engine = Engine()
    val library = LibraryState(history = listOfNotNull(videoId?.let { SavedVideo(it, "the video given") }))
    val started = System.currentTimeMillis()
    val picks = engine.home.picks(library)
    println("${picks.size} picks in ${System.currentTimeMillis() - started} ms")
    picks.forEach { println("  ${it.id.value} · ${it.title.take(50)} · ${it.channelName} · ${it.viewsText} · thumbnail ${it.thumbnails.firstOrNull() != null}") }
    engine.close()
}

private suspend fun home(videoId: String?, channelId: String?) {
    val engine = Engine()
    val library = LibraryState(
        history = listOfNotNull(videoId?.let { SavedVideo(it, "the video given") }),
        subscriptions = listOfNotNull(channelId?.let { SavedChannel(it, "the channel given") }),
    )
    val started = System.currentTimeMillis()
    val shelves = engine.home.build(library)
    println("${shelves.size} shelves in ${System.currentTimeMillis() - started} ms")
    shelves.forEach { println("  ${it.reason} · ${it.title.take(40)} · ${it.items.size} items") }
    engine.close()
}

private suspend fun comments(id: String) {
    val engine = Engine()
    val page = engine.videoPage(id) ?: return println("No page.")
    println("comments key: ${page.commentsKey != null}, like status: ${page.likeStatus}, subscribed: ${page.subscribed}")
    val first = page.commentsKey?.let { engine.comments.page(it) } ?: return println("No comments.")
    println("${first.countText} · orders ${first.orders.map { it.title }} · ${first.comments.size} on the first page · more: ${first.next != null}")
    first.comments.take(3).forEach { println("  ${it.author}: ${it.text.take(50)} · ${it.likes} likes · ${it.replies} replies") }
    first.comments.firstOrNull { it.repliesKey != null }?.let { thread ->
        val replies = engine.comments.page(thread.repliesKey!!)
        println("replies to ${thread.author}: ${replies?.comments?.size}")
    }
    first.next?.let { println("next page: ${engine.comments.page(it)?.comments?.size}") }
    println("votes: ${engine.community.votes(id)}")
    println("sponsor parts: ${engine.community.segments(id, listOf("sponsor", "selfpromo", "intro", "outro"))}")
    engine.close()
}

/** Searches long videos for [words] and shows which have chapters written out in the description or a top comment. */
private suspend fun written(words: String) {
    val engine = Engine()
    val found = engine.search.first(words, SearchOptions(length = VideoLength.OverTwenty))?.items.orEmpty().filterIsInstance<Item.Video>().take(8)
    for (video in found) {
        val page = engine.videoPage(video.id.value) ?: continue
        val lengthMs = (video.lengthSeconds ?: 0) * 1000
        val fromDescription = com.blazify.video.core.browse.chaptersIn(page.description, lengthMs)
        val comments = page.commentsKey?.let { engine.comments.page(it) }?.comments.orEmpty()
        val fromComment = comments.take(20).firstNotNullOfOrNull { com.blazify.video.core.browse.chaptersIn(it.text, lengthMs) }
        println("${video.id} own ${page.chapters.size} · description ${fromDescription?.size ?: 0} · comment ${fromComment?.size ?: 0} · ${video.title.take(50)}")
        if (page.chapters.isEmpty()) (fromDescription ?: fromComment)?.take(3)?.forEach { println("    ${it.startMs / 1000}s ${it.title.take(40)}") }
    }
    engine.close()
}

private suspend fun time(ids: List<String>) {
    val engine = Engine()
    engine.warmUp()
    ids.forEach { id ->
        val began = System.currentTimeMillis()
        val result = engine.resolve(id, PlaybackWish())
        println("$id: ${System.currentTimeMillis() - began} ms, ${(result as? Resolution.Playable)?.door?.key ?: result}")
    }
    engine.close()
}


/** The music side: home and its next page, moods, charts, a search, an album, an artist, radio and lyrics. */
private suspend fun music(query: String) {
    val music = Engine().music
    val home = music.home()
    println("home: " + home?.shelves?.joinToString { "${it.title} (${it.songs.size} songs, ${it.cards.size} cards)" })
    val more = home?.next?.let { music.more(it) }
    println("home, next page: " + more?.shelves?.joinToString { "${it.title} (${it.songs.size}/${it.cards.size})" })
    home?.shelves?.flatMap { it.songs }?.take(2)?.forEach { println("  song ${it.id} ${it.title} · ${it.artistNames} · ${it.album?.title} · ${it.lengthSeconds}s · ${it.plays} · ${it.picture?.take(50)}") }
    val moods = music.moods()
    println("moods: ${moods?.moods?.size} moods (${moods?.moods?.take(4)?.joinToString { it.title }}), ${moods?.genres?.size} genres")
    moods?.moods?.firstOrNull()?.let { mood -> println("  ${mood.title}: " + music.mood(mood)?.shelves?.joinToString { "${it.title} (${it.cards.size})" }) }
    println("charts: " + music.charts()?.shelves?.joinToString { "${it.title} (${it.songs.size}/${it.cards.size})" })
    val found = music.search(query.ifBlank { "lofi" }, com.blazify.video.core.music.MusicFilter.Songs)
    val first = found?.shelves?.firstOrNull()?.songs?.firstOrNull()
    println("search songs: ${found?.shelves?.sumOf { it.songs.size }}; first ${first?.title} · ${first?.artistNames} · ${first?.lengthSeconds}s")
    val all = music.search(query.ifBlank { "lofi" })
    println("search all: " + all?.shelves?.joinToString { "${it.title} (${it.songs.size}/${it.cards.size})" })
    val albumId = home?.shelves?.flatMap { it.cards }?.firstOrNull { it.kind == com.blazify.video.core.music.MusicKind.Album }?.id
    albumId?.let { id -> music.album(id)?.let { println("album: ${it.title} · ${it.subtitle} · ${it.artists.joinToString { a -> a.name }} · ${it.songs.size} songs · playlist ${it.playlistId}") } }
    val artistId = (home?.shelves?.flatMap { it.songs }?.firstNotNullOfOrNull { s -> s.artists.firstNotNullOfOrNull { it.id } })
    artistId?.let { id -> music.artist(id)?.let { println("artist: ${it.name} · ${it.subscribers} · ${it.songs.size} top songs · shelves ${it.shelves.joinToString { s -> s.title }}") } }
    first?.let { song ->
        val radio = music.radio(song.id.value)
        println("radio: ${radio?.songs?.size} songs, lyrics ${radio?.lyricsId}, related ${radio?.relatedId}, more ${radio?.next != null}")
    }
    val lyricSong = home?.shelves?.flatMap { it.songs }?.firstOrNull()
    lyricSong?.let { song ->
        val words = music.lyrics(song.id.value, song.title, song.artistNames, song.album?.title, song.lengthSeconds)
        println("lyrics for ${song.title}: synced ${words?.synced}, ${words?.lines?.size} lines, text ${words?.text?.take(60)?.replace("\n", " / ")}, from ${words?.source}")
    }
}


/**
 * A music playlist read part after part, the way Download all and Shuffle read a long one: by its id, or,
 * with none given, the first artist on the music home's playlist of all their songs.
 */
private suspend fun musicPlaylist(given: String?) {
    val music = Engine().music
    val id = given ?: run {
        val artist = music.home()?.shelves?.flatMap { it.songs }?.firstNotNullOfOrNull { s -> s.artists.firstNotNullOfOrNull { it.id } }
        artist?.let { music.artist(it) }?.songsPlaylistId.also { println("artist $artist: all songs in $it") }
            ?: music.moods()?.moods?.firstOrNull()?.let { music.mood(it) }?.shelves?.flatMap { it.cards }?.firstOrNull { it.kind == com.blazify.video.core.music.MusicKind.Playlist }?.id
    } ?: return println("no playlist to read")
    val page = music.playlist(id) ?: return println("playlist $id: no answer")
    println("playlist $id: ${page.title} · ${page.author} · ${page.subtitle} · ${page.songs.size} songs on the first part · more ${page.next != null}")
    var next = page.next
    var parts = 1
    var total = page.songs.size
    while (next != null && parts < 5) {
        val more = music.playlistMore(next) ?: return println("  part ${parts + 1}: no answer")
        parts++
        total += more.songs.size
        println("  part $parts: ${more.songs.size} songs, first ${more.songs.firstOrNull()?.id} ${more.songs.firstOrNull()?.lengthSeconds}s · more ${more.next != null}")
        next = more.next
    }
    println("$total songs in $parts parts")
}

/** The account-free subscriptions feed for the channel ids given. */
private suspend fun subs(ids: List<String>) {
    val channels = ids.map { com.blazify.video.core.library.SavedChannel(it, it) }
    val started = System.currentTimeMillis()
    val latest = Engine().subscriptionFeed.latest(channels)
    println("${latest.size} videos in ${System.currentTimeMillis() - started} ms")
    latest.take(8).forEach { println("  ${it.id} ${it.lengthSeconds ?: "-"}s ${if (it.isShort) "short " else ""}${it.title.take(50)} · ${it.viewsText} · ${it.publishedText}") }
    // What new-video alerts would tell about from the last two days.
    val fresh = Engine().subscriptionFeed.uploadsSince(channels, System.currentTimeMillis() - 2 * 24 * 3_600_000L, shorts = true)
    println("${fresh.size} new in the last two days")
    fresh.take(5).forEach { (video, at) -> println("  ${video.id} at $at ${video.title.take(50)}") }
    com.blazify.video.core.net.Trouble.recent.takeLast(5).forEach { println("  trouble: $it") }
}


/** The seek-bar pictures of a video, and where the one at a minute in sits. */
private suspend fun storyboard(id: String) {
    val board = Engine().captions.storyboard(id)
    println("storyboard: $board")
    board?.let { println("at 1:00 -> ${it.frameAt(60_000, 600_000)}") }
}


private suspend fun cast(code: String, id: String) {
    val casting = Engine().casting("Blazix probe", sockets = null)
    val linked = casting.linkWithCode(code)
    println("link: $linked")
    if (linked !is com.blazify.video.core.cast.CodeAnswer.Linked) exitProcess(1)
    casting.checkLinked()
    println("targets: ${casting.targets.value}")
    val target = "tv:${linked.tv.screenId}"
    casting.connect(target)
    val watch = casting.watch { _, now -> now?.let { println("  ${it.link} ${it.state.videoId} playing=${it.state.playing} loading=${it.state.loading} at=${it.state.positionMs} of ${it.state.durationMs} vol=${it.state.volume} queue=${it.state.queue} ${it.problem ?: ""}") } }
    kotlinx.coroutines.delay(4_000)
    casting.play(com.blazify.video.core.cast.CastVideo(id, "Test", null, null), 20, listOf("eRsGyueVLvQ"))
    kotlinx.coroutines.delay(10_000)
    println("pause"); casting.pause(); kotlinx.coroutines.delay(4_000)
    println("seek 100s"); casting.seekTo(100_000); kotlinx.coroutines.delay(4_000)
    println("resume"); casting.resume(); kotlinx.coroutines.delay(4_000)
    println("volume 30"); casting.setVolume(30); kotlinx.coroutines.delay(4_000)
    println("now at ${casting.connection.value?.state?.positionAt(System.currentTimeMillis())}")
    watch.close()
    casting.disconnect(stopPlaying = false)
    kotlinx.coroutines.delay(1_000)
    exitProcess(0)
}

private suspend fun formats(doorKey: String, link: String) {
    val id = VideoId.fromLink(link) ?: return println("Give a door and a video link or id.")
    val http = Http()
    val door = ClientProfiles.defaults.profiles.firstOrNull { it.key == doorKey } ?: return println("No door $doorKey.")
    val visitor = Visitor(http).id()
    val info = (PlayerService(http).fetch(id, door, visitorData = visitor) as? PlayerResult.Answered)?.info ?: return println("No answer.")
    info.streams.sortedWith(compareBy({ it.kind }, { -(it.height ?: 0) })).forEach {
        println("${it.itag}\t${it.kind}\t${it.height ?: ""}\t${it.codecs.joinToString()}\t${it.mimeType.substringBefore(';')}")
    }
    http.close()
}

/** Which doors' answers carry the addresses the service's own players report watching to. */
private suspend fun tracking(id: String) {
    val visitor = Visitor(Http()).id()
    println("visitor ${visitor != null}")
    val client = java.net.http.HttpClient.newHttpClient()
    for (door in listOf(ClientProfiles.vision, ClientProfiles.web, ClientProfiles.mweb, ClientProfiles.vr, ClientProfiles.tv, ClientProfiles.phone, ClientProfiles.android)) {
        val body = """{"context":{"client":{"clientName":"${door.clientName}","clientVersion":"${door.clientVersion}","hl":"en","gl":"US"${visitor?.let { ",\"visitorData\":\"$it\"" } ?: ""}}},"videoId":"$id"}"""
        val request = java.net.http.HttpRequest.newBuilder(java.net.URI("https://www.youtube.com/youtubei/v1/player?prettyPrint=false"))
            .header("Content-Type", "application/json")
            .header("User-Agent", door.userAgent)
            .header("X-YouTube-Client-Name", door.clientNameId.toString())
            .header("X-YouTube-Client-Version", door.clientVersion)
            .apply { visitor?.let { header("X-Goog-Visitor-Id", it) } }
            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body))
            .build()
        val answer = runCatching { client.send(request, java.net.http.HttpResponse.BodyHandlers.ofString()).body() }.getOrNull().orEmpty()
        val status = Regex(""""status":\s*"([A-Z_]+)"""").find(answer)?.groupValues?.get(1)
        val urls = Regex(""""(videostats\w+Url)":\s*\{\s*"baseUrl":\s*"([^"]+)"""").findAll(answer).map { it.groupValues[1] + " " + it.groupValues[2].take(110) }.toList()
        println("${door.key}: $status")
        urls.forEach { println("   $it") }
    }
}

/** Asks the web endpoint [endpoint] with the [fields] (given on the command line as name=value pairs, before the file), as the app does with a visitor id, and saves the answer to [file]. */
private suspend fun raw(endpoint: String, fields: String, file: String) {
    val visitor = Visitor(Http()).id()
    val web = ClientProfiles.web
    val body = """{"context":{"client":{"clientName":"${web.clientName}","clientVersion":"${web.clientVersion}","hl":"en","gl":"US"${visitor?.let { ",\"visitorData\":\"$it\"" } ?: ""}}},${fields.trim().removePrefix("{").removeSuffix("}")}}"""
    val request = java.net.http.HttpRequest.newBuilder(java.net.URI("https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false"))
        .header("Content-Type", "application/json")
        .header("User-Agent", web.userAgent)
        .header("X-YouTube-Client-Name", web.clientNameId.toString())
        .header("X-YouTube-Client-Version", web.clientVersion)
        .apply { visitor?.let { header("X-Goog-Visitor-Id", it) } }
        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(body))
        .build()
    val answer = java.net.http.HttpClient.newHttpClient().send(request, java.net.http.HttpResponse.BodyHandlers.ofString()).body()
    java.io.File(file).writeText(answer)
    println("${answer.length} characters to $file")
}
