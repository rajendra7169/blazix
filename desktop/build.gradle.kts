import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":ui"))
    implementation(compose.desktop.currentOs)
    implementation(libs.coroutines.core)
    // The main thread for coroutines on the desktop is Swing's.
    implementation(libs.coroutines.swing)
    // Videos play through VLC, installed on the computer, drawn into the app's own screens.
    implementation(libs.vlcj)
    // The video's own picture stands in for it until its first frame is drawn.
    implementation(libs.coil.compose)
    // The sign-in window's cookies, read from the browser's own store, or asked of the browser itself.
    implementation(libs.sqlite.jdbc)
    // The computer's media keys and the player in its top bar, through MPRIS on Linux.
    implementation(libs.dbus.core)
    implementation(libs.dbus.unixsocket)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.serialization.json)
}

val appVersion = "1.0.33"

compose.desktop {
    application {
        mainClass = "com.blazify.video.desktop.MainKt"
        // As little memory as runs it well: a small heap the collector hands back, as what takes room here is pictures
        // and video, held outside it, and a modest cache of pictures on the graphics chip.
        jvmArgs(
            "-Xmx512m",
            "-XX:+UseSerialGC",
            "-XX:MinHeapFreeRatio=15",
            "-XX:MaxHeapFreeRatio=35",
            "-XX:ReservedCodeCacheSize=64m",
            // Only the quick compiler: the thorough one spent most of a weak computer's processor on itself, so it took
            // nearly twice as long to open and scrolled at a fifth of the rate for its first half a minute.
            "-XX:TieredStopAtLevel=1",
            // Made as the package installs, below, or by the app as it first quits; without it the app simply opens more slowly.
            "-XX:SharedArchiveFile=\$APPDIR/startup-$appVersion.jsa",
            "-Dskiko.gpu.resourceCacheLimit=67108864",
        )
        nativeDistributions {
            // Built on the person's own machines (Linux here, Windows in a VM), never on GitHub.
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Blazix"
            packageVersion = appVersion
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            // The Java parts the app needs past the bare runtime. VLC hands each picture over through
            // jdk.unsupported, so without it only the sound plays; java.sql reads the sign-in's cookies; the relay
            // that serves VLC the video's list and fetches files at full speed is a jdk.httpserver.
            modules("java.instrument", "java.management", "java.prefs", "jdk.unsupported", "java.sql", "jdk.httpserver", "jdk.security.auth")
            description = "Videos with no ads, a popup player and offline watching"
            vendor = "Rajendra Pandey"
            linux {
                packageName = "blazix"
                menuGroup = "AudioVideo"
                // The icon in the launcher and the dock.
                iconFile.set(project.file("packaging/blazix.png"))
            }
            windows {
                // One file with every size Windows picks from: taskbar, title bar, installer, folders.
                iconFile.set(project.file("packaging/blazix.ico"))
                menuGroup = "Blazix"
                shortcut = true
                dirChooser = true
                // Into the person's own folders, so installing asks for no administrator; and the same for every
                // version, so a new one takes the old one's place rather than going in beside it.
                perUserInstall = true
                upgradeUuid = "86f9fd52-d664-4298-b071-0804b9937824"
            }
        }
    }
}

// A Windows computer has no VLC to lean on, so the installer carries VLC's engine: VideoLAN's own build, checked against
// the sum they publish and otherwise unchanged, less what this app never opens. Fetched once as Windows builds it, or
// anywhere with -PwindowsPlayer to look at what goes in. Never kept in git.
val windowsPlayer by tasks.registering {
    val version = "3.0.23"
    val published = "992d19dbd0b8a7cde9167d2f7780b1ef6f92acc8a71acfa736101a21f35181e1"
    val link = "https://download.videolan.org/pub/videolan/vlc/$version/win64/vlc-$version-win64.zip"
    val zip = layout.buildDirectory.file("vlc-$version-win64.zip").get().asFile
    val into = layout.projectDirectory.dir("resources/windows/vlc").asFile
    // What fetches, reads and decodes a video and its sound, and hands the pictures over.
    val groups = setOf(
        "access", "audio_filter", "audio_mixer", "audio_output", "codec", "demux", "keystore", "logger", "misc",
        "packetizer", "stream_filter", "video_chroma", "video_output",
    )
    // In those same folders: making videos rather than playing them, its own drawing of subtitles (the app draws
    // them), capture, discs and remote desktops, and hardware decoding, which the player turns off.
    val leftOut = listOf(
        "x264", "x265", "theora", "daala", "schroedinger", "libass", "subsdec", "subsusf", "svcdsub", "cvdsub", "dvbsub",
        "substx3g", "scte", "svg", "bpg", "sdl_image", "zvbi", "telx", "stl", "kate", "vnc", "rdp", "screen", "dshow",
        "decklink", "v4l", "dc1394", "dv1394", "srt", "rist", "satip", "shm", "vcd", "dvdnav", "dvdread", "bluray", "qsv",
        "d3d11va", "dxva2",
    )
    val wanted = System.getProperty("os.name").startsWith("Windows") || providers.gradleProperty("windowsPlayer").isPresent
    onlyIf { wanted }
    inputs.property("version", version)
    inputs.property("groups", groups.sorted())
    inputs.property("leftOut", leftOut)
    outputs.dir(into)
    doLast {
        fun sum(file: File) = MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        if (!zip.isFile || sum(zip) != published) {
            zip.parentFile.mkdirs()
            URI(link).toURL().openStream().use { from -> zip.outputStream().use { from.copyTo(it) } }
            check(sum(zip) == published) { "What came from $link is not the file VideoLAN published." }
        }
        into.deleteRecursively()
        ZipFile(zip).use { archive ->
            archive.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                val path = entry.name.substringAfter("vlc-$version/")
                val group = path.removePrefix("plugins/").substringBefore('/')
                val name = path.substringAfterLast('/')
                val keep = path in setOf("libvlc.dll", "libvlccore.dll", "COPYING.txt", "AUTHORS.txt", "THANKS.txt") ||
                    (path.startsWith("plugins/") && group in groups && leftOut.none { it in name } &&
                        (group != "video_output" || name == "libvmem_plugin.dll"))
                if (keep) {
                    val target = File(into, path).apply { parentFile.mkdirs() }
                    archive.getInputStream(entry).use { from -> target.outputStream().use { from.copyTo(it) } }
                }
            }
        }
        // What its licence asks for: whose it is, that it is unchanged, and where its source is.
        File(into, "ABOUT.txt").writeText(
            "These files are the engine of VLC media player $version, by VideoLAN and the VLC authors: part of their own\n" +
                "Windows build, unchanged. Its licences are in COPYING.txt. Its source is at\n" +
                "https://download.videolan.org/pub/videolan/vlc/$version/vlc-$version.tar.xz\n",
        )
    }
}

