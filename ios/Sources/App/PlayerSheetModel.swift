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
    @Published private(set) var expanded = false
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
    @Published var looping = false
    @Published private(set) var sleep = SleepTimer.off
    @Published private(set) var sleepStarts = 0

    /// Where the next video opened should start, in seconds, when a link asked for a moment; taken once.
    var startAt: Double?

    func open(_ video: VideoData) {
        if video.id != self.video?.id {
            self.video = video
            upNext = []
            chapters = []
            replays = []
            mostReplayed = []
            looping = false
        }
        expanded = true
    }

    /// Videos the person asked to play next, before anything from up next.
    @Published private(set) var queue: [VideoData] = []

    /// What plays when this one ends or Next is pressed.
    var next: VideoData? { queue.first ?? upNext.first }

    /// Plays `video` after the one playing, or now when nothing is.
    func playNext(_ video: VideoData) {
        if self.video == nil { open(video) } else { queue = [video] + queue.filter { $0.id != video.id } }
    }

    /// Plays `videos` in order from the first, as a playlist's Play does.
    func playAll(_ videos: [VideoData]) {
        guard let first = videos.first else { return }
        open(first)
        queue = Array(videos.dropFirst())
    }

    /// Moves on to what plays next, keeping the player open or minimised as it is.
    func advance() {
        guard let coming = next else { return }
        queue.removeAll { $0.id == coming.id }
        let wasOpen = expanded
        open(coming)
        if !wasOpen { expanded = false }
    }

    func expand() { expanded = true }

    func minimize() {
        fullscreen = false
        expanded = false
    }

    func close() {
        fullscreen = false
        expanded = false
        video = nil
        upNext = []
    }

    func startSleep(_ timer: SleepTimer) {
        sleep = timer
        sleepStarts += 1
    }

    func slept() { sleep = .off }
}
