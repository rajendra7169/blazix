package com.blazify.video.desktop

import java.io.File

/**
 * Links from other apps. Browsers keep the service's own links to themselves, so a button kept in the browser's
 * bookmarks sends the video showing there, from the moment it was at, as a blazix:// link, which the desktop hands
 * to Blazix once it is registered for them; on Linux, an entry in the person's applications says so.
 */
internal object LinkHandler {

    /** Registers blazix:// links for this installed copy; done once, again only should the program move. */
    fun register() {
        if (!System.getProperty("os.name").orEmpty().startsWith("Linux")) return
        val program = StartWithComputer.program ?: return
        val data = System.getenv("XDG_DATA_HOME") ?: "${System.getProperty("user.home")}/.local/share"
        val apps = File(data, "applications")
        val entry = File(apps, ENTRY)
        val icon = File(File(program).parentFile.parentFile, "lib/Blazix.png").takeIf { it.exists() }?.path ?: "blazix-Blazix"
        val text = """
            [Desktop Entry]
            Type=Application
            Name=Blazix
            Comment=Opens blazix:// links in Blazix
            Exec="$program" %u
            Icon=$icon
            NoDisplay=true
            MimeType=x-scheme-handler/blazix;
        """.trimIndent() + "\n"
        if (entry.exists() && runCatching { entry.readText() }.getOrNull() == text) return
        runCatching {
            apps.mkdirs()
            entry.writeText(text)
            run("xdg-mime", "default", ENTRY, "x-scheme-handler/blazix")
            run("update-desktop-database", apps.path)
        }
    }

    private fun run(vararg command: String) {
        runCatching { ProcessBuilder(*command).redirectErrorStream(true).start().waitFor() }
    }

    /**
     * The browser button: on a video or short of the service's site, it pauses it there and opens it in Blazix
     * from the same moment.
     */
    const val BOOKMARK = "javascript:(()=>{const u=new URL(location.href);" +
        "const v=u.searchParams.get('v')||(u.pathname.match(/\\/(shorts|live)\\/([\\w-]{11})/)||[])[2];" +
        "if(!v){alert('Open a video first, then click Open in Blazix.');return;}" +
        "const p=document.querySelector('video');if(p)p.pause();" +
        "location.href='blazix://watch?v='+v+'&t='+Math.floor(p?p.currentTime:0);})()"

    private const val ENTRY = "blazix-links.desktop"
}
