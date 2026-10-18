import ImageIO
import SwiftUI
import UIKit

/// Pictures already decoded, by address and size, so a card scrolled away and
/// back shows at once instead of loading again. The system empties it when
/// memory runs low.
enum PictureCache {
    static let store: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 300
        cache.totalCostLimit = 96 * 1024 * 1024
        return cache
    }()

    static func key(_ url: URL, pixels: Int) -> NSString { "\(url.absoluteString)|\(pixels)" as NSString }
}

/// A picture from the web: fetched once, decoded away from the main thread at
/// no more than the size it is drawn, and kept in memory. A still placeholder
/// shows until it arrives, and a picture already in memory shows on the very
/// first frame, so scrolling back never flickers.
struct RemotePicture: View {
    let url: URL?
    /// The longer side it is drawn at, in points, so it is decoded no larger.
    let points: CGFloat
    var placeholder: Color = .clear
    @State private var image: UIImage?

    init(url: URL?, points: CGFloat, placeholder: Color = .clear) {
        self.url = url
        self.points = points
        self.placeholder = placeholder
        _image = State(initialValue: url.flatMap { PictureCache.store.object(forKey: PictureCache.key($0, pixels: Self.pixels(points))) })
    }

    var body: some View {
        ZStack {
            placeholder
            if let image {
                Image(uiImage: image).resizable().scaledToFill().transition(.opacity)
            }
        }
        .animation(.easeOut(duration: 0.2), value: image != nil)
        .task(id: url) { await load() }
    }

    private static func pixels(_ points: CGFloat) -> Int { Int((points * UIScreen.main.scale).rounded()) }

    private func load() async {
        guard let url else { return }
        let pixels = Self.pixels(points)
        let key = PictureCache.key(url, pixels: pixels)
        if let kept = PictureCache.store.object(forKey: key) {
            image = kept
            return
        }
        guard let (data, _) = try? await URLSession.shared.data(from: url) else { return }
        let decoded = await Task.detached(priority: .userInitiated) { Self.decode(data, maxPixels: pixels) }.value
        guard let decoded, !Task.isCancelled else { return }
        PictureCache.store.setObject(decoded, forKey: key, cost: Int(decoded.size.width * decoded.size.height * decoded.scale * decoded.scale * 4))
        image = decoded
    }

    /// Decodes straight to the size needed: the bytes are small, a full-size bitmap isn't.
    private static func decode(_ data: Data, maxPixels: Int) -> UIImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: max(maxPixels, 1),
        ]
        guard let picture = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: picture, scale: UIScreen.main.scale, orientation: .up)
    }
}
