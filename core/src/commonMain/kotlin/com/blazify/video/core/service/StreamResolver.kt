package com.blazify.video.core.service

import com.blazify.video.core.VideoId
import com.blazify.video.core.script.Challenges
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.Playability
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.video.Stream
import com.blazify.video.core.video.StreamLink
import com.blazify.video.core.video.VideoInfo
import com.blazify.video.core.video.chooseFormats
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import com.blazify.video.core.net.Diagnostics
import kotlin.time.TimeSource
import kotlinx.coroutines.coroutineScope

/** Why one door didn't give a playable stream, kept so failures can be explained. */
data class DoorAttempt(val door: String, val outcome: String)

sealed interface Resolution {
    val attempts: List<DoorAttempt>

    /**
     * Something to play. The player must send [userAgent] with every media request.
     * [wholeFile] is false when the links answered at the start but not further in,
     * so playback will stop early.
     */
    data class Playable(
        val info: VideoInfo,
        val choice: FormatChoice,
        val door: ClientProfile,
        val userAgent: String,
        val wholeFile: Boolean,
        override val attempts: List<DoorAttempt>,
    ) : Resolution

    /**
     * A broadcast that is live now: one address, [manifest], that keeps growing as
     * it goes, rather than files. The player must send [userAgent] with every request.
     */
    data class Live(
        val info: VideoInfo,
        val manifest: String,
        val door: ClientProfile,
        val userAgent: String,
        override val attempts: List<DoorAttempt>,
    ) : Resolution

    /** Every door that answered refused, and [reason] is what the service said. */
    data class Refused(val reason: String, override val attempts: List<DoorAttempt>) : Resolution

    data class NothingWorked(override val attempts: List<DoorAttempt>) : Resolution
}

/**
 * Turns a video id into something playable by trying each door in order until
 * one gives links that really answer, at the start and halfway through. Every
 * door is asked as the same visitor.
 *
 * A door whose links only answer at the start is remembered and used when no
 * door does better, so the person gets the first part rather than nothing.
 */
