import BlazixCore
import SwiftUI

/// Watching together, as on Android: the shared room from the app's one `WatchTogether`, kept on the main thread
/// for the screens, with the sheet's being open and a room code handed over by a link.
@MainActor
final class TogetherModel: ObservableObject {
    static let shared = TogetherModel()

    @Published private(set) var state: TogetherState = TogetherStateIdle.shared
    @Published private(set) var asking: [TogetherMember] = []
    /// Where the room's video is; read by the runner, not drawn, so it doesn't redraw anything as it moves.
    private(set) var room: RoomPlayback?
    /// The watch-together sheet is open, and a code to fill in, from a link.
    @Published var sheetOpen = false
    @Published var presetCode: String?
    private var watching: KotlinAutoCloseable?

    init() {
        watching = Services.together.watch { [weak self] state, room, asking in
            DispatchQueue.main.async {
                guard let self else { return }
                self.room = room
                if !Self.same(self.state, state) { self.state = state }
                if self.asking.map(\.id) != asking.map(\.id) { self.asking = asking }
            }
        }
    }

    /// The room this phone is in, when it is in one.
    var inRoom: TogetherStateInRoom? { state as? TogetherStateInRoom }

    /// Opens the sheet, with a room's code filled in when a link gave one.
    func open(code: String? = nil) {
        if let code { presetCode = TogetherRules.shared.tidyCode(typed: code) }
        sheetOpen = true
    }

    private static func same(_ a: TogetherState, _ b: TogetherState) -> Bool {
        (a as? KotlinBase)?.isEqual(b as? KotlinBase) ?? false
    }
}

/// Keeps this phone's player in step with the room, while it is in one: as the host, telling the room what
/// plays, and when it plays, pauses or jumps; as a guest, opening what the host plays and staying at their
/// moment, moved back should it drift.
/// It holds the room's sheet too, wherever it is opened from.
struct TogetherRunner: View {
    @ObservedObject private var together = TogetherModel.shared
    @EnvironmentObject private var sheet: PlayerSheetModel
    @Environment(\.models) private var models

    var body: some View {
        let room = together.inRoom
        Color.clear
            .frame(width: 0, height: 0)
            .task(id: room.map { "\($0.code)|\($0.isHost)" } ?? "") {
                guard let room else { return }
                await run(host: room.isHost)
            }
            .sheet(isPresented: $together.sheetOpen) { WatchTogetherSheet() }
    }

    private func run(host: Bool) async {
        let room = Services.together
        var readyFor: String?
        var seekedAt: Int64 = 0
        while !Task.isCancelled {
            if let playback = models.playback, let now = together.room {
                let local = LocalPlay(videoId: playback.id, positionMs: Int64(playback.position * 1000), playing: playback.playing, loading: playback.loading)
                let serverNow = room.serverNow()
                if host {
                    for step in TogetherRules.shared.lead(room: now, local: local, video: shared(playback), serverNowMs: serverNow) {
                        if let share = step as? LeadStepShare {
                            room.share(video: share.video)
                        } else if let play = step as? LeadStepPlay {
                            room.play(positionMs: play.atMs)
                        } else if let pause = step as? LeadStepPause {
                            room.pause(positionMs: pause.atMs)
                        } else if let seek = step as? LeadStepSeek {
                            room.seek(positionMs: seek.atMs)
                        }
                    }
                } else {
                    for step in TogetherRules.shared.follow(room: now, local: local, serverNowMs: serverNow) {
                        if let open = step as? FollowStepOpen {
                            sheet.startAt = Double(open.atMs) / 1000
                            sheet.open(videoData(open.video))
                        } else if let seek = step as? FollowStepSeekTo {
                            // Moved once, it is given time to settle before being moved again.
                            if serverNow - seekedAt > Self.settleMs {
                                seekedAt = serverNow
                                playback.seek(to: Double(seek.atMs) / 1000)
                            }
                        } else if step is FollowStepPlay {
                            playback.play()
                        } else if step is FollowStepPause {
                            playback.pause()
                        }
                    }
                    if let id = now.video?.id, playback.id == id, !playback.loading, readyFor != id {
                        room.ready(videoId: id)
                        readyFor = id
                    }
                }
            }
            try? await Task.sleep(for: .milliseconds(Self.tickMs))
        }
    }

    /// The host's open video as the room passes it around; a video opened from a link has its title from the
    /// player until its page is read. None for a song, a broadcast or a short.
    private func shared(_ playback: PlaybackModel) -> TogetherVideo? {
        guard let video = sheet.video, !video.isSong, video.item?.isLive != true, video.corner != "LIVE", video.item?.isShort != true else { return nil }
        let length = (video.item?.lengthSeconds?.int64Value ?? 0) * 1000
        return TogetherVideo(
            id: video.id,
            title: video.title.isEmpty ? (playback.title ?? "") : video.title,
            channel: (video.channel ?? "").isEmpty ? (playback.channelName ?? "") : (video.channel ?? ""),
            durationMs: length > 0 ? length : (playback.id == video.id && playback.duration > 0 ? Int64(playback.duration * 1000) : 0),
            picture: "https://i.ytimg.com/vi/\(video.id)/mqdefault.jpg"
        )
    }

    /// The room's video as this app's own, to open it.
    private func videoData(_ video: TogetherVideo) -> VideoData {
        let saved = SavedVideo(
            id: video.id, title: video.title, channelName: video.channel.isEmpty ? nil : video.channel, channelId: nil,
            lengthSeconds: video.durationMs > 0 ? KotlinLong(value: video.durationMs / 1000) : nil,
            picture: video.picture.isEmpty ? nil : video.picture, isShort: false, positionSeconds: 0, at: 0
        )
        return saved.toItem().map(VideoData.init)
            ?? VideoData(id: video.id, title: video.title, channel: video.channel, meta: "", picture: URL(string: video.picture), corner: nil, badge: nil)
    }

    /// How often the room and the player are compared, and how long a guest moved in time is left to settle.
    private static let tickMs = 700
    private static let settleMs: Int64 = 3_000
}
