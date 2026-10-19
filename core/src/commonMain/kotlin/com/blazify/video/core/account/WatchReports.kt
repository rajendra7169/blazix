package com.blazify.video.core.account

import com.blazify.video.core.net.Diagnostics
import com.blazify.video.core.net.Http
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import com.blazify.video.core.service.ClientProfiles
import com.blazify.video.core.service.PlayerService
import com.blazify.video.core.service.WebApi
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put

/**
 * Tells the signed-in person's account what they watch, as the service's own players do, so their
 * history and where they stopped are the same on every device signed in to it: the start of a video
 * once it has played a few seconds, then where it is every so often, when it pauses and when it is left.
 * Only the person's own account hears it, and only while they keep a history.
 */
class WatchReports internal constructor(
    private val api: WebApi,
    private val http: Http,
    private val cookies: () -> String?,
    private val now: () -> Long,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var session: Session? = null

    private class Session(val id: String) {
        val cpn = freshCpn()
        @Volatile var playbackUrl: String? = null
        @Volatile var watchtimeUrl: String? = null
        var asked = false
        var sentSeconds = 0.0
        var sentAt = 0L
        var positionMs = 0L
        var wasPlaying = false
    }

    /**
     * Called as the player's state changes: the video [id] at [positionMs], whether it [playing], and
     * whether the person wants it remembered ([allowed]: signed in, keeping a history, not incognito,
     * the sound on and on this device rather than a TV, which tells the account itself).
     */
    fun update(id: String?, positionMs: Long, playing: Boolean, allowed: Boolean) {
        val before = session
        if (id == null || !allowed || cookies() == null) {
            before?.let(::finish)
            session = null
            return
        }
        if (before?.id != id) {
            before?.let(::finish)
            session = Session(id)
        }
        val now = session ?: return
        now.positionMs = positionMs
        if (!now.asked && playing && positionMs >= STARTED_MS) {
            now.asked = true
            now.sentAt = now()
            scope.launch { start(now) }
        }
        val ready = now.watchtimeUrl != null
        when {
            ready && playing && now() - now.sentAt >= EVERY_MS -> watchtime(now, "playing")
            ready && !playing && now.wasPlaying -> watchtime(now, "paused")
        }
        now.wasPlaying = playing
    }

    /** Finds where the service wants this viewing reported, then reports its start. */
    private suspend fun start(session: Session) {
        Diagnostics.info("account", "${session.id}: finding where to report watching")
        val answer = api.call("player") {
            put("videoId", session.id)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val tracking = answer.obj("playbackTracking")
        val playback = tracking.str("videostatsPlaybackUrl", "baseUrl")
        val watchtime = tracking.str("videostatsWatchtimeUrl", "baseUrl")
        if (playback == null || watchtime == null) {
            Diagnostics.warn("account", "${session.id}: the service gave nowhere to report it was watched")
            return
        }
        session.playbackUrl = playback
        session.watchtimeUrl = watchtime
        val at = seconds(session.positionMs)
        send(session, playback, "&cmt=$at")
        session.sentSeconds = session.positionMs / 1000.0
        session.sentAt = now()
    }

    private fun watchtime(session: Session, state: String) {
        val url = session.watchtimeUrl ?: return
        val from = seconds((session.sentSeconds * 1000).toLong())
        val to = seconds(session.positionMs)
        session.sentSeconds = session.positionMs / 1000.0
        session.sentAt = now()
        scope.launch { send(session, url, "&st=$from&et=$to&cmt=$to&state=$state") }
    }

    private fun finish(session: Session) {
        if (session.watchtimeUrl != null && session.positionMs / 1000.0 > session.sentSeconds) watchtime(session, "paused")
    }

    private suspend fun send(session: Session, base: String, extra: String) {
        val signedIn = cookies() ?: return
        val web = ClientProfiles.web
        val url = base.replace("https://s.youtube.com", PlayerService.ORIGIN) +
            "&ver=2&cpn=${session.cpn}&c=${web.clientName}&cver=${web.clientVersion}&el=detailpage" + extra
        try {
            val answer = http.client.get(url) {
                header(HttpHeaders.UserAgent, web.userAgent)
                header(HttpHeaders.Cookie, signedIn)
                header(HttpHeaders.Referrer, "${PlayerService.ORIGIN}/watch?v=${session.id}")
                authorization(signedIn, PlayerService.ORIGIN, now() / 1000)?.let { header(HttpHeaders.Authorization, it) }
            }
            if (!answer.status.isSuccess()) {
                Diagnostics.warn("account", "${session.id}: watching wasn't recorded (${answer.status.value})")
            } else {
                Diagnostics.info("account", "${session.id}: told the account ${if ("watchtime" in base) "where it is" else "it started"} (${answer.status.value})")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.warn("account", "${session.id}: watching couldn't be recorded: ${e::class.simpleName}")
        }
    }

    private companion object {
        /** A viewing counts once it has played this far, so a video skipped at once isn't remembered. */
        const val STARTED_MS = 3_000L

        /** How often, while playing, the account hears where the video is. */
        const val EVERY_MS = 40_000L

        const val CPN_LETTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"

        /** The id the service's players give each viewing. */
        fun freshCpn(): String = (1..16).map { CPN_LETTERS[Random.nextInt(CPN_LETTERS.length)] }.joinToString("")

        fun seconds(ms: Long): String = "${ms / 1000}.${(ms % 1000).toString().padStart(3, '0')}"
    }
}
