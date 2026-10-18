package com.blazify.video.core.service

import com.blazify.video.core.net.EngineJson
import kotlinx.serialization.Serializable

/**
 * One "door" into the service: the identity a request presents, which decides
 * what comes back. Some doors hand out plain stream links, others scrambled
 * ones that need the player script, and some refuse without a proof-of-origin
 * token. Which door works changes over time, so they are tried in order and the
 * table can be replaced without an app update.
 */
@Serializable
data class ClientProfile(
    /** Our own short name for the door, used in logs and settings. */
    val key: String,
    val clientName: String,
    val clientVersion: String,
    /** The number the service expects in the client-name header. */
    val clientNameId: Int,
    val userAgent: String,
    val osName: String? = null,
    val osVersion: String? = null,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val androidSdkVersion: Int? = null,
    /** The page an embedded player claims to sit on, for the embedded doors. */
    val embedUrl: String? = null,
    /** Its links are scrambled, so the player script must be fetched and run. */
    val needsPlayerScript: Boolean = false,
    /** It refuses streams without a proof-of-origin token. */
    val needsPoToken: Boolean = false,
)

/** A replaceable list of doors, newest [version] wins. */
@Serializable
data class ClientProfileTable(
    val version: Int,
    val profiles: List<ClientProfile>,
)

object ClientProfiles {

    private const val WEB_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/141.0.0.0 Safari/537.36"

    val vr = ClientProfile(
        key = "vr",
        clientName = "ANDROID_VR",
        clientVersion = "1.61.48",
        clientNameId = 28,
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.61.48 " +
            "(Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/132.0.6808.3)",
        osName = "Android",
        osVersion = "12",
        deviceMake = "Oculus",
        deviceModel = "Quest 3",
        androidSdkVersion = 32,
    )

    val vision = ClientProfile(
        key = "vision",
        clientName = "VISIONOS",
        clientVersion = "0.1",
        clientNameId = 101,
        userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/18.0 Safari/605.1.15",
        osName = "visionOS",
        osVersion = "1.3.21O771",
        deviceMake = "Apple",
        deviceModel = "RealityDevice14,1",
    )

    val phone = ClientProfile(
        key = "phone",
        clientName = "IOS",
        clientVersion = "21.03.1",
        clientNameId = 5,
        userAgent = "com.google.ios.youtube/21.03.1 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)",
        osName = "iPhone",
        osVersion = "18.2.22C152",
        deviceMake = "Apple",
        deviceModel = "iPhone16,2",
    )

    val tv = ClientProfile(
        key = "tv",
        clientName = "TVHTML5",
        clientVersion = "7.20260213.00.00",
        clientNameId = 7,
        userAgent = "Mozilla/5.0(SMART-TV; Linux; Tizen 4.0.0.2) AppleWebkit/605.1.15 " +
            "(KHTML, like Gecko) SamsungBrowser/9.2 TV Safari/605.1.15",
        needsPlayerScript = true,
    )

    val tvEmbedded = ClientProfile(
        key = "tv-embedded",
        clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
        clientVersion = "2.0",
        clientNameId = 85,
        userAgent = "Mozilla/5.0 (PlayStation; PlayStation 4/12.02) AppleWebKit/605.1.15 " +
            "(KHTML, like Gecko) Version/15.4 Safari/605.1.15",
        embedUrl = "https://www.youtube.com/",
        needsPlayerScript = true,
    )

    val web = ClientProfile(
        key = "web",
        clientName = "WEB",
        clientVersion = "2.20260213.00.00",
        clientNameId = 1,
        userAgent = WEB_AGENT,
        needsPlayerScript = true,
        needsPoToken = true,
    )

    val android = ClientProfile(
        key = "android",
        clientName = "ANDROID",
        clientVersion = "21.03.38",
        clientNameId = 3,
        userAgent = "com.google.android.youtube/21.03.38 (Linux; U; Android 14) gzip",
        osName = "Android",
        osVersion = "14",
        androidSdkVersion = 34,
        needsPoToken = true,
    )

    /** The order doors are tried in when nothing better is known. */
    val defaults = ClientProfileTable(
        version = 1,
        profiles = listOf(vr, vision, phone, tv, tvEmbedded, web, android),
    )

    /**
     * A table fetched from our own server, or null when it can't be trusted:
     * unreadable, empty, or with two doors under one key.
     */
    fun decode(text: String): ClientProfileTable? {
        val table = runCatching { EngineJson.decodeFromString<ClientProfileTable>(text) }.getOrNull()
            ?: return null
        val keys = table.profiles.map { it.key }
        return table.takeIf { keys.isNotEmpty() && keys.size == keys.toSet().size }
    }

    /** Whichever of [current] and [candidate] is newer, never an older table over a newer one. */
    fun newer(current: ClientProfileTable, candidate: ClientProfileTable?): ClientProfileTable =
        if (candidate != null && candidate.version > current.version) candidate else current
}
