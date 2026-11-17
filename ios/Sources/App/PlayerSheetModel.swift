import BlazixCore
import SwiftUI

/// When the sleep timer stops playing: after some minutes, when this video ends, or, for songs, once so many
/// `songs` have played to their end, the one playing counted first; `songs` counts down as each ends.
struct SleepTimer: Equatable {
    var minutes: Int?
    var atEnd = false
    var songs: Int? = nil

    static let off = SleepTimer(minutes: nil)

    var label: String {
        if atEnd { return "End of video" }
        if let minutes { return "\(minutes) min" }
        if let songs { return songsText(songs) }
        return "Off"
    }

    /// True when it stops at the end of what is playing now.
    var stopsAtEnd: Bool { atEnd || songs == 1 }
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
    /// Repeat what is playing; for a song, the music player's repeat set to this song, or, turned off, to no repeat.
    @Published var looping = false {
        didSet {
            guard songsOn, oldValue != looping else { return }
            let mode = looping ? RepeatMode.one : (songs.repeatMode == RepeatMode.one ? RepeatMode.off : songs.repeatMode)
            if mode != songs.repeatMode { songs = songs.repeating(mode: mode) }
        }
    }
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

    /// True when there is a video to go back to. For a song, a song above it in the music player's queue, or at its
    /// top, a song played before it that the queue doesn't hold.
    var hasPrevious: Bool { songsOn ? (songs.previousAt != nil || songBefore != nil) : !before.isEmpty }

    /// For a song at the top of the music player's queue, the one played before it, when the queue doesn't hold it.
    private var songBefore: VideoData? {
        guard let last = before.last, !songs.ids.contains(last.id) else { return nil }
        return last
    }

    func open(_ video: VideoData) {
        if video.id != self.video?.id {
            Diagnostics.shared.info(area: "screen", text: "opened \(video.isSong ? "song" : "video") \(video.id)")
            disliked = false
            if let playing = self.video {
                before = Array((before.filter { $0.id != playing.id } + [playing]).suffix(50))
            }
            // Videos and songs never share a queue, as in the service's own apps: a video starts with the
            // songs left from an album taken out, so a video is followed by videos, and a song by songs.
            if video.isSong {
                // A song is played where it stands in the music player's queue, or joins it after the one
                // playing; the first song after videos starts it, with any songs asked for meanwhile after it.
                let asked = self.video?.isSong == true ? [] : queue.filter { $0.isSong && $0.id != video.id }
                lineUp(songs.playingNow(id: video.id).withAdded(added: asked.map(\.id)), known: asked + [video])
            } else {
                leaveSongs()
                queue = queue.filter { !$0.isSong }
            }
            // A video from outside the list playing ends the list, as in the service's app.
            if let list, !list.videos.contains(where: { $0.id == video.id }) { self.list = nil }
            show(video)
        }
        expanded = true
    }

    /// Goes back to the video played before this one; Next then returns to this one. For a song, to the song
    /// above it in the music player's queue, and at its top, to the song played before it, which joins the queue.
    func previous() {
        if songsOn {
            if let above = songs.previousAt.flatMap({ songsKnown[songs.ids[Int($0.int32Value)]] }) {
                lineUp(songs.playingNow(id: above.id))
                show(above)
                return
            }
            guard let earlier = songBefore else { return }
            if earlier.isSong {
                before.removeLast()
                lineUp(songs.goingBackTo(id: earlier.id), known: [earlier])
                show(earlier)
                return
            }
            leaveSongs()
        }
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
        backToShorts = nil
        self.video = video
        upNext = []
        chapters = []
        replays = []
        mostReplayed = []
        commentsOpen = false
        chatOpen = false
        loopFromMs = nil
        loopToMs = nil
        loopSpeedsUp = false
        // A song repeats as the music player's repeat says; a video starts without.
        looping = video.isSong && songs.repeatMode == RepeatMode.one
    }

    /// Videos the person asked to play next, before anything from up next.
    @Published private(set) var queue: [VideoData] = []

