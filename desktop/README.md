# Desktop

Blazix for Windows and Linux: one Kotlin + Compose Desktop app running the same
screens as the phones (`ui/`) on the same engine (`core/`).

    ./gradlew :desktop:run                    # run it here
    ./gradlew :desktop:packageDeb             # a .deb, built on Linux
    ./gradlew :desktop:packageRpm             # an .rpm, built on Linux
    ./gradlew :desktop:packageMsi             # an .msi, built on Windows
    ./gradlew :desktop:packageExe             # an .exe, built on Windows

Packages are built on our own machines (Linux here, Windows in a VM) and
offered from the website, never uploaded to GitHub.

Playing videos on the desktop comes in a later step.
