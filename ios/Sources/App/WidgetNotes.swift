import BlazixCore
import WidgetKit

/// Keeps the home screen widgets up to date: the video last left part way through, as Continue on the
/// app's icon has it, and the app's colours, left for them as the app goes to the background and as a
/// video closes, the widgets then told to draw again. Nothing changed, nothing is drawn again.
enum WidgetNotes {
    @MainActor static func leave(_ state: LibraryState, appearance: Appearance) {
        let palette = appearance.palette(systemIsDark: true, artworkSeed: nil, wallpaperSeed: nil)
        let video = state.unfinished.first { !$0.title.isEmpty }.map { saved in
            WidgetNote.Video(
                id: saved.id,
                title: saved.title,
                channel: saved.channelName,
                position: saved.positionSeconds,
                progress: saved.progress?.doubleValue,
                secondsLeft: saved.lengthSeconds.map { max($0.int64Value - saved.positionSeconds, 0) },
                picture: "https://i.ytimg.com/vi/\(saved.id)/mqdefault.jpg"
            )
        }
        let note = WidgetNote(
            video: video,
            ground: rgb(palette.ground),
            raised: rgb(palette.raised),
            text: rgb(palette.text),
            muted: rgb(palette.muted),
            accent: rgb(palette.accent)
        )
        if WidgetShelf.write(note) { WidgetCenter.shared.reloadAllTimelines() }
    }

    /// An engine colour, 0xAARRGGBB, as 0xRRGGBB.
    private static func rgb(_ argb: Int32) -> UInt32 { UInt32(bitPattern: argb) & 0xFF_FFFF }
}
