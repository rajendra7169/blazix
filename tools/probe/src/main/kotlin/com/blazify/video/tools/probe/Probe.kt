package com.blazify.video.tools.probe

import com.blazify.video.core.VideoId
import com.blazify.video.core.net.Http
import com.blazify.video.core.service.ClientProfiles
import com.blazify.video.core.service.PlayerResult
import com.blazify.video.core.service.PlayerScripts
import com.blazify.video.core.service.PlayerService
import com.blazify.video.core.service.StreamCheck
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
 */
fun main(args: Array<String>) = runBlocking {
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