class StreamResolver(
    private val players: PlayerService,
    private val scripts: PlayerScripts,
    private val check: StreamCheck,
    private val visitor: Visitor,
    private val challenges: Challenges,
    private val doors: () -> List<ClientProfile> = { ClientProfiles.defaults.profiles },
) {

    /**
     * With [streamFirst], for a player that plays the single stream a door gives (as the iPhone's does), a
     * door with one is taken at once, without checking the links of its files, which that player doesn't use.
     */
    suspend fun resolve(id: VideoId, wish: PlaybackWish, audioOnly: Boolean = false, streamFirst: Boolean = false): Resolution {
        val started = TimeSource.Monotonic.markNow()
        val found = resolveTwice(id, wish, audioOnly, streamFirst)
        // How each video was found, for the problem report: which door, how long, and every door that didn't.
        val ms = started.elapsedNow().inWholeMilliseconds
        val tried = found.attempts.joinToString("; ") { "${it.door}: ${it.outcome}" }.ifEmpty { "first door" }
        when (found) {
            is Resolution.Playable -> Diagnostics.add(
                if (ms > SLOW_FIND_MS || !found.wholeFile) Diagnostics.Level.Warning else Diagnostics.Level.Info,
                "find ${id.value} in $ms ms through ${found.door.key}${if (found.wholeFile) "" else ", links stop partway"}${if (audioOnly) ", sound only" else ""}; before it: $tried",
            )
            is Resolution.Live -> Diagnostics.info("video", "find ${id.value} (live) in $ms ms through ${found.door.key}")
            is Resolution.Refused -> Diagnostics.warn("video", "find ${id.value} refused in $ms ms: ${found.reason}; $tried")
            is Resolution.NothingWorked -> Diagnostics.problem("video", "find ${id.value} failed in $ms ms: $tried")
        }
        return found
    }

    private suspend fun resolveTwice(id: VideoId, wish: PlaybackWish, audioOnly: Boolean, streamFirst: Boolean): Resolution {
        val first = resolveOnce(id, wish, audioOnly, streamFirst)
        if (first is Resolution.Live || (first is Resolution.Playable && first.wholeFile)) return first
        // A visitor id the service has started to distrust gets every door the
        // bot check. A fresh one usually doesn't, so it is worth one more round.
        if (first.attempts.none { BOT_CHECK in it.outcome }) return first
        visitor.forget()
        val second = resolveOnce(id, wish, audioOnly, streamFirst)
        return if (second is Resolution.Playable || second is Resolution.Live || first !is Resolution.Playable) second else first
    }

    private suspend fun resolveOnce(id: VideoId, wish: PlaybackWish, audioOnly: Boolean, streamFirst: Boolean): Resolution {
        val attempts = mutableListOf<DoorAttempt>()
        val refusals = mutableListOf<String>()
        var answered = 0
        var partial: Resolution.Playable? = null
        var script: PlayerScript? = null
        val visitorId = visitor.id()

        for (door in doors()) {
            if (door.needsPoToken) {
                attempts += DoorAttempt(door.key, "skipped: needs a proof-of-origin token")
                continue
            }
            val timestamp = if (door.needsPlayerScript) {
                script = script ?: scripts.current()
                script?.signatureTimestamp ?: run {
                    attempts += DoorAttempt(door.key, "skipped: player script not found")
                    continue
                }
            } else {
                null
            }

            val info = when (val result = players.fetch(id, door, signatureTimestamp = timestamp, visitorData = visitorId)) {
                is PlayerResult.Failed -> {
                    attempts += DoorAttempt(door.key, result.problem)
                    continue
                }
                is PlayerResult.Answered -> result.info
            }
            answered++
            val refused = info.playability as? Playability.Refused
            if (refused != null) {
                attempts += DoorAttempt(door.key, "${refused.status}: ${refused.reason.orEmpty()}")
                refusals += refused.reason ?: refused.status
                continue
            }

            // A broadcast that is live now comes as one growing address, not as files,
            // and can only be watched, not kept.
            if (info.isLive) {
                if (audioOnly) {
                    attempts += DoorAttempt(door.key, "live: can't be kept")
                    continue
                }
                val manifest = info.hlsManifestUrl ?: run {
                    attempts += DoorAttempt(door.key, "live, but no live address")
                    continue
                }
                if (check.check(manifest, door.userAgent) != StreamCheck.Outcome.Works) {
                    attempts += DoorAttempt(door.key, "live address refused")
                    continue
                }
                return Resolution.Live(info, manifest, door, door.userAgent, attempts.toList())
            }

            // A door that needs the player script hands out links with challenges:
            // the formats are picked first, and only the chosen links are solved.
            val usable = if (door.needsPlayerScript) {
                info.streams
            } else {
                info.streams.filter { it.link is StreamLink.Plain }
            }
            val picked = chooseFormats(usable, wish, audioOnly) ?: run {
                attempts += DoorAttempt(door.key, "no links that fit")
                continue
            }
            if (streamFirst && !audioOnly && !door.needsPlayerScript && info.hlsManifestUrl != null) {
                return Resolution.Playable(info, picked, door, door.userAgent, wholeFile = true, attempts.toList())
            }
            val choice = if (door.needsPlayerScript) {
                val playerScript = script
                if (playerScript == null || !challenges.canSolve(playerScript)) {
                    attempts += DoorAttempt(door.key, "can't solve this player's challenges")
                    continue
                }
                picked.solvedWith(playerScript) ?: run {
                    attempts += DoorAttempt(door.key, "challenges not solved")
                    continue
                }
            } else {
                picked
            }

            // Every link is checked at its start and halfway through, all at once,
            // so checking costs one round trip instead of one for each.
            val links = choice.streams()
            val (startsOk, wholeOk) = coroutineScope {
                val starts = links.map { stream -> async { check.check(stream.plainUrl(), door.userAgent) == StreamCheck.Outcome.Works } }
                val halves = links.map { stream ->
                    async {
                        val half = (stream.sizeBytes ?: 0) / 2
                        // Only a refusal says the links stop partway; a check that couldn't get through on a slow
                        // connection says nothing, and walking on to the other doors for it costs far more.
                        half == 0L || check.check(stream.plainUrl(), door.userAgent, fromByte = half) !is StreamCheck.Outcome.Refused
                    }
                }
                starts.awaitAll().all { it } to halves.awaitAll().all { it }
            }
            if (!startsOk) {
                attempts += DoorAttempt(door.key, "links refused at the start")
                continue
            }
            val playable = Resolution.Playable(info, choice, door, door.userAgent, wholeOk, attempts.toList())
            if (wholeOk) return playable

            attempts += DoorAttempt(door.key, "links stop partway")
            partial = partial ?: playable
        }
        partial?.let { return it.copy(attempts = attempts.toList()) }
        if (answered > 0 && refusals.size == answered) {
            val reason = refusals.groupingBy { it }.eachCount().maxBy { it.value }.key
            return Resolution.Refused(reason, attempts)
        }
        return Resolution.NothingWorked(attempts)
    }

    /** The choice with every link's challenges solved, or null when one can't be. */
    private suspend fun FormatChoice.solvedWith(script: PlayerScript): FormatChoice? {
        suspend fun solve(stream: Stream): Stream? {
            val link = when (val link = stream.link) {
                is StreamLink.Plain -> {
                    if (Challenges.queryValue(link.url, "n") == null) return stream
                    challenges.solve(script, link.url)?.applyTo(link.url) ?: return null
                }
                is StreamLink.Scrambled -> {
                    val solved = challenges.solve(script, link.url, link.parameter, link.signature)
                    if (solved?.signature == null) return null
                    solved.applyTo(link.url, link.parameter)
                }
                StreamLink.None -> return null
            }
            return stream.copy(link = StreamLink.Plain(link))
        }
        return when (this) {
            is FormatChoice.Separate -> FormatChoice.Separate(solve(video) ?: return null, solve(audio) ?: return null)
            is FormatChoice.Combined -> FormatChoice.Combined(solve(stream) ?: return null)
            is FormatChoice.AudioOnly -> FormatChoice.AudioOnly(solve(audio) ?: return null)
        }
    }

    private companion object {
        /** What the service says when it suspects the visitor, in every door's refusal. */
        const val BOT_CHECK = "not a bot"
    }
}

/** The streams a choice will play. */
fun FormatChoice.streams(): List<Stream> = when (this) {
    is FormatChoice.Separate -> listOf(video, audio)
    is FormatChoice.Combined -> listOf(stream)
    is FormatChoice.AudioOnly -> listOf(audio)
}

private fun Stream.plainUrl() = (link as StreamLink.Plain).url

/** Finding a video longer than this is noted as slow. */
private const val SLOW_FIND_MS = 3_000L

private fun Diagnostics.add(level: Diagnostics.Level, text: String) = when (level) {
    Diagnostics.Level.Info -> info("video", text)
    Diagnostics.Level.Warning -> warn("video", text)
    Diagnostics.Level.Problem -> problem("video", text)
}
