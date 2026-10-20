import BlazixCore
import SwiftUI

/// Skips the parts viewers marked, such as sponsors, once each as they come up, as on Android. It lives with
/// the player rather than its screen, so it goes on with the screen off and in the background while the sound
/// plays: the player tells it where it is at every reading, and those go on with the sound. The player's
/// screen only reads it: the parts for the seek bar, and the kind just skipped for its note.
@MainActor
final class SponsorSkip: ObservableObject {
    static let shared = SponsorSkip()

    /// The marked parts of one video.
    struct Found {
        let id: String
        let segments: [Segment]
    }

    /// The marked parts of the video playing, once found.
    @Published private(set) var found: Found?
    /// The kind of part just skipped, such as "sponsor", for a moment after.
    @Published private(set) var skipped: String?

    /// What was last looked for: the video, and whether and which parts the settings skip.
    private var asked: String?
    private var finding: Task<Void, Never>?
    /// The parts of the video playing already skipped, by where they start, so each goes once.
    private var done: Set<Int64> = []
    private var clearing: Task<Void, Never>?

    /// The marked parts of `id` for the seek bar, or none while they belong to another video.
    func segments(of id: String) -> [Segment] {
        found.flatMap { $0.id == id ? $0.segments : nil } ?? []
    }

    /// The player read where it is: the parts are looked for when what plays or the settings changed, and a
    /// part the video has entered is skipped, once.
    func moved(id: String?, positionMs: Int64, preferences: Preferences?, seek: (Double) -> Void) {
        let on = preferences?.skipSponsors ?? false
        let categories = preferences?.sponsorCategories ?? []
        let key = "\(id ?? "")|\(on)|\(categories.joined(separator: ","))"
        if key != asked { look(key, id: id, on: on, categories: categories) }
        guard let id, let found, found.id == id else { return }
        guard let part = found.segments.first(where: { !done.contains($0.startMs) && positionMs >= $0.startMs && positionMs < $0.endMs - Self.roomMs }) else { return }
        done.insert(part.startMs)
        seek(Double(part.endMs) / 1000)
        Diagnostics.shared.info(area: "player", text: "\(id): skipped a \(part.category) part, \((part.endMs - part.startMs) / 1000) s")
        skipped = part.category
        clearing?.cancel()
        clearing = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(Self.noteMs))
            if !Task.isCancelled { self?.skipped = nil }
        }
    }

    /// Looks for the marked parts of `id`, unless the settings skip none or it is a short video, which rarely has them.
    private func look(_ key: String, id: String?, on: Bool, categories: [String]) {
        asked = key
        finding?.cancel()
        found = nil
        done = []
        guard let id, on, id != ShortsNow.id else { return }
        finding = Task { [weak self] in
            let parts = ((try? await Services.engine.community.segments(videoId: id, categories: categories)) ?? nil) ?? []
            guard !Task.isCancelled, let self, self.asked == key else { return }
            self.found = Found(id: id, segments: parts)
        }
    }

    /// A part this close to its end isn't worth the jump, and how long the note says what was skipped.
    private static let roomMs: Int64 = 500
    private static let noteMs = 2_500
}
