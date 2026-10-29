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

compose.desktop {
    application {
        mainClass = "com.blazify.video.desktop.MainKt"
        nativeDistributions {
            // Built on the person's own machines (Linux here, Windows in a VM), never on GitHub.
            targetFormats(TargetFormat.Deb, TargetFormat.Rpm, TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Blazix"
            packageVersion = "1.0.15"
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
