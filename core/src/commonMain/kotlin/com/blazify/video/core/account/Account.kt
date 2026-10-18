package com.blazify.video.core.account

import com.blazify.video.core.browse.readImages
import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.net.arr
import com.blazify.video.core.net.find
import com.blazify.video.core.net.obj
import com.blazify.video.core.net.text
import com.blazify.video.core.service.WebApi
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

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
class AccountStore(private val settings: Settings) {

    /** A store in the platform's own settings storage. */
    constructor() : this(Settings())

    private val state = MutableStateFlow(load())
    private val watchers = mutableListOf<(Account?) -> Unit>()

    /** The account as a flow, for platforms that collect flows. */
    val account: StateFlow<Account?> = state.asStateFlow()

    val current: Account? get() = state.value

    /** Signs in with the cookies the service's sign-in page left. False when they hold no sign-in. */
    fun signIn(cookies: String): Boolean {
        if (sapisid(cookies) == null) return false
        set(Account(cookies))
        return true
    }

    /** Fills in the name, handle and picture once the service has said who it is. */
    fun describe(name: String?, handle: String?, picture: String?) {
        state.value?.let { set(it.copy(name = name, handle = handle, picture = picture)) }
    }

    fun signOut() = set(null)

    /** Calls [onChange] now and after every change, until the returned handle is closed. */
    fun watch(onChange: (Account?) -> Unit): AutoCloseable {
        watchers += onChange
        onChange(state.value)
        return AutoCloseable { watchers -= onChange }
    }

    private fun set(account: Account?) {
        if (account == state.value) return
        if (account == null) settings.remove(KEY) else settings.putString(KEY, EngineJson.encodeToString(Account.serializer(), account))
        state.value = account
        watchers.toList().forEach { it(account) }
    }

    private fun load(): Account? =
        settings.getStringOrNull(KEY)?.let { runCatching { EngineJson.decodeFromString(Account.serializer(), it) }.getOrNull() }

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
