import Foundation

// Shared by the app and its home screen widgets, which are built into both: what the widgets show, and
// where the app leaves it for them. Only Foundation here, as the widgets carry no engine.

/// What the home screen widgets show, left by the app each time it goes to the background or a video
/// closes: the video last left part way through, if any, and the app's own colours, so the widgets
/// look like the app with its accent.
struct WidgetNote: Codable, Equatable {
    /// The video to continue, or nil when nothing is left unfinished.
    var video: Video?
    /// The app's colours on its dark ground, as 0xRRGGBB.
    var ground: UInt32
    var raised: UInt32
    var text: UInt32
    var muted: UInt32
    var accent: UInt32

    struct Video: Codable, Equatable {
        var id: String
        var title: String
        var channel: String?
        /// Where it was left, in seconds.
        var position: Int64
        /// How far it got, from 0 to 1, when its length is known.
        var progress: Double?
        /// How long is left, in seconds, when its length is known.
        var secondsLeft: Int64?
        /// Its picture's address.
        var picture: String?

        /// Opens it in the app, where it was left.
        var link: URL? { URL(string: "blazix://watch?v=\(id)&t=\(position)") }
    }

    /// The app's own colours as they are with the accent it starts with, for widgets the app hasn't
    /// written to yet, or can't.
    static let standard = WidgetNote(video: nil, ground: 0x141210, raised: 0x2A2622, text: 0xF3EFE8, muted: 0xA9A29A, accent: 0xFF8A4C)
}

/// Where the app leaves the widgets' note: a small file in the App Group the app and its widgets share.
/// Installed by a tool that can't make the group, there is nowhere to leave it, and the widgets show the
/// quick actions instead.
enum WidgetShelf {
    /// The group's name as the app is built with it.
    static let group = "group.com.blazify.video"
    /// The widgets' kinds, which the app asks the system to draw again.
    static let continueKind = "ContinueWatching"
    static let quickKind = "QuickActions"

    /// The shared folder, or nil when there is none. A sideloading tool may register the group under a
    /// name of its own, which it lists in the app's Info.plist as ALTAppGroups: those are tried first,
    /// from the widget's own Info.plist and from the app's around it.
    static var container: URL? {
        let app = Bundle(url: Bundle.main.bundleURL.deletingLastPathComponent().deletingLastPathComponent())
        let listed = [Bundle.main, app].compactMap { $0?.object(forInfoDictionaryKey: "ALTAppGroups") as? [String] }.flatMap { $0 }
        for name in listed + [group] {
            if let folder = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: name) { return folder }
        }
        return nil
    }

    private static var file: URL? { container?.appendingPathComponent("widget-note.json") }

    /// The note the app left, or nil when there is none or nowhere to keep one.
    static func read() -> WidgetNote? {
        guard let file, let data = try? Data(contentsOf: file) else { return nil }
        return try? JSONDecoder().decode(WidgetNote.self, from: data)
    }

    /// Leaves `note` for the widgets. True when it was new and kept, so they need drawing again; false
    /// when it is the same as before, or there is nowhere to keep it.
    static func write(_ note: WidgetNote) -> Bool {
        guard let file, read() != note, let data = try? JSONEncoder().encode(note) else { return false }
        return (try? data.write(to: file, options: .atomic)) != nil
    }
}
