package com.blazify.video.core.update

/** The small decisions of updating, kept apart from the network and the system so they can be tested. */
object UpdateRules {

    /** How often, at most, the app looks by itself: once a day. */
    const val CHECK_EVERY_MS = 24L * 60 * 60 * 1000

    /**
     * -1, 0 or 1 as version [a] is older than, the same as or newer than [b], number by number, so 1.0.16 comes
     * after 1.0.9. A leading "v" is ignored. A test version, such as 1.1.0-beta.2, comes after 1.0.9 and before
     * 1.1.0 itself, and beta.2 after beta.1.
     */
    fun compare(a: String, b: String): Int {
        val (coreA, preA) = split(a)
        val (coreB, preB) = split(b)
        for (at in 0 until maxOf(coreA.size, coreB.size)) {
            val difference = coreA.getOrElse(at) { 0 }.compareTo(coreB.getOrElse(at) { 0 })
            if (difference != 0) return if (difference > 0) 1 else -1
        }
        return when {
            preA == null && preB == null -> 0
            preA == null -> 1
            preB == null -> -1
            else -> comparePre(preA, preB)
        }
    }

    /**
     * Whether [release] is newer than what is installed: by the numbers Android compares when both sides have
     * one, so the website's note decides exactly; by the version names otherwise, as from a GitHub release.
     */
    fun isNewer(release: AppRelease, installedName: String, installedCode: Int): Boolean =
        if (release.versionCode > 0 && installedCode > 0) release.versionCode > installedCode
        else compare(release.versionName, installedName) > 0

    /** Whether the app should look by itself now: never looked, a day gone since, or the clock set back. */
    fun due(lastCheckedMs: Long, nowMs: Long): Boolean =
        lastCheckedMs <= 0 || nowMs - lastCheckedMs >= CHECK_EVERY_MS || nowMs < lastCheckedMs

    /** Whether to offer [release] on its own, not asked: not when the person said Later to this very version. */
    fun offer(release: AppRelease, laterVersion: String?): Boolean = laterVersion == null || compare(release.versionName, laterVersion) != 0

    /**
     * The file to fetch for this device, out of a version's files: only names ending in [extension]; one named for
     * the first of [preferred] that any name holds, such as the phone's processor type, then one naming none of
     * [all], as a universal build, then the first.
     */
    fun pickFile(files: List<ReleaseFile>, extension: String, preferred: List<String> = emptyList(), all: List<String> = emptyList()): ReleaseFile? {
        val fitting = files.filter { it.name.endsWith(extension, ignoreCase = true) && it.urls.isNotEmpty() }
        if (fitting.isEmpty()) return null
        preferred.forEach { wanted -> fitting.firstOrNull { wanted.lowercase() in it.name.lowercase() }?.let { return it } }
        return fitting.firstOrNull { file -> all.none { it.lowercase() in file.name.lowercase() } } ?: fitting.first()
    }

    /**
     * Whether a downloaded file is the one the source described: always where it gave no checksum, otherwise only
     * when [actual] is the same hex, whatever its case and any "sha256:" in front.
     */
    fun checksumMatches(expected: String?, actual: String): Boolean {
        val wanted = expected?.trim()?.removePrefix("sha256:")?.lowercase()?.takeIf { it.isNotEmpty() } ?: return true
        return wanted == actual.trim().lowercase()
    }

    /**
     * Whether a downloaded app is signed by the same key as the one installed, each certificate given as its
     * SHA-256: every key signing the installed app must be among the new one's ([incoming], its signers now and,
     * after a key rotation, the keys it rotated from). Nothing known on either side is no.
     */
    fun sameSigner(installed: Set<String>, incoming: Set<String>): Boolean {
        val mine = installed.map { it.lowercase() }.toSet()
        val theirs = incoming.map { it.lowercase() }.toSet()
        return mine.isNotEmpty() && theirs.isNotEmpty() && theirs.containsAll(mine)
    }

    private fun split(version: String): Pair<List<Int>, String?> {
        val clean = version.trim().removePrefix("v").removePrefix("V")
        val dash = clean.indexOf('-')
        val core = if (dash >= 0) clean.substring(0, dash) else clean
        val pre = if (dash >= 0) clean.substring(dash + 1).ifBlank { null } else null
        return core.split('.').map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 } to pre
    }

    /** "beta.2" against "beta.10": numbers compare as numbers, words as words. */
    private fun comparePre(a: String, b: String): Int {
        val partsA = a.split('.')
        val partsB = b.split('.')
        for (at in 0 until maxOf(partsA.size, partsB.size)) {
            val x = partsA.getOrNull(at) ?: return -1
            val y = partsB.getOrNull(at) ?: return 1
            val xNumber = x.toIntOrNull()
            val yNumber = y.toIntOrNull()
            val difference = if (xNumber != null && yNumber != null) xNumber.compareTo(yNumber) else x.compareTo(y)
            if (difference != 0) return if (difference > 0) 1 else -1
        }
        return 0
    }
}
