package com.blazify.video

import android.annotation.SuppressLint
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.blazify.video.core.cast.CastSocket
import com.blazify.video.core.cast.CastSocketListener
import com.blazify.video.core.cast.CastSockets
import com.blazify.video.core.cast.Casting
import com.blazify.video.core.cast.DialApps
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.security.cert.X509Certificate
import java.util.concurrent.Executors
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/**
 * Finds TVs and speakers on the Wi-Fi for [casting]: cast devices (Chromecasts, TVs with one built
 * in, Google Home and Nest speakers) as they announce themselves, and TVs with the YouTube app by
 * asking the network the DIAL way.
 */
class CastFinder(context: Context, private val casting: Casting) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private var listening: NsdManager.DiscoveryListener? = null

    // The system resolves one announcement at a time on older versions, so they wait their turn.
    private val resolving = Executors.newSingleThreadExecutor()

    /** Starts following cast devices as they come and go, while the app is in front. */
    fun start() {
        if (listening != null || nsd == null) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                listening = null
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                resolving.execute { resolve(service) }
            }
            override fun onServiceLost(service: NsdServiceInfo) {
                casting.lostCastDevice(service.serviceName)
            }
        }
        listening = listener
        runCatching { nsd.discoverServices(CAST_SERVICE, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { listening = null }
    }

    fun stop() {
        listening?.let { runCatching { nsd?.stopServiceDiscovery(it) } }
        listening = null
    }

    /** Asks the network for TVs with the YouTube app; the answers come over the next few seconds. */
    fun search() {
        start()
        thread(name = "dial-search", isDaemon = true) {
            casting.beginDialSearch()
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = 500
                    val ask = DialApps.SEARCH.toByteArray()
                    val group = InetAddress.getByName(DialApps.SEARCH_ADDRESS)
                    repeat(2) { socket.send(DatagramPacket(ask, ask.size, group, DialApps.SEARCH_PORT)) }
                    val until = System.currentTimeMillis() + SEARCH_MS
                    val buffer = ByteArray(2048)
                    while (System.currentTimeMillis() < until) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(packet)
                        } catch (e: SocketTimeoutException) {
                            continue
                        }
                        val answer = String(packet.data, 0, packet.length)
                        DialApps.locationIn(answer)?.let { casting.foundDialTv(it, packet.address.hostAddress.orEmpty()) }
                    }
                }
            } catch (e: Exception) {
                Log.w("Blazix", "cast: DIAL search failed", e)
            }
            Thread.sleep(SETTLE_MS)
            casting.endDialSearch()
        }
    }

    @Suppress("DEPRECATION")
    private fun resolve(service: NsdServiceInfo) {
        val done = java.util.concurrent.CountDownLatch(1)
        var found: NsdServiceInfo? = null
        runCatching {
            nsd?.resolveService(service, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = done.countDown()
                override fun onServiceResolved(info: NsdServiceInfo) {
                    found = info
                    done.countDown()
                }
            })
        }.onFailure { return }
        done.await(RESOLVE_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        val info = found ?: return
        val address = (if (Build.VERSION.SDK_INT >= 34) info.hostAddresses.firstOrNull { it is java.net.Inet4Address } ?: info.hostAddresses.firstOrNull() else info.host)
            ?.hostAddress ?: return
        fun text(key: String) = info.attributes[key]?.let { String(it) }?.takeIf { it.isNotBlank() }
        val capabilities = text("ca")?.toIntOrNull() ?: VIDEO_OUT
        val model = text("md")
        // Speakers and speaker groups have no screen.
        val speaker = capabilities and VIDEO_OUT == 0 || model == "Google Cast Group"
        casting.foundCastDevice(service.serviceName, text("fn") ?: service.serviceName, model, speaker, address, info.port)
    }

    companion object {
        private const val CAST_SERVICE = "_googlecast._tcp"
        private const val VIDEO_OUT = 1
        private const val SEARCH_MS = 3_000L
        private const val SETTLE_MS = 2_000L
        private const val RESOLVE_MS = 5_000L

        /** What a TV shows this phone as: the name the person gave the phone, or its model. */
        fun remoteName(context: Context): String =
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: Build.MODEL
    }
}

/**
 * Secure connections to cast devices. A cast device's certificate is its own, signed by no public
 * authority, so these connections, and only these, accept any certificate; nothing secret goes
 * over them, only what to play.
 */
object AndroidCastSockets : CastSockets {
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private val anyDevice = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private val factory by lazy { SSLContext.getInstance("TLS").apply { init(null, arrayOf(anyDevice), null) }.socketFactory }

    override fun open(address: String, port: Int, listener: CastSocketListener): CastSocket? {
        val socket = factory.createSocket() as SSLSocket
        return try {
            socket.connect(InetSocketAddress(address, port), CONNECT_MS)
            socket.startHandshake()
            val output = socket.outputStream
            thread(name = "cast-read", isDaemon = true) {
                val buffer = ByteArray(8192)
                try {
                    val input = socket.inputStream
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        listener.received(buffer.copyOf(count))
                    }
                } catch (e: Exception) {
                    // Closed by either side.
                }
                listener.closed()
            }
            object : CastSocket {
                override fun send(bytes: ByteArray) {
                    synchronized(output) {
                        output.write(bytes)
                        output.flush()
                    }
                }

                override fun close() {
                    runCatching { socket.close() }
                }
            }
        } catch (e: Exception) {
            runCatching { socket.close() }
            null
        }
    }

    private const val CONNECT_MS = 5_000
}
