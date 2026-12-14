package com.blazify.video.desktop.signin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.sql.DriverManager

/**
 * What the sign-in window's own profile holds, read from its files.
 *
 * Only the profile this app makes for its sign-in window ([SignInWindow.profile]) is ever read here,
 * never a browser profile somebody uses day to day, and nothing in it is unlocked or decrypted:
 * - Firefox and the browsers built on it keep cookies as plain text in cookies.sqlite, so the session
 *   is read from that file as it is ([firefoxSession]).
 * - A Chromium browser locks its cookie values, so for those only the cookie names are looked at, to
 *   tell when the sign-in has landed ([hasCookie]); the session itself is asked of the browser through
 *   its own developer tools, in [BrowserTalk].
 */
object BrowserSession {

    /** How a browser stores what it knows. */
    enum class Kind { Chromium, Firefox }

    /**
     * The cookies that make up a signed-in session.
     *
     * Every one of them, not a chosen few: the timestamped pair at the end is
     * required by anything recent and leaving it out gets the whole session
     * treated as anonymous — which looks exactly like a wrong password and
     * isn't. Nothing outside this list is read.
     */
    private val WANTED = setOf(
        "SAPISID", "APISID", "HSID", "SSID", "SID",
        "__Secure-1PAPISID", "__Secure-3PAPISID",
        "__Secure-1PSID", "__Secure-3PSID",
        "__Secure-1PSIDCC", "__Secure-3PSIDCC", "SIDCC",
        // Timestamps that recent sign-ins carry, and refuse to work without.
        "__Secure-1PSIDTS", "__Secure-3PSIDTS",
        "LOGIN_INFO", "VISITOR_INFO1_LIVE", "PREF", "YSC", "SOCS", "__Secure-YEC",
    )

    /**
     * Whether the sign-in window's Chromium cookie store holds a cookie called [name] for a site ending in
     * [site], read from a copy so the running browser's lock on its own file doesn't get in the way. Only the
     * names are looked at, which are kept as plain text; no value is read.
     */
    fun hasCookie(store: File, name: String, site: String): Boolean = runCatching {
        val copy = File.createTempFile("blazix-cookies", ".db")
        try {
            store.copyTo(copy, overwrite = true)
            DriverManager.getConnection("jdbc:sqlite:${copy.absolutePath}").use { db ->
                db.prepareStatement("SELECT 1 FROM cookies WHERE name = ? AND host_key LIKE ? LIMIT 1").use { ask ->
                    ask.setString(1, name)
                    ask.setString(2, "%$site")
                    ask.executeQuery().use { it.next() }
                }
            }
        } finally {
            copy.delete()
        }
    }.getOrDefault(false)

    /**
     * The session in the sign-in window's Firefox cookie store ([store], its cookies.sqlite), as the header the
     * catalogue expects; a failure says why there is none yet, with the browser called [label].
     */
    suspend fun firefoxSession(store: File, label: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            // Copied first: a running browser holds a lock on its own store.
            val copy = File.createTempFile("blazix-cookies", ".db").apply { deleteOnExit() }
            store.copyTo(copy, overwrite = true)

            // Anything written recently is still in the log beside the store
            // rather than in the store itself — including, for a window that
            // is open right now, the sign-in someone just did. Copying the
            // store alone reads the world as it was some time ago.
            listOf("-wal", "-shm").forEach { suffix ->
                val extra = File(store.parentFile, store.name + suffix)
                if (extra.isFile) {
                    extra.copyTo(File(copy.parentFile, copy.name + suffix), overwrite = true)
                        .deleteOnExit()
                }
            }

            val cookies = try {
                readFirefox(copy)
            } finally {
                copy.delete()
                listOf("-wal", "-shm").forEach { File(copy.parentFile, copy.name + it).delete() }
            }

            when {
                "SAPISID" in cookies -> cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                cookies.isEmpty() -> error("$label has no YouTube cookies yet")
                else -> error("$label is signed out: it has cookies but no SAPISID")
            }
        }
    }

    /** The wanted cookies in a Firefox cookie store, by name; Firefox keeps their values as plain text. */
    private fun readFirefox(file: File): Map<String, String> {
        val out = linkedMapOf<String, String>()
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").use { db ->
            db.createStatement().executeQuery(
                // Google's own domain too: the sign-in itself lives there, and
                // a session made of only the video site's half of it is no
                // session at all.
                "SELECT name, value FROM moz_cookies " +
                    "WHERE host LIKE '%youtube.com' OR host LIKE '%google.com'",
            ).use { rows ->
                while (rows.next()) {
                    val name = rows.getString(1)
                    if (name in WANTED) out[name] = rows.getString(2)
                }
            }
        }
        return out
    }
}
