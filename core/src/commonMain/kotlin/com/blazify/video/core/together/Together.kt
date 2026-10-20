package com.blazify.video.core.together

/** A video as a watch-together room passes it around: enough to open it and to show what it is. */
data class TogetherVideo(
    val id: String,
    val title: String,
    val channel: String,
    val durationMs: Long,
    val picture: String,
)

/** Someone in the room, or asking to come in. */
data class TogetherMember(val id: String, val name: String, val isHost: Boolean, val connected: Boolean)

/**
 * Where the room is: the video, whether it plays, and where it was at a moment on the server's
 * clock, from which anyone can work out where it is now.
 */
data class RoomPlayback(
    val video: TogetherVideo?,
    val playing: Boolean,
    val positionMs: Long,
    val atServerMs: Long,
    val revision: Long,
) {
    /** Where the video is at [serverNowMs] on the server's clock: moved on by the time since, while it plays. */
    fun positionAt(serverNowMs: Long): Long {
        val moved = if (playing && atServerMs > 0) (serverNowMs - atServerMs).coerceAtLeast(0) else 0
        val at = positionMs + moved
        return if (video != null && video.durationMs > 0) at.coerceAtMost(video.durationMs) else at
    }

    companion object {
        /** A room where nothing has been chosen yet. */
        val nothing = RoomPlayback(null, playing = false, positionMs = 0, atServerMs = 0, revision = 0)
    }
}

/** Where watching together stands for this person. */
sealed interface TogetherState {
    /** Not in a room. */
    data object Idle : TogetherState

    /** Reaching the server, which can take a while when it has been asleep. */
    data object Connecting : TogetherState

    /** Asked to come into the room [code]; its host has still to let them in. */
    data class Asking(val code: String) : TogetherState

    /** In the room [code] as [me], with everyone in it; [hostId] chooses what plays. */
    data class InRoom(val code: String, val me: String, val hostId: String, val members: List<TogetherMember>) : TogetherState {
        val isHost: Boolean get() = me == hostId
        val host: TogetherMember? get() = members.firstOrNull { it.id == hostId }
    }

    /** Out of the room, for the [reason] given, such as the host turning them away. */
    data class Ended(val reason: String) : TogetherState
}

/** What this phone's player is doing, as the room's logic sees it. */
data class LocalPlay(val videoId: String?, val positionMs: Long, val playing: Boolean, val loading: Boolean)

/** One thing a guest's player does to be where the room is. */
sealed interface FollowStep {
    /** Opens [video] at [atMs], playing or not. */
    data class Open(val video: TogetherVideo, val atMs: Long, val play: Boolean) : FollowStep

    data class SeekTo(val atMs: Long) : FollowStep

    data object Play : FollowStep

    data object Pause : FollowStep
}

/** One thing the host's room is told, as the host's own player changes. */
sealed interface LeadStep {
    /** A new video for everyone. */
    data class Share(val video: TogetherVideo) : LeadStep

    data class Play(val atMs: Long) : LeadStep

    data class Pause(val atMs: Long) : LeadStep

    data class Seek(val atMs: Long) : LeadStep
}

/**
 * The room's rules, the same on every platform: how far a guest may drift before being moved,
 * and what the host's player doing something new means for everyone else.
 */
object TogetherRules {
    /** A guest this far from the room is moved to where it is. */
    const val DRIFT_MS = 1_500L

    /** The host's player this far from where the room thinks it is counts as a jump. */
    const val JUMP_MS = 2_500L

    /** A guest seeking while the video plays lands this much ahead, for the time the seek itself takes. */
    const val SEEK_LEAD_MS = 300L

    /** What a guest's player, doing [local], should do to be where [room] is at [serverNowMs]. */
    fun follow(room: RoomPlayback, local: LocalPlay, serverNowMs: Long): List<FollowStep> {
        val video = room.video ?: return emptyList()
        val target = room.positionAt(serverNowMs)
        if (local.videoId != video.id) return listOf(FollowStep.Open(video, target, room.playing))
        // Still opening: it is told where to be once it can play.
        if (local.loading) return emptyList()
        val steps = mutableListOf<FollowStep>()
        if (kotlin.math.abs(local.positionMs - target) > DRIFT_MS) {
            steps += FollowStep.SeekTo(if (room.playing) target + SEEK_LEAD_MS else target)
        }
        if (room.playing && !local.playing) steps += FollowStep.Play
        if (!room.playing && local.playing) steps += FollowStep.Pause
        return steps
    }

    /**
     * What the room should be told when the host's player is doing [local] with [video] open, and
     * the room is at [room]: a new video shared, playing or pausing to match, or a jump in time.
     */
    fun lead(room: RoomPlayback, local: LocalPlay, video: TogetherVideo?, serverNowMs: Long): List<LeadStep> {
        // A video opened from a link has no title or length until it is read, and the room needs both:
        // the server takes a missing length as three minutes and holds everyone there.
        if (video == null || local.videoId != video.id || video.title.isBlank() || video.durationMs <= 0) return emptyList()
        if (room.video?.id != video.id) return listOf(LeadStep.Share(video))
        if (local.loading) return emptyList()
        return when {
            local.playing && !room.playing -> listOf(LeadStep.Play(local.positionMs))
            !local.playing && room.playing -> listOf(LeadStep.Pause(local.positionMs))
            kotlin.math.abs(local.positionMs - room.positionAt(serverNowMs)) > JUMP_MS -> listOf(LeadStep.Seek(local.positionMs))
            else -> emptyList()
        }
    }

    /** A room code as typed, tidied: letters and digits only, in capitals. */
    fun tidyCode(typed: String): String = typed.filter { it.isLetterOrDigit() }.uppercase()

    /** The invitation to share: the code, and a link that opens the app at the room. */
    fun invitation(code: String): String = "Watch with me on Blazix: room $code\nblazix://together?room=$code"
}