    /// What plays when this one ends or Next is pressed: the queue, the list again from the top when it loops, then
    /// up next. For a song, the music player's next song, the first again when the whole queue repeats, then its radio.
    var next: VideoData? {
        if songsOn { return songs.nextAt.flatMap { songsKnown[songs.ids[Int($0.int32Value)]] } ?? upNext.first }
        return queue.first ?? (loopList ? list?.videos.first : nil) ?? upNext.first
    }

    /// The songs lined up in the music player while a song plays, as a music app keeps them: those played, the one
    /// playing and those to come, by id, shuffled or not, and repeating as asked. Empty while a video plays, but for
    /// how it repeats, which carries on to the next songs.
    @Published private(set) var songs = SongQueue.Companion.shared.of(ids: [], at: -1)
    /// Every song the music player's queue holds, by id, to show and play them.
    @Published private var songsKnown: [String: VideoData] = [:]
    /// Where the songs lined up come from, such as an album's name, for the queue's heading; nil when they are songs picked here and there.
    @Published private(set) var songsTitle: String?
    /// Goes up each time the song playing is to start again from the top, as when the whole queue repeats and it is the only song.
    @Published private(set) var startsOver = 0
    /// The music player's queue locked, as it opens: songs can't be dragged to new places until it is unlocked.
    @Published var songsLocked = true

    /// Every song of the music player's queue, in the order they play.
    var songList: [VideoData] { songs.ids.compactMap { songsKnown[$0] } }

    /// True while a song plays, when the music player's queue says what comes next.
    private var songsOn: Bool { video?.isSong == true }

    /// Lines up `next` in the music player, knowing the songs `known`, and keeps what plays next and the shuffle key in step.
    private func lineUp(_ next: SongQueue, known: [VideoData] = []) {
        let held = Set(next.ids)
        var all = songsKnown
        for song in known { all[song.id] = song }
        // Only the songs it still holds are kept, so a long listen doesn't gather every song ever queued.
        songsKnown = all.filter { held.contains($0.key) }
        songs = next
        shuffled = next.shuffled
        queue = next.coming.compactMap { songsKnown[$0] }
    }

    /// Leaves the music player's queue as a video starts: only how it repeats stays, for the next songs.
    private func leaveSongs() {
        guard !songs.ids.isEmpty || songsTitle != nil else { return }
        songs = SongQueue.Companion.shared.of(ids: [], at: -1).repeating(mode: songs.repeatMode)
        songsKnown = [:]
        songsTitle = nil
        shuffled = false
    }

    /// Plays the song at `index` of the music player's queue now; the one playing just plays on.
    func playSongAt(_ index: Int) {
        let ids = songs.ids
        guard ids.indices.contains(index), let chosen = songsKnown[ids[index]] else { return }
        open(chosen)
    }

    /// Moves the song at `from` in the music player's queue to `to`, as dragged.
    func moveSong(from: Int, to: Int) { lineUp(songs.moved(from: Int32(from), to: Int32(to))) }

    /// Takes the songs `ids` out of the music player's queue, all but the one playing.
    func takeOutSongs(_ ids: [String]) { lineUp(songs.without(gone: ids)) }

    /// Puts back `song`, taken out a moment ago, where it was in the music player's queue.
    func putBackSong(_ song: VideoData, at index: Int) {
        let added = songs.withAdded(added: [song.id])
        let last = added.ids.count - 1
        lineUp(added.moved(from: Int32(last), to: Int32(min(max(index, 0), last))), known: [song])
    }

    /// Moves the song at `index` of the music player's queue to play after the one playing, behind any picked before it.
    func playSongNext(_ index: Int) { lineUp(songs.playingNextFrom(index: Int32(index))) }

    /// Puts `picked` to play after the one playing, in their order, behind any picked before.
    func playSongsNext(_ picked: [VideoData]) { lineUp(songs.withNext(added: picked.map(\.id)), known: picked) }

    /// Takes out every song in the music player's queue but the one playing.
    func clearSongs() { lineUp(songs.cleared()) }

