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
import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.net.str
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import com.blazify.video.core.settings.moveToSecret
import com.blazify.video.core.settings.secretSettings

/**
 * One of the person's own YouTube accounts, when they choose to sign in.
 * Signing in is optional: everything works without it. [cookies] are what the
 * service's own sign-in page set, so the person types their password into
 * Google's page and Blazix never sees it. [id] is this sign-in's own key on
 * the device, so several can be kept and one picked; [channelId] is the
 * account's own channel, once the service has said which it is.
 */
@Serializable
data class Account(
    val cookies: String,
    val name: String? = null,
    val handle: String? = null,
    val picture: String? = null,
    val id: String = "",
    val channelId: String? = null,
)

/**
 * Every account signed in on this device, in the order they were added, and
 * the one the app uses now: [active] is its id, or null while signed out.
 */
@Serializable
data class AccountList(val accounts: List<Account> = emptyList(), val active: String? = null) {
    /** The account the app uses now, or null while signed out. */
    val current: Account? get() = accounts.firstOrNull { it.id == active }
}

/**
 * Keeps the accounts on the device and tells everyone watching when they
 * change. The engine reads the one in use for every request, so signing in,
 * switching or signing out takes effect at once.
 */
class AccountStore(settings: Settings, private val newId: () -> String) {

    /** A store kept in [settings], giving each new sign-in a random id. */
    constructor(settings: Settings) : this(settings, ::freshAccountId)

    /**
     * A store in the platform's secret storage: the Keychain on the iPhone, sealed with a key the Android
     * Keystore holds on Android. A sign-in kept in the ordinary settings by an older version moves there.
     */
    constructor() : this(secretSettings().also { moveToSecret(appSettings(), it, ONE_KEY) })

    init {
        bringInTheOneAccount(settings)
    }

    private val kept = Kept(settings, KEY, AccountList.serializer()) { AccountList() }
    private val active = MutableStateFlow(kept.value.current)
    private val watchers = mutableListOf<(Account?) -> Unit>()

    /** The account in use as a flow, for platforms that collect flows. */
    val account: StateFlow<Account?> = active.asStateFlow()

    /** Every account on the device and which is in use, as a flow. */
    val accounts: StateFlow<AccountList> = kept.flow

    /** The account in use, or null while signed out. */
    val current: Account? get() = active.value

    /** Every account on the device and which is in use. */
    val all: AccountList get() = kept.value

    /**
     * Signs in with the cookies the service's sign-in page left, and uses that account from now on. A
     * sign-in the device already keeps is brought up to date rather than listed twice. False when the
     * cookies hold no sign-in.
     */
    fun signIn(cookies: String): Boolean {
        val key = sapisid(cookies) ?: return false
        val list = kept.value
        val same = list.accounts.firstOrNull { sapisid(it.cookies) == key }
        if (same != null) {
            save(list.copy(accounts = list.accounts.map { if (it.id == same.id) it.copy(cookies = cookies) else it }, active = same.id))
        } else {
            val id = newId()
            save(AccountList(list.accounts + Account(cookies, id = id), active = id))
        }
        return true
    }

    /** Fills in the name, handle and picture of the account in use once the service has said who it is. */
    fun describe(name: String?, handle: String?, picture: String?) {
        val id = kept.value.active ?: return
        describe(id, AccountInfo(name, handle, picture))
    }

    /**
     * Fills in who the account [id] is, as the service said. The same account signed in again, which
     * shows once its channel is known, keeps one place in the list: this newer sign-in, where the older
     * one stood.
     */
    fun describe(id: String, info: AccountInfo) {
        val list = kept.value
        val before = list.accounts.firstOrNull { it.id == id } ?: return
        val described = before.copy(name = info.name, handle = info.handle, picture = info.picture, channelId = info.channelId ?: before.channelId)
        val older = list.accounts.firstOrNull { it.id != id && sameAccount(it, described) }
        val accounts = if (older == null) {
            list.accounts.map { if (it.id == id) described else it }
        } else {
            list.accounts.filter { it.id != id }.map { if (it.id == older.id) described else it }
        }
        save(AccountList(accounts, active = if (list.active == older?.id) id else list.active))
    }

    /** Uses the account [id] from now on. False when the device doesn't keep it. */
    fun switchTo(id: String): Boolean {
        val list = kept.value
        if (list.accounts.none { it.id == id }) return false
        save(list.copy(active = id))
        return true
    }

    /** Forgets the account [id] on this device. When it was the one in use, the app is signed out. */
    fun remove(id: String) {
        val list = kept.value
        save(AccountList(list.accounts.filter { it.id != id }, active = list.active.takeIf { it != id }))
    }

    /** Signs the account in use out and forgets it here. Any other accounts stay, to switch to. */
    fun signOut() {
        kept.value.active?.let(::remove)
    }

    /** Calls [onChange] now and whenever the account in use changes, until the returned handle is closed. */
    fun watch(onChange: (Account?) -> Unit): AutoCloseable {
        watchers += onChange
        onChange(active.value)
        return AutoCloseable { watchers -= onChange }
    }

    /** Calls [onChange] now and after every change to the accounts, until the returned handle is closed. */
    fun watchAccounts(onChange: (AccountList) -> Unit): AutoCloseable = kept.watch(onChange)

    private fun save(next: AccountList) {
        kept.set(next)
        val now = next.current
        if (now != active.value) {
            active.value = now
            watchers.toList().forEach { it(now) }
        }
    }

    /**
     * An older version kept one account on its own. It becomes the first in the list and stays in use,
     * so nobody is signed out by the update. The old copy goes only once the list reads back.
     */
    private fun bringInTheOneAccount(settings: Settings) {
        val old = settings.getStringOrNull(ONE_KEY) ?: return
        if (!settings.hasKey(KEY)) {
            val one = runCatching { EngineJson.decodeFromString(Account.serializer(), old) }.getOrNull()?.takeIf { sapisid(it.cookies) != null }
            if (one == null) {
                settings.remove(ONE_KEY)
                return
            }
            val id = one.id.ifEmpty { newId() }
            settings.putString(KEY, EngineJson.encodeToString(AccountList.serializer(), AccountList(listOf(one.copy(id = id)), active = id)))
        }
        if (settings.getStringOrNull(KEY) != null) settings.remove(ONE_KEY)
    }

    private companion object {
        const val KEY = "accounts"
        const val ONE_KEY = "account"
    }
}

/** Whether [one] and [other] are the same account, by its channel, or its handle where a channel isn't known. */
internal fun sameAccount(one: Account, other: Account): Boolean = when {
    one.channelId != null && other.channelId != null -> one.channelId == other.channelId
    one.handle != null && other.handle != null -> one.handle == other.handle
    else -> false
}

/** A new account's key on this device: random, and nothing to do with who it is. */
internal fun freshAccountId(): String = buildString { repeat(16) { append("0123456789abcdef"[Random.nextInt(16)]) } }

/** Who is signed in, as the service's account menu says, with the account's own channel when it links to it. */
data class AccountInfo(val name: String?, val handle: String?, val picture: String?, val channelId: String? = null)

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
        channelId = ownChannel(answer),
    )
}

/** The channel the account menu's "Your channel" leads to: the first channel any of its entries opens. */
private fun ownChannel(node: JsonElement): String? = when (node) {
    is JsonObject -> node.obj("browseEndpoint")?.str("browseId")?.takeIf { it.startsWith("UC") }
        ?: node.values.firstNotNullOfOrNull(::ownChannel)
    is JsonArray -> node.firstNotNullOfOrNull(::ownChannel)
    else -> null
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
