package com.blazify.video.core.cast

import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.net.Http
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.str
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A TV with the service's app on it that this phone may play to: linked once by the code the TV
 * shows, or met on the network or through a cast device. Linked TVs are remembered, so they can be
 * played to again without the code.
 */
@Serializable
data class LinkedTv(
    /** The TV app's own lasting id. */
    val screenId: String,
    /** What the TV calls itself. */
    val name: String,
    /** The pass the service gives for playing to this TV. */
    val token: String,
    /** When [token] runs out, in milliseconds since 1970. */
    val tokenExpires: Long,
)

/** What came of trying the code a TV shows. */
sealed interface CodeAnswer {
    data class Linked(val tv: LinkedTv) : CodeAnswer

    /** No TV shows that code: mistyped, or the TV has moved on to a new one. */
    data object WrongCode : CodeAnswer

    /** The service couldn't be reached to ask. */
    data object NoConnection : CodeAnswer
}

/**
 * The service's own way of linking a phone to the app on a TV, the one its TV app offers under
 * Settings, Link with TV code: the code gives the TV's lasting id and a pass, and the pass is
 * renewed from the id when it runs out.
 */
class TvLinks internal constructor(private val http: Http, private val now: () -> Long) {

    /** Links the TV showing [code], its 12 digits with or without spaces. */
    suspend fun withCode(code: String): CodeAnswer {
        val digits = code.filter { it.isDigit() }
        if (digits.length != CODE_DIGITS) return CodeAnswer.WrongCode
        val answer = try {
            post("pairing/get_screen", "pairing_code" to digits)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return CodeAnswer.NoConnection
        }
        val screen = answer?.obj("screen") ?: return CodeAnswer.WrongCode
        return CodeAnswer.Linked(
            LinkedTv(
                screenId = screen.str("screenId") ?: return CodeAnswer.WrongCode,
                name = screen.str("name") ?: DEFAULT_NAME,
                token = screen.str("loungeToken") ?: return CodeAnswer.WrongCode,
                tokenExpires = screen.long("expiration") ?: (now() + DEFAULT_LIFESPAN_MS),
            ),
        )
    }

    /** A pass for the TV app [screenId], as one met on the network or through a cast device hands over; null when refused. */
    suspend fun forScreen(screenId: String, name: String): LinkedTv? {
        val answer = quietly { post("pairing/get_lounge_token_batch", "screen_ids" to screenId) } ?: return null
        val screen = answer.arr("screens")?.firstOrNull() ?: return null
        val token = screen.str("loungeToken") ?: return null
        return LinkedTv(screenId, name, token, screen.long("expiration") ?: (now() + DEFAULT_LIFESPAN_MS))
    }

    /** [tv] as it is when its pass has time left, or with a fresh one; null when the service refuses a new one. */
    suspend fun fresh(tv: LinkedTv): LinkedTv? =
        if (tv.tokenExpires - now() > RENEW_BEFORE_MS) tv else forScreen(tv.screenId, tv.name)

    /** Which of [tvs] have the app open now, by screen id. */
    suspend fun online(tvs: List<LinkedTv>): Set<String> {
        if (tvs.isEmpty()) return emptySet()
        val answer = quietly { post("pairing/get_screen_availability", "lounge_token" to tvs.joinToString(",") { it.token }) }
            ?: return emptySet()
        val byToken = tvs.associateBy { it.token }
        return answer.arr("screens").orEmpty().mapNotNullTo(HashSet()) { screen ->
            byToken[screen.str("loungeToken")]?.screenId?.takeIf { screen.str("status") == "online" }
        }
    }

    private suspend fun post(path: String, vararg fields: Pair<String, String>): JsonElement? {
        val answer = http.client.submitForm(LOUNGE + path, Parameters.build { fields.forEach { (key, value) -> append(key, value) } })
        if (!answer.status.isSuccess()) return null
        return runCatching { EngineJson.parseToJsonElement(answer.bodyAsText()) }.getOrNull()
    }

    private companion object {
        const val CODE_DIGITS = 12
        const val DEFAULT_NAME = "TV"

        /** How long a pass lasts when the service doesn't say: two weeks, as it usually gives. */
        const val DEFAULT_LIFESPAN_MS = 14 * 24 * 60 * 60_000L

        /** A pass is renewed a day before it runs out. */
        const val RENEW_BEFORE_MS = 24 * 60 * 60_000L
    }
}

/** Where the service's TV link lives. */
internal const val LOUNGE = "https://www.youtube.com/api/lounge/"

/** A number the service sends either as a number or as text. */
internal fun JsonElement.long(key: String): Long? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.content?.toLongOrNull()

/** [block]'s answer, or null when it fails; a cancelled caller still stops. */
internal suspend fun <T> quietly(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
