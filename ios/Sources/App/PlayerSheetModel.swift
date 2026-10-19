import BlazixCore
import SwiftUI

/// When the sleep timer stops playing: after some minutes, or when this video ends.
struct SleepTimer: Equatable {
    var minutes: Int?
    var atEnd = false

    static let off = SleepTimer(minutes: nil)

    var label: String {
        if atEnd { return "End of video" }
        if let minutes { return "\(minutes) min" }
        return "Off"
    }
}

/// The player that sits over the whole app: open, it fills the screen with the
/// video and its page; pulled down, it shrinks into the mini player over the
/// tabs; swiped up, it goes full screen. One video at a time.
@MainActor
final class PlayerSheetModel: ObservableObject {
    @Published private(set) var video: VideoData?
    @Published private(set) var expanded = false {
        // Every ask counts, even for the form it is already in: a video opened while the player was
        // away, or the small player tapped, must still settle into the full page.
        didSet { settles &+= 1 }
    }

    /// Goes up each time the player is asked to open or shrink, for the page to settle into that form.
    @Published private(set) var settles = 0
    @Published var fullscreen = false
    /// How far it is pulled down: 0 is the full page, 1 is the mini player.
    @Published var collapse: CGFloat = 1
    @Published var upNext: [VideoData] = []
    /// The open video's chapters, filled in by its page.
    @Published var chapters: [Chapter] = []
    /// How much each stretch of the open video is replayed, from 0 to 1, and its most replayed moments in seconds.
    @Published var replays: [Float] = []
    @Published var mostReplayed: [Double] = []
    @Published var captions = false
    /// Whether the comments fill the page under the video.
    @Published var commentsOpen = false
    /// Whether the person disliked the video playing, shared by its page and the full-screen buttons.
    @Published var disliked = false
    /// Whether the queue shows every video on the video's page, or folds away to what plays next.
    @Published var queueOpen = false
    /// The language captions are shown in, chosen in the player; nil takes the setting, else the phone's own.
    @Published var captionLanguage: String?
    @Published var looping = false
    /// A part of the open video played over and over, for practising, from `loopFromMs` to `loopToMs`; both nil when off.
    @Published var loopFromMs: Int64?
    @Published var loopToMs: Int64?
    /// Each time round, the looped part plays a little faster, up to normal speed.
    @Published var loopSpeedsUp = false
    @Published private(set) var sleep = SleepTimer.off
    @Published private(set) var sleepStarts = 0

    /// Where the next video opened should start, in seconds, when a link asked for a moment; taken once.
    var startAt: Double?

    /// Where the floating mini player rests: which side, and top or bottom.
    @Published var floatAtStart = false
    @Published var floatAtTop = false

    /// Videos played before this one, the most recent last, for Previous.
    @Published private var before: [VideoData] = []

    /// True when there is a video to go back to.
    var hasPrevious: Bool { !before.isEmpty }

    func open(_ video: VideoData) {
        if video.id != self.video?.id {
            Diagnostics.shared.info(area: "screen", text: "opened \(video.isSong ? "song" : "video") \(video.id)")
            disliked = false
            if let playing = self.video {
                before = Array((before.filter { $0.id != playing.id } + [playing]).suffix(50))
            }
            // Videos and songs never share a queue, as in the service's own apps: a video starts with the
            // songs left from an album taken out, so a video is followed by videos, and a song by songs.
            queue = queue.filter { $0.isSong == video.isSong }
            show(video)
        }
        expanded = true
    }

    /// Goes back to the video played before this one; Next then returns to this one.
    func previous() {
        guard let back = before.last else { return }
        let current = video
        before.removeLast()
        show(back)
        if let current { queue = [current] + queue.filter { $0.id != current.id } }
    }

    /// Fills in what a video opened from a link didn't say, once its page has been read.
    func describe(title: String, channelName: String?, channelId: String?) {
        guard let now = video, now.title.isEmpty, !title.isEmpty else { return }
        video = VideoData(
            id: now.id, title: title, channel: channelName ?? now.channel, meta: now.meta,
            picture: now.picture, corner: now.corner, badge: now.badge,
            item: now.item?.titled(title: title, channelName: channelName, channelId: channelId)
        )
    }

    /// Puts `video` in the player with a fresh page, without touching the history.
    private func show(_ video: VideoData) {
        guard video.id != self.video?.id else { return }
        self.video = video
        upNext = []
        chapters = []
        replays = []
        mostReplayed = []
        commentsOpen = false
        looping = false
        loopFromMs = nil
        loopToMs = nil
        loopSpeedsUp = false
    }