    /// Plays `song` on its own, its radio playing on after it, as Start radio does.
    func startRadio(_ song: VideoData) {
        open(song)
        lineUp(SongQueue.Companion.shared.of(ids: [song.id], at: 0).repeating(mode: songs.repeatMode), known: [song])
        songsTitle = nil
    }

    /// The repeat key: off, the whole queue, this song, and off again.
    func repeatNext() {
        let mode = songs.repeatMode.following
        songs = songs.repeating(mode: mode)
        looping = mode == RepeatMode.one
    }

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

    /// Moves the list's or the queue's video `id` to play straight after the one playing, as a swipe to the right
    /// in the list panel does; with a song playing, in the music player's queue.
    func playNextInList(_ id: String) {
        guard let now = list else {
            if songsOn {
                if let index = songs.ids.firstIndex(of: id) { playSongNext(index) }
                return
            }
            guard let from = queue.firstIndex(where: { $0.id == id }), from > 0 else { return }
            var moved = queue
            moved.insert(moved.remove(at: from), at: 0)
            queue = moved
            return
        }
        guard let from = now.videos.firstIndex(where: { $0.id == id }) else { return }
        let at = now.videos.firstIndex { $0.id == video?.id } ?? -1
        guard from != at else { return }
        // One played above the one playing leaves a gap when it moves, so right after is one place sooner.
        moveInList(from: from, to: from > at ? at + 1 : at)
    }

