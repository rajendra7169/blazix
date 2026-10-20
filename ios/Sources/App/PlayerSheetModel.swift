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

/// A playlist or mix played through, as its panel shows it: its name, its id when it is the service's,
/// who made it, whether it is one of the service's mixes, and its videos in the order they play.
struct PlayingList: Equatable {
    let title: String
    var videos: [VideoData]
    var id: String? = nil
    var owner: String? = nil
    var isMix: Bool

    init(title: String, videos: [VideoData], id: String? = nil, owner: String? = nil) {
        self.title = title
        // A video in a playlist twice is kept once, where it first comes, as every place in the list is found by its video.
        var seen = Set<String>()
        self.videos = videos.filter { seen.insert($0.id).inserted }
        self.id = id
        self.owner = owner
        isMix = id?.hasPrefix("RD") == true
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
    /// Full screen; leaving it, in any way, unlocks the screen too.
    @Published var fullscreen = false {
        didSet { if !fullscreen && locked { locked = false } }
    }
    /// In full screen, every touch on the picture is ignored until it is unlocked, as in the service's app.
    @Published var locked = false
    /// On-the-go mode: big buttons, sound only, over everything.
    @Published var onTheGo = false
    /// Only the sound is played, the picture not fetched, to save data and battery, the video's own picture
    /// standing in; kept from video to video until turned off.
    @Published var soundOnly = false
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

    /// Whether a broadcast's chat, live or replayed, fills the page under the video.
    @Published var chatOpen = false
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
            // A video from outside the list playing ends the list, as in the service's app.
            if let list, !list.videos.contains(where: { $0.id == video.id }) { self.list = nil }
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
        if list?.videos.contains(where: { $0.id == back.id }) == true { queueRestOfList() }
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
        chatOpen = false
        looping = false
        loopFromMs = nil
        loopToMs = nil
        loopSpeedsUp = false
    }

    /// Videos the person asked to play next, before anything from up next.
    @Published private(set) var queue: [VideoData] = []

    /// What plays when this one ends or Next is pressed: the queue, the list again from the top when it loops, then up next.
    var next: VideoData? { queue.first ?? (loopList ? list?.videos.first : nil) ?? upNext.first }

    /// The playlist or mix being played through, every video of it in order; nil while single videos play.
    @Published private(set) var list: PlayingList?

    /// Starts the list again from the top after its last video.
    @Published var loopList = false

    /// Plays `list` from its video at `from`, the rest of it after, as a playlist's Play does.
    func playList(_ list: PlayingList, from: Int = 0) {
        guard list.videos.indices.contains(from) else { return }
        self.list = list
        loopList = false
        open(list.videos[from])
        queue = Array(list.videos.dropFirst(from + 1))
    }

    /// Plays the list's video `id` now, the list going on from there.
    func playInList(_ id: String) {
        guard let now = list else { return playFromQueue(id) }
        guard let chosen = now.videos.first(where: { $0.id == id }) else { return }
        open(chosen)
        queueRestOfList()
    }

    /// Moves the list's video at `from` to `to`, as dragged; what plays next follows the new order.
    func moveInList(from: Int, to: Int) {
        guard var now = list, now.videos.indices.contains(from), now.videos.indices.contains(to), from != to else { return }
        now.videos.insert(now.videos.remove(at: from), at: to)
        list = now
        queueRestOfList()
    }

    /// Takes `id` out of the list, unless it is the one playing.
    func removeFromList(_ id: String) {
        guard var now = list else { return removeFromQueue(id) }
        guard id != video?.id else { return }
        now.videos.removeAll { $0.id == id }
        list = now
        queueRestOfList()
    }

    /// Mixes the list's videos after the one playing into a random order.
    func shuffleList() {
        guard var now = list else { return shuffleUpNext(!shuffled) }
        let at = now.videos.firstIndex { $0.id == video?.id } ?? -1
        now.videos = Array(now.videos.prefix(at + 1)) + now.videos.dropFirst(at + 1).shuffled()
        list = now
        queueRestOfList()
    }

    /// With a list playing, what plays next is the rest of the list after the video playing.
    private func queueRestOfList() {
        guard let now = list, let at = now.videos.firstIndex(where: { $0.id == video?.id }) else { return }
        queue = Array(now.videos.dropFirst(at + 1))
    }

    /// Plays `video` after the one playing, or now when nothing is; with a list playing, it joins the list there.
    func playNext(_ video: VideoData) {
        guard self.video != nil else { return open(video) }
        if var now = list {
            let rest = now.videos.filter { $0.id != video.id }
            let at = rest.firstIndex { $0.id == self.video?.id } ?? -1
            now.videos = Array(rest.prefix(at + 1)) + [video] + rest.dropFirst(at + 1)
            list = now
            return queueRestOfList()
        }
        queue = [video] + queue.filter { $0.id != video.id }
    }

    /// Puts `video` at the end of the queue, or plays it now when nothing is playing; with a list playing, at its end.
    func addToQueue(_ video: VideoData) {
        guard self.video != nil else { return open(video) }
        if var now = list {
            now.videos = now.videos.filter { $0.id != video.id } + [video]
            list = now
            return queueRestOfList()
        }
        queue = queue.filter { $0.id != video.id } + [video]
    }

    /// Takes `id` out of the queue.
    func removeFromQueue(_ id: String) {
        queue = queue.filter { $0.id != id }
    }

    /// Moves the queued video at `from` to `to`, as dragged.
    func moveInQueue(from: Int, to: Int) {
        guard queue.indices.contains(from), queue.indices.contains(to), from != to else { return }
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
        // In a list, what comes after is the list from there, which also starts it again when it loops.
        if list?.videos.contains(where: { $0.id == coming.id }) == true { queueRestOfList() }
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
        list = nil
        queueOpen = false
        onTheGo = false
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
