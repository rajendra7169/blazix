package com.blazify.video.core.browse

import kotlin.math.ceil

/** What a chat replay needs next, as the video plays on. */
enum class ReplayNeed {
    /** Enough is in hand for the moments coming up. */
    Enough,

    /** Ask for what follows, with [ChatLog.next]. */
    More,

    /** The video jumped: ask again from where it is now, with [ChatLog.seekKey] or the first key. */
    Again,
}

/**
 * The chat as its sheet shows it, oldest first, kept to the last [most] messages, the same on every
 * platform, which only does the asking and the waiting.
 *
 * For a live chat, each answer's messages are let out a few at a time over the wait before the next
 * answer, so they come in as people write them rather than all at once; the first answer, what was
 * said before the sheet opened, shows at once. For a chat replay, messages are held until the video
 * reaches the moment each was written at, and a jump in the video starts the replay again from there.
 */
class ChatLog(private val most: Int) {

    /** A chat that keeps the last 250 messages. */
    constructor() : this(MOST_SHOWN)

    /** The messages shown, oldest first. */
    var messages: List<ChatMessage> = emptyList()
        private set

    /** The key to ask for what comes next, or null once the chat is over. */
    var next: String? = null
        private set

    /** In a chat replay, the key to start again from another moment. */
    var seekKey: String? = null
        private set

    /** The ways the chat can be read, such as Top chat and Live chat, once the first answer has come. */
    var modes: List<ChatMode> = emptyList()
        private set

    /** How long to wait before asking again, as the last answer asked, kept between [MIN_WAIT_MS] and [MAX_WAIT_MS]. */
    var waitMs: Long = DEFAULT_CHAT_WAIT_MS
        private set

    /** Whether an answer has come since the chat started, or since the replay started again. */
    var started: Boolean = false
        private set

    // Messages come in but not shown yet: let out over the wait, live, or waiting for the video, replayed.
    private var held: List<ChatMessage> = emptyList()
    private var heldFrom = 0L
    private var heldOver = 1L
    private var shownOfHeld = 0

    // For a replay: where the video was last time, and when the last answer came.
    private var lastPositionMs: Long? = null
    private var answeredAt = Long.MIN_VALUE / 2

    /** Takes a live chat's answer, which came at [nowMs]; returns how many messages show at once. */
    fun take(page: ChatPage, nowMs: Long): Int {
        // Anything still held from the answer before comes in now, so nothing is lost when answers come early.
        val flushed = flush()
        drop(page.removed, page.removedAuthors)
        val known = messages.mapTo(HashSet()) { it.id }
        val fresh = page.messages.filter { it.id !in known }
        next = page.next
        waitMs = page.waitMs.coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)
        if (page.modes.isNotEmpty()) modes = page.modes
        if (!started) {
            started = true
            show(fresh)
            return flushed + fresh.size
        }
        held = fresh
        heldFrom = nowMs
        heldOver = waitMs
        shownOfHeld = 0
        return flushed
    }

    /** Lets out the live messages whose turn has come by [nowMs]; returns how many came in. */
    fun letOut(nowMs: Long): Int {
        if (held.isEmpty()) return 0
        val share = ((nowMs - heldFrom).toDouble() / heldOver).coerceIn(0.0, 1.0)
        val due = ceil(held.size * share).toInt().coerceIn(shownOfHeld, held.size)
        val coming = held.subList(shownOfHeld, due)
        shownOfHeld = due
        show(coming)
        if (shownOfHeld >= held.size) held = emptyList()
        return coming.size
    }

    /** Takes a chat replay's answer, which came at [nowMs]: its messages wait for their moment in the video. */
    fun takeReplay(page: ChatPage, nowMs: Long) {
        started = true
        answeredAt = nowMs
        drop(page.removed, page.removedAuthors)
        val known = (messages + held).mapTo(HashSet()) { it.id }
        held = (held + page.messages.filter { it.id !in known }).sortedBy { it.offsetMs ?: 0 }
        next = page.next
        page.seekKey?.let { seekKey = it }
        waitMs = page.waitMs.coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)
        if (page.modes.isNotEmpty()) modes = page.modes
    }

    /**
     * What a chat replay needs with the video at [positionMs], at [nowMs]. A jump back, or far ahead of
     * what is in hand, clears the chat and asks again from there; nearing the end of what is in hand
     * asks for what follows, no more often than once a second.
     */
    fun replayNeed(positionMs: Long, nowMs: Long): ReplayNeed {
        val before = lastPositionMs
        lastPositionMs = positionMs
        if (!started) return ReplayNeed.Again
        val lastHeld = held.lastOrNull()?.offsetMs ?: messages.lastOrNull()?.offsetMs ?: 0
        if (before != null && (positionMs < before - JUMP_MS || (positionMs > before + JUMP_MS && positionMs > lastHeld + FAR_AHEAD_MS))) {
            clear()
            lastPositionMs = positionMs
            return ReplayNeed.Again
        }
        val inHand = held.any { (it.offsetMs ?: 0) > positionMs + AHEAD_MS }
        return if (next != null && !inHand && nowMs - answeredAt >= MIN_ASK_GAP_MS) ReplayNeed.More else ReplayNeed.Enough
    }

    /** Shows the replayed messages written up to [positionMs] into the video; returns how many came in. */
    fun showUpTo(positionMs: Long): Int {
        val due = held.takeWhile { (it.offsetMs ?: 0) <= positionMs }
        if (due.isEmpty()) return 0
        held = held.drop(due.size)
        show(due)
        return due.size
    }

    /** Forgets every message, as when the replay starts again from another moment. */
    fun clear() {
        messages = emptyList()
        held = emptyList()
        shownOfHeld = 0
        next = null
        started = false
        lastPositionMs = null
        answeredAt = Long.MIN_VALUE / 2
    }

    private fun show(coming: List<ChatMessage>) {
        if (coming.isEmpty()) return
        messages = (messages + coming).takeLast(most)
    }

    private fun flush(): Int {
        if (held.isEmpty()) return 0
        val rest = held.drop(shownOfHeld)
        held = emptyList()
        shownOfHeld = 0
        show(rest)
        return rest.size
    }

    private fun drop(ids: List<String>, authors: List<String>) {
        if (ids.isEmpty() && authors.isEmpty()) return
        val gone = ids.toSet()
        val goneAuthors = authors.toSet()
        fun keep(message: ChatMessage) = message.id !in gone && message.authorChannelId !in goneAuthors
        messages = messages.filter(::keep)
        val before = held.size
        held = held.filter(::keep)
        if (held.size != before) shownOfHeld = shownOfHeld.coerceAtMost(held.size)
    }

    private companion object {
        const val MOST_SHOWN = 250
        const val MIN_WAIT_MS = 1_000L
        const val MAX_WAIT_MS = 10_000L

        /** A move of the video bigger than this between two looks is a jump, not playing on. */
        const val JUMP_MS = 5_000L

        /** A jump ahead past what is in hand by more than this asks again from there. */
        const val FAR_AHEAD_MS = 30_000L

        /** Replayed messages are asked for while fewer than this many milliseconds of them are in hand. */
        const val AHEAD_MS = 10_000L
        const val MIN_ASK_GAP_MS = 1_000L
    }
}
