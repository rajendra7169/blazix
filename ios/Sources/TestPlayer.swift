import AVFoundation
import BlazixCore

/// Plays a resolved video. The service sends video and audio as separate
/// files, so they are laid side by side in one composition and played as one.
@MainActor
final class TestPlayer {
    let player = AVPlayer()

    func play(_ playable: ResolutionPlayable) async throws {
        let options: [String: Any] = [AVURLAssetHTTPUserAgentKey: playable.userAgent]
        let item: AVPlayerItem

        if let separate = playable.choice as? FormatChoiceSeparate,
           let video = Self.url(of: separate.video.link),
           let audio = Self.url(of: separate.audio.link) {
            item = try await Self.combine(
                video: AVURLAsset(url: video, options: options),
                audio: AVURLAsset(url: audio, options: options)
            )
        } else if let combined = playable.choice as? FormatChoiceCombined,
                  let url = Self.url(of: combined.stream.link) {
            item = AVPlayerItem(asset: AVURLAsset(url: url, options: options))
        } else if let audioOnly = playable.choice as? FormatChoiceAudioOnly,
                  let url = Self.url(of: audioOnly.audio.link) {
            item = AVPlayerItem(asset: AVURLAsset(url: url, options: options))
        } else {
            return
        }

        player.replaceCurrentItem(with: item)
        player.play()
    }

    private static func url(of link: StreamLink) -> URL? {
        (link as? StreamLinkPlain).flatMap { URL(string: $0.url) }
    }

    private static func combine(video: AVURLAsset, audio: AVURLAsset) async throws -> AVPlayerItem {
        let composition = AVMutableComposition()
        let duration = try await audio.load(.duration)
        let range = CMTimeRange(start: .zero, duration: duration)

        for (asset, type) in [(video, AVMediaType.video), (audio, AVMediaType.audio)] {
            guard let source = try await asset.loadTracks(withMediaType: type).first,
                  let target = composition.addMutableTrack(withMediaType: type, preferredTrackID: kCMPersistentTrackID_Invalid)
            else { continue }
            try target.insertTimeRange(range, of: source, at: .zero)
        }
        return AVPlayerItem(asset: composition)
    }
}
