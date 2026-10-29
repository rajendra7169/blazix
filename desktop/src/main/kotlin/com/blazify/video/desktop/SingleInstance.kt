package com.blazify.video.desktop

import com.blazify.video.desktop.signin.AppFolder
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.channels.Channel

/**
 * One Blazix at a time. A second one started, as by a link opened from another app, hands what it was given to
 * the one already running, which comes to the front with it, and goes; only the first one plays. They find each
 * other through a port on this computer alone, written in the app's folder.
 */
internal object SingleInstance {

    private val portFile: File get() = File(AppFolder.dir, "instance.port")

    /** What later starts handed over: their arguments, an empty list for only coming to the front. */
    val handed = Channel<List<String>>(Channel.UNLIMITED)

    /** Hands [args] to a Blazix already running; true when one took them, and this one should go. */
    fun handOver(args: Array<String>): Boolean {
        val port = runCatching { portFile.readText().trim().toInt() }.getOrNull() ?: return false
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_MS)
                socket.soTimeout = CONNECT_MS
                socket.getOutputStream().write((MAGIC + "\n" + args.joinToString("\n") + "\n").toByteArray())
                socket.shutdownOutput()
                socket.getInputStream().bufferedReader().readLine() == MAGIC
            }
        }.getOrDefault(false)
    }

    /** Listens for later starts, as the first one. */
    fun listen() {
        val server = runCatching { ServerSocket(0, BACKLOG, InetAddress.getLoopbackAddress()) }.getOrNull() ?: return
        runCatching { portFile.writeText(server.localPort.toString()) }
        Thread({
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    socket.use {
                        // Read a line at a time: readLines would close the connection before the answer goes back.
                        val reader = it.getInputStream().bufferedReader()
                        val lines = generateSequence { reader.readLine() }.toList()
                        if (lines.firstOrNull() != MAGIC) return@use
                        it.getOutputStream().write("$MAGIC\n".toByteArray())
                        handed.trySend(lines.drop(1).filter { line -> line.isNotBlank() })
                    }
                }
            }
        }, "single-instance").apply { isDaemon = true }.start()
    }

    private const val MAGIC = "blazix-hand-over-1"
    private const val CONNECT_MS = 1500
    private const val BACKLOG = 4
}
