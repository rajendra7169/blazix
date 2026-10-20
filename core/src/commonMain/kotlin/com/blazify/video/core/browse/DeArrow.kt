package com.blazify.video.core.browse

import com.blazify.video.core.net.Http
import com.blazify.video.core.net.Recent
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * What viewers give a video in place of its own title and picture, to take the clickbait out, from the
 * open DeArrow project. Either may be missing. The picture is the moment of the video they picked, in
 * seconds.
 */
data class Branding(val title: String?, val pictureAtSeconds: Double?, val lengthSeconds: Double?) {

    /**
     * The video's own frame nearest the moment viewers picked, from the three the service keeps for every
     * video, a quarter, half and three quarters in; null when they picked none.
     */
    fun pictureFor(id: String): String? {
        val at = pictureAtSeconds ?: return null
        val length = lengthSeconds?.takeIf { it > 0 } ?: return null
        val share = at / length
        val frame = when {
            share < 0.375 -> 1
            share < 0.625 -> 2
            else -> 3
        }
        return "https://i.ytimg.com/vi/$id/mq$frame.jpg"
    }

    internal companion object {
        val NONE = Branding(null, null, null)
    }
}

/** Looks up what viewers gave videos in place of clickbait, keeping each answer a few hours. */
class DeArrow internal constructor(private val http: Http, now: () -> Long) {
    private val answers = Recent<String, Branding>(size = KEPT, keepMs = KEEP_MS, now = now)

    /** What viewers gave the video [id]; null when they gave it nothing, or it can't be asked. */
    suspend fun branding(id: String): Branding? =
        answers.get(id) { fetch(id) ?: Branding.NONE }?.takeIf { it != Branding.NONE }

    private suspend fun fetch(id: String): Branding? = try {
        val answer = http.client.get("https://sponsor.ajay.app/api/branding") { parameter("videoID", id) }
        if (answer.status.isSuccess()) readBranding(Json.parseToJsonElement(answer.bodyAsText())) else null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val KEPT = 600
        const val KEEP_MS = 6 * 60 * 60_000L
    }
}

/** The first title and picture viewers gave, not the uploader's own, that are locked in or not voted down. */
internal fun readBranding(answer: JsonElement): Branding? {
    val node = answer as? JsonObject ?: return null
    fun JsonElement.trusted(): Boolean {
        val item = this as? JsonObject ?: return false
        val original = (item["original"] as? JsonPrimitive)?.booleanOrNull ?: true
        val locked = (item["locked"] as? JsonPrimitive)?.booleanOrNull ?: false
        val votes = (item["votes"] as? JsonPrimitive)?.intOrNull ?: 0
        return !original && (locked || votes >= 0)
    }
    val title = (node["titles"] as? JsonArray).orEmpty().firstOrNull { it.trusted() }
        ?.let { ((it as JsonObject)["title"] as? JsonPrimitive)?.content }
        ?.let(::cleanTitle)
        ?.takeIf { it.isNotBlank() }
    val at = (node["thumbnails"] as? JsonArray).orEmpty().firstOrNull { it.trusted() }
        ?.let { ((it as JsonObject)["timestamp"] as? JsonPrimitive)?.doubleOrNull }
    val length = (node["videoDuration"] as? JsonPrimitive)?.doubleOrNull
    return if (title == null && at == null) Branding.NONE else Branding(title, at, length)
}

/** A viewer's title as shown: a ">" before a word only asks for it to be kept as written. */
internal fun cleanTitle(title: String): String = title.replace(Regex("(^|\\s)>(\\S)"), "$1$2").trim()

/**
 * [title] with its shouting calmed: when most of its words are in capitals, each is written with a capital
 * first letter only, except short well-known initials and words with numbers in them, such as 4K. A title
 * that isn't shouting is left alone.
 */
fun calmTitle(title: String): String {
    val words = title.split(' ')
    val lettered = words.filter { word -> word.count { it.isLetter() } >= 2 }
    val shouting = lettered.count { word -> word.filter { it.isLetter() }.all { it.isUpperCase() } }
    if (lettered.isEmpty() || shouting * 2 <= lettered.size) return title
    return words.joinToString(" ") { word ->
        val letters = word.filter { it.isLetter() }
        when {
            letters.length < 2 || !letters.all { it.isUpperCase() } -> word
            word.any { it.isDigit() } -> word
            letters in INITIALS -> word
            else -> word.lowercase().replaceFirstChar { it.uppercaseChar() }
        }
    }
}

private val INITIALS = setOf(
    "AI", "US", "USA", "UK", "EU", "UN", "TV", "PC", "PS", "DIY", "CEO", "FBI", "CIA", "NASA", "NBA", "NFL",
    "FIFA", "UFC", "WWE", "GPU", "CPU", "SSD", "RAM", "USB", "HDMI", "OLED", "LED", "LCD", "VR", "AR", "API",
    "BBC", "CNN", "MLB", "NHL", "GTA", "RPG", "FPS", "MMA", "DNA", "OK", "ID", "IQ", "HD", "UHD", "MP", "DJ",
)
