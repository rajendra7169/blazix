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

Videos play through VLC, which needs to be on the computer (`sudo apt install vlc`
on Debian and Ubuntu); its pictures are drawn into the app's own screens, so the
controls, captions and gestures are the same as on the phones. In the player,
Space or K plays and pauses, the arrows jump five seconds, J and L ten, F goes
full screen, M mutes and Escape steps back.
