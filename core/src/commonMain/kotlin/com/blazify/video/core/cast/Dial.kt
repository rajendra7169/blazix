package com.blazify.video.core.cast

import com.blazify.video.core.net.Http
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay

/** A TV found on the network that can start apps for a phone, with where its apps live. */
data class DialTv(
    /** Where its apps are started and asked about, ending in a slash. */
    val appsUrl: String,
    val name: String?,
    val model: String?,
    val maker: String?,
    /** Its lasting id, the same one a cast device of the same TV reports. */
    val id: String?,
)

/**
 * DIAL, the way TVs with the service's app (most smart TVs, streaming sticks and game consoles) let
 * a phone on the same network start the app and learn its screen id for the TV link. The platform
 * finds the TVs by asking the network, and hands each answer's description address here.
 */
class DialApps internal constructor(private val http: Http) {

    /** Reads the description at [location], from a TV's answer on the network; null when it isn't a DIAL TV. */
    suspend fun describe(location: String): DialTv? {
        val answer = quietly { http.client.get(location) } ?: return null
        if (!answer.status.isSuccess()) return null
        val apps = answer.headers["Application-URL"] ?: return null
        val xml = quietly { answer.bodyAsText() } ?: ""
        return DialTv(
            appsUrl = if (apps.endsWith("/")) apps else "$apps/",
            name = xmlTag(xml, "friendlyName"),
            model = xmlTag(xml, "modelName"),
            maker = xmlTag(xml, "manufacturer"),
            id = xmlTag(xml, "UDN")?.let(::plainId),
        )
    }

    /**
     * The screen id of the service's app on the TV at [appsUrl], starting the app first when it
     * isn't running; null when the TV has no such app or it doesn't start.
     */
    suspend fun screenId(appsUrl: String): String? {
        val app = appsUrl + APP_NAME
        appStatus(app)?.screenId?.let { return it }
        quietly {
            http.client.post(app) {
                contentType(ContentType.Text.Plain)
                setBody("")
            }
        } ?: return null
        repeat(START_ASKS) {
            delay(START_WAIT_MS)
            appStatus(app)?.screenId?.let { return it }
        }
        return null
    }

    private class AppStatus(val running: Boolean, val screenId: String?)

    private suspend fun appStatus(app: String): AppStatus? {
        val answer = quietly { http.client.get(app) } ?: return null
        if (!answer.status.isSuccess()) return null
        val xml = quietly { answer.bodyAsText() } ?: return null
        return AppStatus(xmlTag(xml, "state") == "running", xmlTag(xml, "screenId"))
    }

    companion object {
        private const val APP_NAME = "YouTube"
        private const val START_ASKS = 15
        private const val START_WAIT_MS = 1_000L

        /** What a phone sends on the network to find DIAL TVs, to the address and port in [SEARCH_ADDRESS] and [SEARCH_PORT]. */
        val SEARCH: String = listOf(
            "M-SEARCH * HTTP/1.1",
            "HOST: 239.255.255.250:1900",
            "MAN: \"ssdp:discover\"",
            "MX: 2",
            "ST: urn:dial-multiscreen-org:service:dial:1",
            "",
            "",
        ).joinToString("\r\n")

        const val SEARCH_ADDRESS = "239.255.255.250"
        const val SEARCH_PORT = 1900

        /** The description address in a TV's answer to [SEARCH]; null when the answer isn't a DIAL TV's. */
        fun locationIn(answer: String): String? {
            val lines = answer.lines()
            if (lines.none { it.substringBefore(':').trim().equals("ST", true) && it.contains("dial-multiscreen-org") }) return null
            return lines.firstOrNull { it.substringBefore(':').trim().equals("LOCATION", true) }?.substringAfter(':')?.trim()?.takeIf { it.startsWith("http") }
        }
    }
}

/** The text inside the first `<tag>` of [xml], whatever its namespace prefix; null when there is none. */
internal fun xmlTag(xml: String, tag: String): String? {
    val open = Regex("<(?:[A-Za-z0-9_]+:)?$tag(?:\\s[^>]*)?>").find(xml) ?: return null
    val close = xml.indexOf("</", open.range.last + 1).takeIf { it >= 0 } ?: return null
    return xml.substring(open.range.last + 1, close).trim().takeIf { it.isNotEmpty() }?.let(::unescapeXml)
}

private fun unescapeXml(text: String): String =
    text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

/** A device id as cast devices and DIAL both give it, written one way: lower case, no dashes, no "uuid:". */
internal fun plainId(id: String): String = id.removePrefix("uuid:").replace("-", "").lowercase()
