package com.blazify.video.core.account

import com.blazify.video.core.browse.readImages
import com.blazify.video.core.settings.appSettings
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import com.blazify.video.core.settings.Kept
import com.russhwolf.settings.Settings
import kotlinx.serialization.builtins.nullable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import com.blazify.video.core.settings.moveToSecret
import com.blazify.video.core.settings.secretSettings

/**
 * The person's own YouTube account, when they choose to sign in. Signing in is
 * optional: everything works without it. [cookies] are what the service's own
 * sign-in page set, so the person types their password into Google's page and
 * Blazix never sees it.
 */
@Serializable
data class Account(
    val cookies: String,
    val name: String? = null,
    val handle: String? = null,
    val picture: String? = null,
)

/**
 * Keeps the account on the device and tells everyone watching when it changes.
 * The engine reads it for every request, so signing in or out takes effect at
 * once.
 */
class AccountStore(settings: Settings) {

    /**
     * A store in the platform's secret storage: the Keychain on the iPhone, sealed with a key the Android
     * Keystore holds on Android. A sign-in kept in the ordinary settings by an older version moves there.
     */
    constructor() : this(secretSettings().also { moveToSecret(appSettings(), it, KEY) })

    private val kept = Kept<Account?>(settings, KEY, Account.serializer().nullable) { null }

    /** The account as a flow, for platforms that collect flows. */
    val account: StateFlow<Account?> = kept.flow

    val current: Account? get() = kept.value

    /** Signs in with the cookies the service's sign-in page left. False when they hold no sign-in. */
    fun signIn(cookies: String): Boolean {
        if (sapisid(cookies) == null) return false
        kept.set(Account(cookies))
        return true
    }

    /** Fills in the name, handle and picture once the service has said who it is. */
    fun describe(name: String?, handle: String?, picture: String?) {
        kept.value?.let { kept.set(it.copy(name = name, handle = handle, picture = picture)) }
    }

    fun signOut() = kept.set(null)

    /** Calls [onChange] now and after every change, until the returned handle is closed. */
    fun watch(onChange: (Account?) -> Unit): AutoCloseable = kept.watch(onChange)

    private companion object {
        const val KEY = "account"
    }
}

/** Who is signed in, as the service's account menu says. */
data class AccountInfo(val name: String?, val handle: String?, val picture: String?)

/** Asks the service who the signed-in person is. */
class Accounts internal constructor(private val api: WebApi) {
    suspend fun info(): AccountInfo? = api.call("account/account_menu") {}?.let(::readAccountInfo)
}

internal fun readAccountInfo(answer: JsonElement): AccountInfo? {
    val header = answer.find("activeAccountHeaderRenderer") ?: return null
    return AccountInfo(
        name = header.obj("accountName").text(),
        handle = header.obj("channelHandle").text(),
        picture = readImages(header.arr("accountPhoto", "thumbnails")).firstOrNull()?.url,
    )
}

/** One cookie's value from a `name=value; name=value` header. */
internal fun cookie(cookies: String, name: String): String? =
    cookies.split(';').map { it.trim() }.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.takeIf { it.isNotEmpty() }

/** The value the service signs account requests with. */
internal fun sapisid(cookies: String): String? = cookie(cookies, "SAPISID") ?: cookie(cookies, "__Secure-3PAPISID")

/**
 * The Authorization header the service's own page sends for a signed-in
 * person: a SHA-1 of the time, the sign-in value and the origin, once for each
 * of the sign-in values the cookies hold.
 */
internal fun authorization(cookies: String, origin: String, nowSeconds: Long): String? {
    fun hash(scheme: String, value: String?) =
        value?.let { "$scheme ${nowSeconds}_${sha1("$nowSeconds $it $origin".encodeToByteArray()).hex()}" }
    val parts = listOfNotNull(
        hash("SAPISIDHASH", sapisid(cookies)),
        hash("SAPISID1PHASH", cookie(cookies, "__Secure-1PAPISID")),
        hash("SAPISID3PHASH", cookie(cookies, "__Secure-3PAPISID")),
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")
}
