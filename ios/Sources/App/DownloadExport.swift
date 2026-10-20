import AVFoundation
import BlazixCore
import Photos
import UIKit

/// Save to phone, as on Android: a copy of a finished download kept outside the app, to play or send anywhere,
/// while the download itself stays. A video's picture and sound are joined into one MP4 without being encoded
/// again and go to Photos, in the Blazix album; a sound-only download goes to the share sheet, for Files, as
/// Photos takes no sound alone.
@MainActor
enum DownloadExport {
    struct Failed: LocalizedError {
        let reason: String
        var errorDescription: String? { reason }
    }

    static func save(_ item: DownloadItem, downloads: Downloads) async {
        let id = item.id
        guard let local = downloads.local(id: id) else { return failed(id, "its files aren't on the phone") }
        let name = fileName(item.title)
        let package = local.audioFile.hasSuffix(".movpkg")
        // Sound only: handed to the share sheet as it is, under the video's name.
        if local.videoFile == nil && !package {
            do {
                let copy = try freshFolder().appendingPathComponent(name + "." + (URL(fileURLWithPath: local.audioFile).pathExtension.isEmpty ? "m4a" : URL(fileURLWithPath: local.audioFile).pathExtension))
                try FileManager.default.copyItem(at: URL(fileURLWithPath: local.audioFile), to: copy)
                Diagnostics.shared.info(area: "downloads", text: "\(id): its sound was handed to the share sheet, to keep in Files")
                openShareSheet(file: copy)
            } catch {
                failed(id, error.localizedDescription)
            }
            return
        }
        AppToast.shared.say("Saving a copy to your phone…")
        do {
            let asset: AVAsset
            if package {
                // A stream package, kept whole by the iPhone's own downloader.
                asset = AVURLAsset(url: URL(fileURLWithPath: local.audioFile))
            } else if let video = local.videoFile {
                asset = try await joined(video: AVURLAsset(url: URL(fileURLWithPath: video)), audio: AVURLAsset(url: URL(fileURLWithPath: local.audioFile)))
            } else {
                throw Failed(reason: "it has no picture")
            }
            let out = try freshFolder().appendingPathComponent(name + ".mp4")
            try await export(asset, to: out)
            try await BlazixPhotos.add(.video, named: name + ".mp4") { made, options in made.addResource(with: .video, fileURL: out, options: options) }
            try? FileManager.default.removeItem(at: out)
            Diagnostics.shared.info(area: "downloads", text: "\(id): a copy was saved to the phone as MP4")
            AppToast.shared.say("Saved to Photos")
        } catch {
            failed(id, error.localizedDescription)
        }
    }

    /// The picture's track and the sound's in one, as they play, nothing encoded again.
    private static func joined(video: AVURLAsset, audio: AVURLAsset) async throws -> AVMutableComposition {
        let composition = AVMutableComposition()
        async let pictureTracks = video.loadTracks(withMediaType: .video)
        async let soundTracks = audio.loadTracks(withMediaType: .audio)
        guard let picture = try await pictureTracks.first else { throw Failed(reason: "its picture couldn't be read") }
        let sound = try await soundTracks.first
        async let pictureLength = video.load(.duration)
        async let soundLength = audio.load(.duration)
        let both = try await [pictureLength, soundLength].filter { $0.isNumeric && $0.seconds > 0 }
        let range = CMTimeRange(start: .zero, duration: both.min(by: { $0.seconds < $1.seconds }) ?? .zero)
        for (source, type) in [(Optional(picture), AVMediaType.video), (sound, AVMediaType.audio)] {
            guard let source, let target = composition.addMutableTrack(withMediaType: type, preferredTrackID: kCMPersistentTrackID_Invalid) else { continue }
            try target.insertTimeRange(range, of: source, at: .zero)
        }
        return composition
    }

    /// Writes `asset` into an MP4 as it is. A VP9 picture can't go into one Photos takes, so that fails here.
    private static func export(_ asset: AVAsset, to out: URL) async throws {
        guard let session = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetPassthrough) else {
            throw Failed(reason: "the phone can't copy it as it is")
        }
        session.shouldOptimizeForNetworkUse = true
        if #available(iOS 18.0, *) {
            try await session.export(to: out, as: .mp4)
        } else {
            guard session.supportedFileTypes.contains(.mp4) else { throw Failed(reason: "its picture or sound can't go into an MP4") }
            session.outputURL = out
            session.outputFileType = .mp4
            await session.export()
            if session.status != .completed {
                throw session.error ?? Failed(reason: "the copy stopped before it was done")
            }
        }
    }

    /// A folder of its own for the copies, emptied each time, so none is left behind for long.
    private static func freshFolder() throws -> URL {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("Save to phone", isDirectory: true)
        try? FileManager.default.removeItem(at: folder)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return folder
    }

    /// The video's title as a file's name, without what file names can't hold.
    private static func fileName(_ title: String) -> String {
        let kept = title.components(separatedBy: CharacterSet(charactersIn: "/\\:?%*|\"<>")).joined(separator: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return kept.isEmpty ? "Blazix video" : String(kept.prefix(120))
    }

    private static func failed(_ id: String, _ reason: String) {
        Diagnostics.shared.warn(area: "downloads", text: "\(id): a copy couldn't be saved to the phone: \(reason)")
        AppToast.shared.say("Couldn't save a copy of this download")
    }
}
