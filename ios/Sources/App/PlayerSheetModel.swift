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
    @Published var captions = false
    @Published var looping = false
    @Published private(set) var sleep = SleepTimer.off
    @Published private(set) var sleepStarts = 0

    func open(_ video: VideoData) {
        if video.id != self.video?.id {
            self.video = video
            upNext = []
            chapters = []
            looping = false
        }
        expanded = true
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
