import AVFoundation
import BlazixCore
import Photos
import UIKit

/// Saves the picture the video shows now to the phone's photos, as on Android: copied from the player's own
/// output, so none of the controls over it are in it, as a PNG named after the video and the moment.
@MainActor
enum FrameSaver {
    static func save(from playback: PlaybackModel, title: String) async {
        let at = playback.position
        guard let frame = await playback.currentFrame(), let png = UIImage(cgImage: frame).pngData() else {
            return failed("there was no picture to take, as with the sound only")
        }
        let allowed = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard allowed == .authorized || allowed == .limited else { return failed("the photos weren't allowed") }
        let name = "\(title.isEmpty ? "Blazix" : title) \(durationText(Int64(at)).replacingOccurrences(of: ":", with: "."))"
        // In the Blazix album too, when the app may see the photos; adding alone can't make albums.
        let full = PHPhotoLibrary.authorizationStatus(for: .readWrite) == .authorized
        let album = full ? blazixAlbum() : nil
        do {
            try await PHPhotoLibrary.shared().performChanges {
                let options = PHAssetResourceCreationOptions()
                options.originalFilename = name + ".png"
                let made = PHAssetCreationRequest.forAsset()
                made.addResource(with: .photo, data: png, options: options)
                guard full, let placeholder = made.placeholderForCreatedAsset else { return }
                if let album, let change = PHAssetCollectionChangeRequest(for: album) {
                    change.addAssets([placeholder] as NSArray)
                } else {
                    PHAssetCollectionChangeRequest.creationRequestForAssetCollection(withTitle: albumName).addAssets([placeholder] as NSArray)
                }
            }
            Diagnostics.shared.info(area: "player", text: "a frame was saved to the photos, \(frame.width)×\(frame.height)")
            AppToast.shared.say("Frame saved to Photos")
        } catch {
            failed(error.localizedDescription)
        }
    }

    private static func failed(_ reason: String) {
        Diagnostics.shared.warn(area: "player", text: "a frame couldn't be saved: \(reason)")
        AppToast.shared.say("Couldn't save the frame")
    }

    private static func blazixAlbum() -> PHAssetCollection? {
        let albums = PHAssetCollection.fetchAssetCollections(with: .album, subtype: .any, options: nil)
        for index in 0..<albums.count where albums.object(at: index).localizedTitle == albumName {
            return albums.object(at: index)
        }
        return nil
    }

    private static let albumName = "Blazix"
}
