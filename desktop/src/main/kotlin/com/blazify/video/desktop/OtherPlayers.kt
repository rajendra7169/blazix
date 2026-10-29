package com.blazify.video.desktop

import java.io.File

/**
 * Media players on the computer a video can be handed to, as the phones hand one to another app: the first of the
 * usual ones found, given the address with the picture and sound together, and the title to show.
 */
internal object OtherPlayers {

    private class Player(val program: String, val withTitle: (String) -> List<String>)

    private val known = listOf(
        Player("mpv") { title -> listOf("--force-media-title=$title") },
        Player("vlc") { title -> listOf("--meta-title=$title") },
        Player("celluloid") { emptyList() },
        Player("haruna") { emptyList() },
        Player("smplayer") { emptyList() },
        Player("totem") { emptyList() },
    )

    private fun find(program: String): String? =
        System.getenv("PATH").orEmpty().split(File.pathSeparator).map { File(it, program) }.firstOrNull { it.canExecute() }?.path

    /** Opens [url] in the first player found; false when there is none. */
    fun open(url: String, title: String?): Boolean {
        val (player, path) = known.firstNotNullOfOrNull { player -> find(player.program)?.let { player to it } } ?: return false
        return runCatching {
            ProcessBuilder(listOf(path) + player.withTitle(title.orEmpty().ifBlank { "Blazix" }) + url).inheritIO().start()
        }.isSuccess
    }
}
