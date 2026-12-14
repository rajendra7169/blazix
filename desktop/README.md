# Desktop

Blazix for Windows and Linux: one Kotlin + Compose Desktop app running the same
screens as the phones (`ui/`) on the same engine (`core/`).

    ./gradlew :desktop:run                    # run it here
    ./gradlew :desktop:packageDeb             # a .deb, built on Linux
    ./gradlew :desktop:packageRpm             # an .rpm, built on Linux

Packages are built on our own machines and offered from the website.

Videos play through VLC's engine (on Debian and Ubuntu the package brings it in);
its pictures are drawn into the app's own screens, so the
controls, captions and gestures are the same as on the phones. In the player,
Space or K plays and pauses, the arrows jump five seconds, J and L ten, F goes
full screen, M mutes and Escape steps back.