    /// Videos the person asked to play next, before anything from up next.
    @Published private(set) var queue: [VideoData] = []

    /// What plays when this one ends or Next is pressed.
    var next: VideoData? { queue.first ?? upNext.first }

    /// Plays `video` after the one playing, or now when nothing is.
    func playNext(_ video: VideoData) {
        if self.video == nil { open(video) } else { queue = [video] + queue.filter { $0.id != video.id } }
    }

    /// Puts `video` at the end of the queue, or plays it now when nothing is playing.
    func addToQueue(_ video: VideoData) {
        if self.video == nil { open(video) } else { queue = queue.filter { $0.id != video.id } + [video] }
    }

    /// Takes `id` out of the queue.
    func removeFromQueue(_ id: String) {
        queue = queue.filter { $0.id != id }
    }

    /// Moves the queued video at `from` one place up, or down when `up` is false.
    func moveInQueue(from: Int, up: Bool) {
        let to = up ? from - 1 : from + 1
        guard queue.indices.contains(from), queue.indices.contains(to) else { return }
        var moved = queue
        moved.insert(moved.remove(at: from), at: to)
        queue = moved
    }

    /// Plays the queued video `id` now, the rest of the queue after it.
    func playFromQueue(_ id: String) {
        guard let chosen = queue.first(where: { $0.id == id }) else { return }
        queue = queue.filter { $0.id != id }
        open(chosen)
    }

    /// Plays `videos` in order from the first, as a playlist's Play does.
    func playAll(_ videos: [VideoData]) {
        guard let first = videos.first else { return }
        open(first)
        queue = Array(videos.dropFirst())
    }

    /// Plays `songs` from the one at `from`, the rest after it, as an album or a list of
    /// songs does; with `shuffle`, all of them in a mixed order. Once the queue runs out,
    /// the song's radio carries on.
    func playSongs(_ songs: [Song], from: Int = 0, shuffle: Bool = false) {
        let order = shuffle ? songs.shuffled() : Array(songs.dropFirst(max(from, 0)))
        guard let first = order.first else { return }
        open(VideoData(first.toVideo()))
        queue = order.dropFirst().map { VideoData($0.toVideo()) }
        shuffled = shuffle
    }

    /// True when the songs queued were mixed into a random order.
    @Published var shuffled = false

    /// Mixes what is queued and what plays next into a random order, or leaves them as they are.
    func shuffleUpNext(_ on: Bool) {
        shuffled = on
        if on {
            queue = queue.shuffled()
            upNext = upNext.shuffled()
        }
    }

    /// Moves on to what plays next, keeping the player open or minimised as it is.
    /// Follows a TV that moved on by itself to `video`, through its queue, its own autoplay or its
    /// remote: the videos lined up before it are dropped, and the player stays open or put away as it was.
    func follow(_ video: VideoData) {
        if let at = queue.firstIndex(where: { $0.id == video.id }) { queue = Array(queue.dropFirst(at + 1)) }
        let wasOpen = expanded
        open(video)
        if !wasOpen { expanded = false }
    }

    func advance() {
        guard let coming = next else { return }
        queue.removeAll { $0.id == coming.id }
        let wasOpen = expanded
        open(coming)
        if !wasOpen { expanded = false }
    }

    func expand() { expanded = true }

    func minimize() {
        if expanded { Diagnostics.shared.info(area: "screen", text: "player made small") }
        fullscreen = false
        expanded = false
    }

    func close() {
        if video != nil { Diagnostics.shared.info(area: "screen", text: "player closed") }
        fullscreen = false
        expanded = false
        video = nil
        upNext = []
        before = []
    }

    func startSleep(_ timer: SleepTimer) {
        sleep = timer
        sleepStarts += 1
        sleepEndsAt = timer.minutes.map { Date().addingTimeInterval(Double($0) * 60) }
    }

    func slept() {
        sleep = .off
        sleepEndsAt = nil
    }

    /// When a timer of minutes runs out; nil for none.
    private var sleepEndsAt: Date?

    /// How long the sleep timer has left, in seconds, while one of minutes runs.
    func sleepLeft() -> TimeInterval? { sleepEndsAt.map { max($0.timeIntervalSinceNow, 0) } }

    /// The language to show captions in: the one picked in the player, else the setting's, else the phone's own.
    func captionsLanguage(_ prefs: Preferences) -> String {
        captionLanguage ?? prefs.captionLanguage ?? phoneLanguage
    }
}

/// The phone's own language as a code such as "en", for captions when none was picked.
let phoneLanguage = Locale.current.language.languageCode?.identifier ?? "en"
