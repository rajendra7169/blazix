import AVFoundation
import BlazixCore
import SwiftUI
import UIKit

/// The one player for the whole app: the engine finds the streams, AVPlayer
/// plays them, and the screens draw their own controls from what is published
/// here. Opening a video anywhere stops the one before it.
@MainActor
final class PlaybackModel: ObservableObject {
    let player = AVPlayer()
    private let engine: Engine
    private var finding: Task<Void, Never>?
    private var asked: (id: String, start: Double, loop: Bool)?
    private var loop = false
    /// True from asking for a video until its picture is handed to the player.
    private var resolving = false
    private var timeWatcher: Any?
    private var endWatcher: NSObjectProtocol?

    @Published private(set) var id: String?
    @Published private(set) var title: String?
    @Published private(set) var channelName: String?
    @Published private(set) var playing = false
    @Published private(set) var loading = false
    /// Seconds.
    @Published private(set) var position: Double = 0
    @Published private(set) var duration: Double = 0
    @Published private(set) var problem: String?
    /// The video opened last, which keeps playing in the mini player after its page is left.
    @Published var watching: VideoData?
    /// The video whose page is showing right now, if any; the mini player steps aside for it.
    @Published var pageShowing: String?

    // AVPlayer decodes H.264 video and AAC audio everywhere; the other codecs
    // the service offers come as WebM, which it cannot open.
    private let wish = PlaybackWish(
        maxHeight: nil,
        videoCodecs: [VideoCodec.h264],
        audioCodecs: [AudioCodec.aac],
        allowHdr: false,
        preferDrc: false,
        audioTrackId: nil,
        decodeLimits: [:]
    )

    init(engine: Engine) {
        self.engine = engine
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
        timeWatcher = player.addPeriodicTimeObserver(
            forInterval: CMTime(seconds: 0.25, preferredTimescale: 600),
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.readPlayer() }
        }
        endWatcher = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in self?.ended() }
        }
    }

    /// Plays `id` from `start` seconds. Loading the video already loaded keeps it playing.
    func load(_ id: String, start: Double = 0, loop: Bool = false) {
        self.loop = loop
        if self.id == id && problem == nil {
            player.play()
            return
        }
        asked = (id, start, loop)
        finding?.cancel()
        player.replaceCurrentItem(with: nil)
        self.id = id
        title = nil
        channelName = nil
        problem = nil
        loading = true
        resolving = true
        playing = false
        position = 0
        duration = 0

        finding = Task { @MainActor in
            do {
                let resolution = try await engine.resolve(link: id, wish: wish, audioOnly: false)
                guard !Task.isCancelled, self.id == id else { return }
                if let playable = resolution as? ResolutionPlayable {
                    title = playable.info.title
                    channelName = playable.info.channelName
                    duration = Double(playable.info.lengthSeconds)
                    let item = try await Self.item(for: playable)
                    guard !Task.isCancelled, self.id == id else { return }
                    guard let item else { return fail("This video can't be played right now.") }
                    resolving = false
                    player.replaceCurrentItem(with: item)
                    if start > 0 {
                        _ = await player.seek(to: CMTime(seconds: start, preferredTimescale: 600))
                    }
                    player.play()
                } else if let refused = resolution as? ResolutionRefused {
                    fail(refused.reason)
                } else {
                    fail("This video can't be played right now.")
                }
            } catch {
                if !Task.isCancelled { fail("This video can't be played right now.") }
            }
        }
    }

    func toggle() {
        if player.timeControlStatus == .playing {
            player.pause()
        } else {
            if duration > 0 && position >= duration - 0.5 {
                player.seek(to: .zero)
            }
            player.play()
        }
        readPlayer()
    }

    func pause() {
        player.pause()
        readPlayer()
    }

    func seek(to seconds: Double) {
        player.seek(to: CMTime(seconds: seconds, preferredTimescale: 600))
        position = seconds
    }

    func retry() {
        guard let again = asked else { return }
        id = nil
        load(again.id, start: again.start, loop: again.loop)
    }

    private func fail(_ reason: String) {
        resolving = false
        problem = reason
        loading = false
        playing = false
    }

    private func readPlayer() {
        guard id != nil, problem == nil else { return }
        let status = player.timeControlStatus
        playing = status == .playing
        loading = resolving || status == .waitingToPlayAtSpecifiedRate
        let now = player.currentTime().seconds
        if now.isFinite { position = now }
        if let length = player.currentItem?.duration.seconds, length.isFinite, length > 0 {
            duration = length
        }
    }

    private func ended() {
        if loop {
            player.seek(to: .zero)
            player.play()
        } else {
            readPlayer()
        }
    }

    /// The service sends video and audio as separate files, so they are laid
    /// side by side in one composition and played as one.
    private static func item(for playable: ResolutionPlayable) async throws -> AVPlayerItem? {
        let options: [String: Any] = [AVURLAssetHTTPUserAgentKey: playable.userAgent]
        if let separate = playable.choice as? FormatChoiceSeparate,
           let video = url(of: separate.video.link),
           let audio = url(of: separate.audio.link) {
            let composition = AVMutableComposition()
            let videoAsset = AVURLAsset(url: video, options: options)
            let audioAsset = AVURLAsset(url: audio, options: options)
            let length = try await audioAsset.load(.duration)
            let range = CMTimeRange(start: .zero, duration: length)
            for (asset, type) in [(videoAsset, AVMediaType.video), (audioAsset, AVMediaType.audio)] {
                guard let source = try await asset.loadTracks(withMediaType: type).first,
                      let target = composition.addMutableTrack(withMediaType: type, preferredTrackID: kCMPersistentTrackID_Invalid)
                else { continue }
                try target.insertTimeRange(range, of: source, at: .zero)
            }
            return AVPlayerItem(asset: composition)
        }
        if let combined = playable.choice as? FormatChoiceCombined, let link = url(of: combined.stream.link) {
            return AVPlayerItem(asset: AVURLAsset(url: link, options: options))
        }
        if let audioOnly = playable.choice as? FormatChoiceAudioOnly, let link = url(of: audioOnly.audio.link) {
            return AVPlayerItem(asset: AVURLAsset(url: link, options: options))
        }
        return nil
    }

    private static func url(of link: StreamLink) -> URL? {
        (link as? StreamLinkPlain).flatMap { URL(string: $0.url) }
    }
}

/// The moving picture of what the player has loaded.
struct VideoSurface: UIViewRepresentable {
    let player: AVPlayer
    var fill = false

    func makeUIView(context: Context) -> PictureView {
        let view = PictureView()
        view.backgroundColor = .clear
        view.picture.player = player
        view.picture.videoGravity = fill ? .resizeAspectFill : .resizeAspect
        return view
    }

    func updateUIView(_ view: PictureView, context: Context) {
        view.picture.player = player
        view.picture.videoGravity = fill ? .resizeAspectFill : .resizeAspect
    }

    final class PictureView: UIView {
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        var picture: AVPlayerLayer { layer as! AVPlayerLayer }
    }
}
