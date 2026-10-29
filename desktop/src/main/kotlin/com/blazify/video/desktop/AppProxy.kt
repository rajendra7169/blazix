package com.blazify.video.desktop

import com.blazify.video.desktop.signin.AppFolder
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The proxy every request goes through: one the person names in Settings, such as Tor's at
 * socks5://127.0.0.1:9050, or else the computer's own settings, as a browser follows them. VLC goes around any
 * proxy, so while one is in use the video's pieces come through the relay on this computer, which follows it.
 */
internal object AppProxy {

    private val memory = WindowMemory(File(AppFolder.dir, "proxy.properties"))
    private val kept = MutableStateFlow(memory.text(ADDRESS))
    private var system: ProxySelector? = null

    /** The address named in Settings, empty for the computer's own settings. */
    val address: StateFlow<String> = kept

    /** Puts this in charge of every connection the app makes, before the first is made. */
    fun install() {
        System.setProperty("java.net.useSystemProxies", "true")
        system = ProxySelector.getDefault()
        ProxySelector.setDefault(Chooser)
    }

    /** Names the proxy, or clears it with an empty [text]; says what's wrong when it isn't an address, else null. */
    fun set(text: String): String? {
        val clean = text.trim()
        if (clean.isNotEmpty() && parse(clean) == null) return "Give the proxy as socks5://host:port or http://host:port"
        memory.keep(mapOf(ADDRESS to clean))
        kept.value = clean
        return null
    }

    /** Whether the service is reached through a proxy now, named here or the computer's own. */
    val inUse: Boolean
        get() = runCatching { Chooser.select(URI("https://www.youtube.com/")).any { it.type() != Proxy.Type.DIRECT } }.getOrDefault(false)

    /** A proxy from an address such as socks5://127.0.0.1:9050, http://host:8080 or host:8080; null when it isn't one. */
    internal fun parse(text: String): Proxy? {
        val scheme = text.substringBefore("://", "http").lowercase()
        val type = when (scheme) {
            "socks", "socks5", "socks5h" -> Proxy.Type.SOCKS
            "http", "https" -> Proxy.Type.HTTP
            else -> return null
        }
        val rest = text.substringAfter("://").trimEnd('/')
        val host = rest.substringBeforeLast(':').removePrefix("[").removeSuffix("]")
        val port = rest.substringAfterLast(':', "").toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535 || host.any { it.isWhitespace() || it == '/' || it == '@' }) return null
        return Proxy(type, InetSocketAddress.createUnresolved(host, port))
    }

    private object Chooser : ProxySelector() {
        override fun select(uri: URI): List<Proxy> {
            // The relay and the sign-in browser are on this computer, never behind a proxy.
            val host = uri.host.orEmpty()
            if (host == "localhost" || host == "::1" || host.startsWith("127.") || host == "[::1]") return listOf(Proxy.NO_PROXY)
            parse(kept.value)?.let { return listOf(it.resolved()) }
            return system?.select(uri) ?: listOf(Proxy.NO_PROXY)
        }

        override fun connectFailed(uri: URI, address: SocketAddress, error: IOException) {
            system?.connectFailed(uri, address, error)
        }
    }

    /** The proxy with its own address looked up, as connections through it need. */
    private fun Proxy.resolved(): Proxy {
        val at = address() as InetSocketAddress
        return Proxy(type(), InetSocketAddress(at.hostString, at.port))
    }

    private const val ADDRESS = "address"
}