// Matched rather than named, as below; this is the task that copies the folder for the packager.
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(windowsPlayer) }

// The dock puts a launcher's icon on a running window by matching the window's class, which Java makes from the
// class that starts the app with dashes for dots. The launcher the packager writes doesn't name it, so Blazix ran
// in the dock without its icon, and a minimized window was hard to find. Written into the package once built.
val nameWindowClass by tasks.registering {
    val debs = layout.buildDirectory.dir("compose/binaries/main/deb")
    val unpacked = layout.buildDirectory.dir("deb-window-class")
    outputs.upToDateWhen { false }
    doLast {
        val deb = debs.get().asFile.listFiles()?.firstOrNull { it.extension == "deb" } ?: return@doLast
        val work = unpacked.get().asFile.apply { deleteRecursively(); mkdirs() }
        fun run(vararg command: String) {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val said = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { "${command.first()} failed: $said" }
        }
        run("dpkg-deb", "-R", deb.path, work.path)
        val windowClass = "com.blazify.video.desktop.MainKt".replace('.', '-')
        File(work, "opt/blazix/lib").listFiles().orEmpty().filter { it.extension == "desktop" }.forEach { entry ->
            // Started with the system's allocator keeping few pools of memory: it must know before the app runs, and with
            // this many threads its usual one to each held hundreds of megabytes doing nothing.
            val lines = entry.readLines().filterNot { it.startsWith("StartupWMClass=") }
                .map { if (it.startsWith("Exec=") && "MALLOC_ARENA_MAX" !in it) "Exec=env MALLOC_ARENA_MAX=2 " + it.removePrefix("Exec=") else it }
                .joinToString("\n").trimEnd()
            entry.writeText("$lines\nStartupWMClass=$windowClass\n")
        }
        // The classes the app opens with, worked out into a file the computer maps straight in, rather than read out of
        // the jars and checked at every start: on a weak computer it opens in 2 s rather than 3.5 s. Made as it installs,
        // as the file holds where the jars are and when they were made, and doesn't work anywhere else.
        File(work, "DEBIAN/postinst").let { script ->
            script.writeText(script.readText().replace("    configure)\n", "    configure)\nJAVA_TOOL_OPTIONS=\"-Xshare:dump -XX:SharedClassListFile=/opt/blazix/lib/app/resources/startup-classes.lst\" /opt/blazix/bin/Blazix >/dev/null 2>&1 || true\n"))
        }
        File(work, "DEBIAN/prerm").let { script ->
            script.writeText(script.readText().replace("    remove|upgrade|deconfigure)\n", "    remove|upgrade|deconfigure)\nrm -f /opt/blazix/lib/app/startup-*.jsa\n"))
        }
        // What plays the videos: VLC's engine, which apt brings with the app. The VLC program itself isn't needed.
        File(work, "DEBIAN/control").let { control ->
            control.writeText(control.readText().replace(Regex("(?m)^Depends: (.*)$")) { "Depends: ${it.groupValues[1]}, libvlc5, vlc-plugin-base" })
        }
        run("dpkg-deb", "--root-owner-group", "-b", work.path, deb.path)
        work.deleteRecursively()
    }
}

// Matched rather than named: the packaging tasks are added after this file is read.
tasks.matching { it.name == "packageDeb" }.configureEach { finalizedBy(nameWindowClass) }
