package com.blazify.video.desktop

import java.io.File

/**
 * Links from other apps. Browsers keep the service's own links to themselves, so a button kept in the browser's
 * bookmarks sends the video showing there, from the moment it was at, as a blazix:// link, which the desktop hands
 * to Blazix once it is registered for them: on Linux, an entry in the person's applications says so, on Windows a
 * key in their own part of the registry.
 */
internal object LinkHandler {

    /** Registers blazix:// links for this installed copy; done once, again only should the program move. */
    fun register() {
        val program = Computer.program ?: return
        if (Computer.windows) return registerOnWindows(program)
        if (!Computer.linux) return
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
            Computer.run("xdg-mime", "default", ENTRY, "x-scheme-handler/blazix")
            Computer.run("update-desktop-database", apps.path)
        }
    }

    private fun registerOnWindows(program: String) {
        val open = "\"$program\" \"%1\""
        if (Computer.registryRead("$KEY\\shell\\open\\command", null) == open) return
        Computer.setRegistry(KEY, null, "URL:Blazix link")
        Computer.setRegistry(KEY, "URL Protocol", "")
        Computer.setRegistry("$KEY\\DefaultIcon", null, "\"$program\",0")
        Computer.setRegistry("$KEY\\shell\\open\\command", null, open)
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
    private const val KEY = "Software\\Classes\\blazix"
}
