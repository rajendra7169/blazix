package com.blazify.video.core.service

import com.blazify.video.core.VideoId
import com.blazify.video.core.video.FormatChoice
import com.blazify.video.core.video.Playability
import com.blazify.video.core.video.PlaybackWish
import com.blazify.video.core.video.Stream
import com.blazify.video.core.video.StreamLink
import com.blazify.video.core.video.VideoInfo
import com.blazify.video.core.video.chooseFormats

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
    private val doors: () -> List<ClientProfile> = { ClientProfiles.defaults.profiles },
) {

    suspend fun resolve(id: VideoId, wish: PlaybackWish, audioOnly: Boolean = false): Resolution {
        val first = resolveOnce(id, wish, audioOnly)
        if (first is Resolution.Playable && first.wholeFile) return first
        // A visitor id the service has started to distrust gets every door the
        // bot check. A fresh one usually doesn't, so it is worth one more round.
        if (first.attempts.none { BOT_CHECK in it.outcome }) return first
        visitor.forget()
        val second = resolveOnce(id, wish, audioOnly)
        return if (second is Resolution.Playable || first !is Resolution.Playable) second else first
    }

    private suspend fun resolveOnce(id: VideoId, wish: PlaybackWish, audioOnly: Boolean): Resolution {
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

            val plainOnly = info.streams.filter { it.link is StreamLink.Plain }
            val choice = chooseFormats(plainOnly, wish, audioOnly) ?: run {
                attempts += DoorAttempt(door.key, "no plain links that fit")
                continue
            }

            val links = choice.streams()
            val startsOk = links.all { check.check(it.plainUrl(), door.userAgent) == StreamCheck.Outcome.Works }
            if (!startsOk) {
                attempts += DoorAttempt(door.key, "links refused at the start")
                continue
            }
            val wholeOk = links.all { stream ->
                val half = (stream.sizeBytes ?: 0) / 2
                half == 0L || check.check(stream.plainUrl(), door.userAgent, fromByte = half) == StreamCheck.Outcome.Works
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