    /// Puts back `video`, taken out of the list or the queue a moment ago, at `index` of the list panel: the list's
    /// own place, or in the queue, the place under the one playing.
    func putBackInList(_ video: VideoData, at index: Int) {
        if var now = list {
            guard !now.videos.contains(where: { $0.id == video.id }) else { return }
            now.videos.insert(video, at: min(max(index, 0), now.videos.count))
            list = now
            return queueRestOfList()
        }
        if songsOn { return putBackSong(video, at: Int(songs.at) + index) }
        guard !queue.contains(where: { $0.id == video.id }) else { return }
        var put = queue
        put.insert(video, at: min(max(index - 1, 0), put.count))
        queue = put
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

    /// Plays `video` after the one playing, or now when nothing is; with a list playing, it joins the list there,
    /// and with a song playing, the music player's queue, behind any picked to play next before it.
    func playNext(_ video: VideoData) {
        guard self.video != nil else { return open(video) }
        if songsOn { return playSongsNext([video]) }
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
        if songsOn { return lineUp(songs.withAdded(added: [video.id]), known: [video]) }
        if var now = list {
            now.videos = now.videos.filter { $0.id != video.id } + [video]
            list = now
            return queueRestOfList()
        }
        queue = queue.filter { $0.id != video.id } + [video]
    }

    /// Takes `id` out of the queue.
    func removeFromQueue(_ id: String) {
        if songsOn { return takeOutSongs([id]) }
        queue = queue.filter { $0.id != id }
    }

    /// Moves the queued video at `from` to `to`, as dragged.
    func moveInQueue(from: Int, to: Int) {
        if songsOn {
            let after = Int(songs.at) + 1
            return moveSong(from: from + after, to: to + after)
        }
        guard queue.indices.contains(from), queue.indices.contains(to), from != to else { return }
        var moved = queue
        moved.insert(moved.remove(at: from), at: to)
        queue = moved
    }

    /// Plays the queued video `id` now, the rest of the queue after it.
    func playFromQueue(_ id: String) {
        if songsOn {
            if let chosen = songsKnown[id] { open(chosen) }
            return
        }
        guard let chosen = queue.first(where: { $0.id == id }) else { return }
        queue = queue.filter { $0.id != id }
        open(chosen)
    }

    /// Plays `songs` from the one at `from`, as an album or a list of songs does: all of them make the music
    /// player's queue, the ones before it above it; with `shuffle`, all of them in a mixed order, from any of
    /// them. `title` says where they come from, for the queue's heading. Once the queue runs out, the song's
    /// radio carries on, unless the whole queue repeats.
    func playSongs(_ songs: [Song], from: Int = 0, shuffle: Bool = false, title: String? = nil) {
        playQueue(songs.map { VideoData($0.toVideo()) }, from: from, shuffle: shuffle, title: title)
    }

    /// Plays `videos`, songs as the music player has them, as `playSongs` does: a fresh queue of them all, from the one at `from`.
    func playQueue(_ videos: [VideoData], from: Int = 0, shuffle: Bool = false, title: String? = nil) {
        let ids = videos.map(\.id)
        guard !ids.isEmpty else { return }
        let at = ids.indices.contains(from) ? from : 0
        let lined = (shuffle ? SongQueue.Companion.shared.shuffledOf(ids: ids) : SongQueue.Companion.shared.of(ids: ids, at: Int32(at)))
            .repeating(mode: self.songs.repeatMode)
        guard let first = videos.first(where: { $0.id == lined.playing }) else { return }
        open(first)
        lineUp(lined, known: videos)
        songsTitle = title
    }

    /// True when the songs queued were mixed into a random order.
    @Published var shuffled = false

    /// Mixes what is queued and what plays next into a random order, or leaves them as they are. For songs, the
    /// music player's whole queue after the one playing is mixed, and turned off again it goes back to its order.
    func shuffleUpNext(_ on: Bool) {
        if songsOn {
            lineUp(songs.withShuffle(on: on))
            if on { upNext = upNext.shuffled() }
            return
        }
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
        // The music player's queue keeps the songs played, so the TV's song is only moved on to there.
        if !songsOn, let at = queue.firstIndex(where: { $0.id == video.id }) { queue = Array(queue.dropFirst(at + 1)) }
        let wasOpen = expanded
        open(video)
        if !wasOpen { expanded = false }
    }

    func advance() {
        guard let coming = next else { return }
        let wasOpen = expanded
        if songsOn {
            // The whole queue repeating with one song in it: that song again, from the top.
            if coming.id == video?.id { startsOver &+= 1 } else { open(coming) }
            if !wasOpen { expanded = false }
            return
        }
        queue.removeAll { $0.id == coming.id }
        open(coming)
        // In a list, what comes after is the list from there, which also starts it again when it loops.
        if list?.videos.contains(where: { $0.id == coming.id }) == true { queueRestOfList() }
        if !wasOpen { expanded = false }
    }

    func expand() {
        // A short made small from its screen opens that screen again on it, where swiping goes on.
        if let back = backToShorts {
            backToShorts = nil
            return back()
        }
        expanded = true
    }

    /// A short video made small from its screen opened from a feed, as Back does, as the service's app has it: the
    /// mini player carries it on from where it was, and tapped or pulled up, opens that screen again on it, not the
    /// usual player. Nil for anything else in the player.
    private var backToShorts: (() -> Void)?

    /// Puts `video`, a short made small from its screen, in the mini player, carrying on; `backTo` opens that screen again.
    func openSmall(_ video: VideoData, backTo: @escaping () -> Void) {
        open(video)
        expanded = false
        backToShorts = backTo
    }

    func minimize() {
        if expanded { Diagnostics.shared.info(area: "screen", text: "player made small") }
        fullscreen = false
        expanded = false
    }

    func close() {
        if video != nil { Diagnostics.shared.info(area: "screen", text: "player closed") }
        // The songs lined up go with the music player; videos queued stay for the next video.
        if songsOn { queue = [] }
        fullscreen = false
        expanded = false
        video = nil
        backToShorts = nil
        upNext = []
        before = []
        list = nil
        queueOpen = false
        onTheGo = false
        leaveSongs()
    }

    func startSleep(_ timer: SleepTimer) {
        sleep = timer
        sleepStarts += 1
        sleepEndsAt = timer.minutes.map { Date().addingTimeInterval(Double($0) * 60) }
    }

    /// What is playing has played to its end: a sleep timer counting songs counts one more. True when the timer
    /// says stop here, at the end of this one or of the last song it counts.
    func playedThrough() -> Bool {
        guard let left = sleep.songs else { return sleep.atEnd }
        if left <= 1 { return true }
        sleep.songs = left - 1
        return false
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
