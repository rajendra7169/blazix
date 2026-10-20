import BlazixCore
import SwiftUI

/// Skips the parts viewers marked, such as sponsors, as on Android, each kind the person's way: skipped by
/// itself once as it comes up, with an Undo for a moment after; offered with a button to skip it for as long
/// as it plays; or left to play. The best part of the video, as viewers marked it, is kept too, never skipped,
/// for the player to offer a jump to. It lives with the player rather than its screen, so it goes on with the
/// screen off and in the background while the sound plays: the player tells it where it is at every reading.
/// The player's screen only reads it.
@MainActor
final class SponsorSkip: ObservableObject {
    static let shared = SponsorSkip()

    /// The marked parts of one video, and what viewers say the whole of it is.
    struct Found {
        let id: String
        let segments: [Segment]
        let whole: [WholeVideo]
    }

    /// The marked parts of the video playing, once found, its highlight among them.
    @Published private(set) var found: Found?
    /// The kind of part just skipped, such as "sponsor", for a moment after.
    @Published private(set) var skipped: String?
    /// A part of a kind that asks first, playing now: the player offers a button to skip it.
    @Published private(set) var offered: Segment?

    /// What was last looked for: the video, and whether and which parts the settings skip.
    private var asked: String?
    private var finding: Task<Void, Never>?
    /// The parts of the video playing already skipped, by where they start, so each goes once.
    private var done: Set<Int64> = []
    private var clearing: Task<Void, Never>?
    /// The part skipped last, which Undo plays after all.
    private var undoable: Segment?
    /// Moves the player, for a skip or an undo asked for on the screen.
    private var seeker: ((Double) -> Void)?

    /// The marked parts of `id` for the seek bar and the highlight, or none while they belong to another video.
    func segments(of id: String) -> [Segment] {
        found.flatMap { $0.id == id ? $0.segments : nil } ?? []
    }

    /// What viewers say the whole of `id` is, such as a sponsored video, or nothing while that isn't known.
    func labels(of id: String) -> [WholeVideo] {
        found.flatMap { $0.id == id ? $0.whole : nil } ?? []
    }

    /// Skips the part on offer.
    func skipOffered() {
        guard let part = offered else { return }
        offered = nil
        seeker?(Double(part.endMs) / 1000)
        Diagnostics.shared.info(area: "player", text: "skipped a \(part.category) part when asked")
    }

    /// Goes back to the start of the part just skipped, which then plays through.
    func undo() {
        guard let part = undoable else { return }
        undoable = nil
        clearing?.cancel()
        skipped = nil
        seeker?(Double(part.startMs) / 1000)
        Diagnostics.shared.info(area: "player", text: "a skipped \(part.category) part was played after all")
    }

    /// The player read where it is: the parts are looked for when what plays or the settings changed, a part
    /// the video has entered is skipped once, or offered while it plays when its kind asks first. `channel`
    /// is the open video's, whose marked parts may be left to play.
    func moved(id: String?, positionMs: Int64, preferences: Preferences?, channel: String?, seek: @escaping (Double) -> Void) {
        seeker = seek
        let offHere = channel.map { preferences?.sponsorOffChannels.contains($0) ?? false } ?? false
        let on = (preferences?.skipSponsors ?? false) && !offHere
        let categories = preferences?.sponsorCategories ?? []
        let key = "\(id ?? "")|\(on)|\(categories.joined(separator: ","))"
        if key != asked { look(key, id: id, on: on, categories: categories) }
        guard let id, let found, found.id == id else { return }
        // Parts shorter than the person wants skipped play through, with no button either.
        let skippable = CommunityKt.skippableParts(parts: found.segments, shortestSeconds: preferences?.sponsorMinSeconds ?? 0)
        let inside = skippable.first { part in
            positionMs >= part.startMs && positionMs < part.endMs - Self.roomMs
        }
        // Kinds that ask first are offered for as long as they play, and never skipped by themselves.
        let asks = inside.map { preferences?.sponsorAsk.contains($0.category) ?? false } ?? false
        let offer = asks ? inside : nil
        if offer?.startMs != offered?.startMs || (offer == nil) != (offered == nil) { offered = offer }
        guard let part = inside, !asks, !done.contains(part.startMs) else { return }
        done.insert(part.startMs)
        undoable = part
        seek(Double(part.endMs) / 1000)
        Diagnostics.shared.info(area: "player", text: "\(id): skipped a \(part.category) part, \((part.endMs - part.startMs) / 1000) s")
        skipped = part.category
        clearing?.cancel()
        clearing = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(Self.noteMs))
            if !Task.isCancelled { self?.skipped = nil }
        }
    }

    /// Looks for the marked parts of `id`, and its highlight, unless the settings skip none here or it is a
    /// short video, which rarely has them.
    private func look(_ key: String, id: String?, on: Bool, categories: [String]) {
        asked = key
        finding?.cancel()
        found = nil
        offered = nil
        undoable = nil
        done = []
        guard let id, on, id != ShortsNow.id else { return }
        finding = Task { [weak self] in
            // The best part too, a moment the player offers to jump to, and labels for the whole video.
            let marks = try? await Services.engine.community.marks(videoId: id, categories: categories + [CommunityKt.HIGHLIGHT])
            guard !Task.isCancelled, let self, self.asked == key else { return }
            self.found = Found(id: id, segments: marks?.parts ?? [], whole: marks?.whole ?? [])
        }
    }

    /// A part this close to its end isn't worth the jump, and how long the note says what was skipped,
    /// long enough to reach its Undo.
    private static let roomMs: Int64 = 500
    private static let noteMs = 4_000
}
