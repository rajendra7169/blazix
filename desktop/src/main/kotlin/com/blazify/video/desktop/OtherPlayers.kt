package com.blazify.video.desktop

import java.io.File

/**
 * Media players on the computer a video can be handed to, as the phones hand one to another app: the first of the
 * usual ones found, given the address with the picture and sound together, and the title to show.
 */
internal object OtherPlayers {

    /** A player, by its program's name, where Windows usually installs it, and how it is given a title. */
    private class Player(val program: String, val onWindows: List<String> = emptyList(), val withTitle: (String) -> List<String> = { emptyList() })

    private val known = listOf(
        Player("mpv") { title -> listOf("--force-media-title=$title") },
        Player("vlc", listOf("VideoLAN\\VLC\\vlc.exe")) { title -> listOf("--meta-title=$title") },
        Player("mpc-hc64", listOf("MPC-HC\\mpc-hc64.exe")),
        Player("PotPlayerMini64", listOf("DAUM\\PotPlayer\\PotPlayerMini64.exe")),
        Player("celluloid"),
        Player("haruna"),
        Player("smplayer", listOf("SMPlayer\\smplayer.exe")),
        Player("totem"),
    )

    private fun find(player: Player): String? {
        val name = if (Computer.windows) player.program + ".exe" else player.program
        val onPath = System.getenv("PATH").orEmpty().split(File.pathSeparator).map { File(it, name) }
        val installed = if (Computer.windows) {
            listOfNotNull(System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"), System.getenv("LOCALAPPDATA")?.let { "$it\\Programs" })
                .flatMap { root -> player.onWindows.map { File(root, it) } }
        } else {
            emptyList()
        }
        return (onPath + installed).firstOrNull { it.isFile && it.canExecute() }?.path
    }

    /** Opens [url] in the first player found; false when there is none. */
    fun open(url: String, title: String?): Boolean {
        val (player, path) = known.firstNotNullOfOrNull { player -> find(player)?.let { player to it } } ?: return false
        return runCatching {
            ProcessBuilder(listOf(path) + player.withTitle(title.orEmpty().ifBlank { "Blazix" }) + url).inheritIO().start()
        }.isSuccess
    }
}
