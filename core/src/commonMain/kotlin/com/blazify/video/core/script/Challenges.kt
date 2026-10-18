package com.blazify.video.core.script

import com.blazify.video.core.net.EngineJson
import com.blazify.video.core.service.PlayerScript
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * Solves the two challenges stream links can carry, by running the service's
 * own player script rather than imitating it:
 *
 * - the throttling challenge: the `n` value in a link has to be transformed,
 *   or the media server refuses the link or slows it to a crawl;
 * - the signature: some doors scramble each link's signature, which has to be
 *   unscrambled and added as its own parameter.
 *
 * The player has one routine that rewrites a stream link before requesting it
 * and does both. It is found by its shape, not its name, since the name changes
 * with every player version. One player script is kept loaded at a time.
 */
class Challenges(private val runner: ScriptRunner) {

    private val lock = Mutex()
    private var loaded: String? = null
    private val solved = mutableMapOf<String, String>()

    /** Whether [script] has the routine, so its challenges can be solved at all. */
    fun canSolve(script: PlayerScript) = findUrlRoutine(script.source) != null

    /**
     * [url] with its challenges solved: `n` transformed when present, and the
     * scrambled [signature] unscrambled and added as [parameter] when given.
     * Null when the script can't solve them.
     */
    suspend fun solve(script: PlayerScript, url: String, parameter: String? = null, signature: String? = null): Solved? =
        lock.withLock {
            if (!load(script)) return@withLock null
            val key = "${script.id}|${queryValue(url, "n")}|$signature"
            solved[key]?.let { return@withLock EngineJson.decodeFromString<Solved>(it) }

            val call = buildString {
                append("(function(){var u=_yt_player.$EXPORT(")
                append(JsonPrimitive(url)).append(',')
                append(JsonPrimitive(parameter.orEmpty())).append(',')
                append(JsonPrimitive(signature.orEmpty())).append(");")
                append("return JSON.stringify({n:u.get('n')||null,signature:")
                append(if (parameter != null && signature != null) "u.get(${JsonPrimitive(parameter)})||null" else "null")
                append("});})()")
            }
            val answer = runCatching { runner.text(call) }.getOrNull() ?: return@withLock null
            solved[key] = answer
            EngineJson.decodeFromString<Solved>(answer)
        }

    private suspend fun load(script: PlayerScript): Boolean {
        if (loaded == script.id) return true
        val prepared = prepare(script.source) ?: return false
        runCatching { runner.load(prepared) }.getOrElse { return false }
        loaded = script.id
        solved.clear()
        return true
    }

    @Serializable
    data class Solved(val n: String? = null, val signature: String? = null) {

        /**
         * [url] with the solved values in place. Only `n` and the signature
         * change; every other parameter is left exactly as the service wrote it,
         * since the media server checks them against the link's own signature.
         */
        fun applyTo(url: String, parameter: String? = null): String {
            var result = url
            if (n != null) {
                result = result.replace(Regex("([?&])n=[^&]*"), "$1n=${encode(n)}")
            }
            if (parameter != null && signature != null) {
                result += (if ('?' in result) "&" else "?") + "$parameter=${encode(signature)}"
            }
            return result
        }
    }

    internal companion object {
        /** The name the routine is exposed under, on the script's own export object. */
        const val EXPORT = "blazixRewriteUrl"
        private const val END = "})(_yt_player);"

        /**
         * Just enough of a browser for the player script to load: it reads these
         * while setting itself up, and the routine needs none of them.
         */
        val BROWSER_STAND_INS = """
            var window=this,self=this;
            var document={createElement:function(){return{style:{},setAttribute:function(){},appendChild:function(){},getElementsByTagName:function(){return[]}}},
              getElementsByTagName:function(){return[]},addEventListener:function(){},documentElement:{style:{}},
              location:{href:"https://www.youtube.com/",hostname:"www.youtube.com",protocol:"https:"},cookie:""};
            var location=document.location;
            var navigator={userAgent:"Mozilla/5.0",platform:"Linux",language:"en"};
            var XMLHttpRequest=function(){};
            var setTimeout=function(){return 0},clearTimeout=function(){},setInterval=function(){return 0},clearInterval=function(){};
        """.trimIndent()

        /**
         * The routine's shape: three parameters, the last two defaulting to an
         * empty string, and a new link object marked `alr=yes`.
         */
        private val ROUTINE = Regex(
            """[;,\n]([A-Za-z0-9_$]{1,8})=function\(([A-Za-z0-9_$]+),([A-Za-z0-9_$]+),([A-Za-z0-9_$]+)\)""" +
                """\{\3=\3===void 0\?"":\3;\4=\4===void 0\?"":\4;[^}]{0,120}\.set\("alr","yes"\)""",
        )

        fun findUrlRoutine(source: String): String? = ROUTINE.find(source)?.groupValues?.get(1)

        /** The script, ready to load: stand-ins first, and the routine exposed before the script closes. */
        fun prepare(source: String): String? {
            val routine = findUrlRoutine(source) ?: return null
            val end = source.lastIndexOf(END).takeIf { it >= 0 } ?: return null
            return BROWSER_STAND_INS + "\n" + source.substring(0, end) +
                ";_yt_player.$EXPORT=$routine;" + source.substring(end)
        }

        /** Percent-encodes everything outside the characters a query value may carry as they are. */
        fun encode(value: String): String = buildString {
            for (byte in value.encodeToByteArray()) {
                val c = byte.toInt().toChar()
                if (c.isLetterOrDigit() && c.code < 128 || c in "-_.~") append(c)
                else append('%').append(HEX[(byte.toInt() shr 4) and 15]).append(HEX[byte.toInt() and 15])
            }
        }

        private const val HEX = "0123456789ABCDEF"

        fun queryValue(url: String, key: String): String? =
            url.substringAfter('?', "").split('&').firstNotNullOfOrNull { pair ->
                pair.split('=', limit = 2).takeIf { it.size == 2 && it[0] == key }?.get(1)
            }
    }
}
