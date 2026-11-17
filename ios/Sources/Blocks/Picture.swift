import BlazixCore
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

/// Where pictures come from: one session over a picture store large enough for a long feed, kept
/// on the phone between visits. A picture at an address never changes, so the service's pictures are
/// taken from the store whenever they are in it, without asking again.
enum Pictures {
    /// Its files live in the app's caches folder, which the system may empty when the phone runs short of room.
    static let cache = URLCache(memoryCapacity: 64 * 1024 * 1024, diskCapacity: 512 * 1024 * 1024, diskPath: "pictures")

    /// Called once at launch, before anything is fetched, so the app's own fetches share the large store.
    static func setUp() {
        URLCache.shared = cache
    }

    static let session: URLSession = {
        let settings = URLSessionConfiguration.default
        settings.urlCache = cache
        settings.requestCachePolicy = .useProtocolCachePolicy
        settings.httpMaximumConnectionsPerHost = 6
        return URLSession(configuration: settings)
    }()

    /// The ask for `url`: from the store whenever it is there, for the service's picture hosts.
    static func request(_ url: URL) -> URLRequest {
        var request = URLRequest(url: url)
        if let host = url.host, lasting.contains(where: { host == $0 || host.hasSuffix("." + $0) }) {
            request.cachePolicy = .returnCacheDataElseLoad
        }
        return request
    }

    /// Hosts whose pictures never change at the same address.
    private static let lasting = ["ytimg.com", "ggpht.com", "googleusercontent.com"]
}

/// Fetches the pictures of a page of items as soon as it arrives, so a card scrolled to draws its
/// picture at once instead of only then starting to load it. Only the bytes are fetched, quietly,
/// into the picture store; each card decodes its picture from there at its own size.
@MainActor
enum PicturesAhead {
    /// Addresses already fetched ahead, so each is asked for once.
    private static var asked = Set<String>()

    static func fetch(_ items: [any Item]) {
        var started = 0
        for item in items {
            guard started < ahead else { return }
            let address: String?
            if let video = item as? ItemVideo {
                // The same address the card draws, as VideoData makes it: with large cards, the larger picture.
                let listed = video.thumbnails.first?.url ?? "https://i.ytimg.com/vi/\(video.id)/hqdefault.jpg"
                address = GridColumns.largeCards ? largerPicture("\(video.id)", listed: URL(string: listed))?.absoluteString ?? listed : listed
            } else if let playlist = item as? ItemPlaylist {
                address = playlist.thumbnails.first?.url
            } else {
                address = nil
            }
            guard let address, asked.insert(address).inserted, let url = URL(string: address), !url.isFileURL else { continue }
            started += 1
            let task = Pictures.session.dataTask(with: Pictures.request(url))
            task.priority = URLSessionTask.lowPriority
            task.resume()
        }
    }

    /// How many pictures a newly arrived page fetches ahead at most.
    private static let ahead = 24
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
    /// Where to look instead when `url` has no picture, such as a video's wide picture for its upright one.
    var fallback: URL?
    @State private var image: UIImage?

    init(url: URL?, points: CGFloat, placeholder: Color = .clear, fallback: URL? = nil) {
        self.url = url
        self.points = points
        self.placeholder = placeholder
        self.fallback = fallback
        _image = State(initialValue: url.flatMap { PictureCache.store.object(forKey: PictureCache.key($0, pixels: Self.pixels(points))) })
    }

    var body: some View {
        // The picture fills the room it is given and is cut to it. Laid over the placeholder rather than beside it,
        // a picture of another shape than its room, as a square one on an upright short's tile, can't make the room
        // grow and spill over its neighbours.
        placeholder
            .overlay {
                if let image {
                    Image(uiImage: image).resizable().scaledToFill().transition(.opacity)
                }
            }
            .clipped()
            .animation(.easeOut(duration: 0.2), value: image != nil)
            .task(id: url) { await load() }
    }

    private static func pixels(_ points: CGFloat) -> Int { Int((points * UIScreen.main.scale).rounded()) }

    private func load() async {
        guard let url else { return }
        if await load(url) { return }
        if let fallback, await load(fallback) { return }
        // A picture that couldn't come is counted for the problem report; one scrolled away before it came isn't.
        if !Task.isCancelled { PictureFailures.add() }
    }

    /// Shows the picture at `address`, from memory or the web; false when there is none there.
    private func load(_ address: URL) async -> Bool {
        let pixels = Self.pixels(points)
        let key = PictureCache.key(address, pixels: pixels)
        if let kept = PictureCache.store.object(forKey: key) {
            image = kept
            return true
        }
        let fetched: Data?
        if address.isFileURL {
            // A picture kept on the phone, as a download's, read straight from its file, with no connection.
            fetched = await Task.detached(priority: .userInitiated) { Self.readFile(address) }.value
        } else if let (data, response) = try? await Pictures.session.data(for: Pictures.request(address)),
                  ((response as? HTTPURLResponse)?.statusCode ?? 200) < 400 {
            fetched = data
        } else {
            fetched = nil
        }
        guard let data = fetched else { return false }
        let decoded = await Task.detached(priority: .userInitiated) { Self.decode(data, maxPixels: pixels) }.value
        guard let decoded, !Task.isCancelled else { return false }
        PictureCache.store.setObject(decoded, forKey: key, cost: Int(decoded.size.width * decoded.size.height * decoded.scale * decoded.scale * 4))
        image = decoded
        return true
    }

    /// The bytes of a picture kept on the phone. The app's folder moves when the app is updated, so a
    /// file not at the address it was kept under is looked for by its name among the downloads.
    nonisolated private static func readFile(_ address: URL) -> Data? {
        if let data = try? Data(contentsOf: address) { return data }
        let moved = Services.downloadsFolder.appendingPathComponent(address.lastPathComponent)
        return try? Data(contentsOf: moved)
    }

    /// Decodes straight to the size needed: the bytes are small, a full-size bitmap isn't.
    nonisolated private static func decode(_ data: Data, maxPixels: Int) -> UIImage? {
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
