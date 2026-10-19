import BlazixCore
import ImageIO
import SwiftUI
import UIKit

/// The colour each picture's card takes, by address, once worked out from a small copy of the picture;
/// a stored nil is a picture with no colour worth using.
@MainActor
enum CardSeeds {
    private static var known: [String: Int32?] = [:]

    /// The seed already worked out for `url`, if it has been: `.some(nil)` for a picture with none.
    static func cached(_ url: URL) -> Int32?? { known[url.absoluteString] }

    /// The card's colours for a seed, worked out once for each seed and light or dark, not each time a card is drawn.
    static func tints(seed: Int32?, dark: Bool) -> CardTints {
        let key = "\(seed.map(String.init) ?? "none")|\(dark)"
        if let made = tinted[key] { return made }
        let made = Palettes.shared.cardTints(seed: seed.map { KotlinInt(value: $0) }, dark: dark)
        tinted[key] = made
        return made
    }

    private static var tinted: [String: CardTints] = [:]

    /// Works out the seed for `url` the first time it is asked for; nil when the picture can't be read now.
    static func seed(for url: URL) async -> Int32?? {
        if let found = known[url.absoluteString] { return found }
        let fetched: Data?
        if url.isFileURL {
            fetched = await Task.detached(priority: .utility) { try? Data(contentsOf: url) }.value
        } else {
            // From the picture store the card's own picture comes through, so it is fetched once.
            fetched = (try? await Pictures.session.data(for: Pictures.request(url)))?.0
        }
        guard let data = fetched else { return nil }
        let seed = await Task.detached(priority: .utility) { Self.seed(of: data) }.value
        known.updateValue(seed, forKey: url.absoluteString)
        return .some(seed)
    }

    /// The picture's leading colour, from its pixels at 32×18, the same way Android works it out.
    nonisolated private static func seed(of data: Data) -> Int32? {
        guard let pixels = pixels(of: data) else { return nil }
        let array = KotlinIntArray(size: Int32(pixels.count))
        for (index, pixel) in pixels.enumerated() { array.set(index: Int32(index), value: pixel) }
        return Palettes.shared.seedFrom(pixels: array)?.int32Value
    }

    /// The picture drawn small, as ARGB colours.
    nonisolated private static func pixels(of data: Data) -> [Int32]? {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceThumbnailMaxPixelSize: sampleWidth * 2,
        ]
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let picture = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
        else { return nil }
        var bytes = [UInt8](repeating: 0, count: sampleWidth * sampleHeight * 4)
        let drawn: Bool = bytes.withUnsafeMutableBytes { raw in
            guard let context = CGContext(
                data: raw.baseAddress, width: sampleWidth, height: sampleHeight, bitsPerComponent: 8, bytesPerRow: sampleWidth * 4,
                space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { return false }
            context.draw(picture, in: CGRect(x: 0, y: 0, width: sampleWidth, height: sampleHeight))
            return true
        }
        guard drawn else { return nil }
        return (0..<(sampleWidth * sampleHeight)).map { index in
            let at = index * 4
            let argb = UInt32(bytes[at + 3]) << 24 | UInt32(bytes[at]) << 16 | UInt32(bytes[at + 1]) << 8 | UInt32(bytes[at + 2])
            return Int32(bitPattern: argb)
        }
    }

    nonisolated private static let sampleWidth = 32
    nonisolated private static let sampleHeight = 18
}

/// A playlist or mix in a feed, as the service's app shows it: set in from the edges, with two layers
/// stacked above its picture, each narrower than the one in front, and its picture, count and words
/// on a card tinted with the picture's own colour.
struct PlaylistCard: View {
    @Environment(\.colors) private var colors
    let playlist: ItemPlaylist
    let action: () -> Void
    /// The picture's seed once worked out: nil until then, `.some(nil)` for a picture with no colour.
    @State private var seed: Int32??
    @State private var menu = false

    var body: some View {
        let url = playlist.thumbnails.first.flatMap { URL(string: $0.url) }
        let tints = CardSeeds.tints(seed: seed ?? nil, dark: colors.isDark)
        let ink = colors.isDark ? Color.white : colors.text
        Button(action: action) {
            VStack(spacing: 0) {
                // Each layer narrower than the one in front, by a share of the card's width, with nothing measured.
                VStack(spacing: Self.layerGap) {
                    layer(Color(argb: tints.back)).scaleEffect(x: Self.backWidth, y: 1)
                    layer(Color(argb: tints.front)).scaleEffect(x: Self.frontWidth, y: 1)
                }
                .frame(maxWidth: .infinity)
                .frame(height: Self.layer * 2 + Self.layerGap)
                Spacer().frame(height: Self.layerGap)
                VStack(spacing: 0) {
                    Thumbnail(url: url, radius: Self.cardCorner)
                        .aspectRatio(16 / 9, contentMode: .fit)
                        .overlay(alignment: .bottomTrailing) { badge.padding(10) }
                    HStack(alignment: .top, spacing: 0) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(playlist.title).font(Typeface.sans(14 * 1.08, weight: 600)).foregroundStyle(ink).lineLimit(2)
                            Text(playlist.channelName ?? (isMix ? "Mix" : "Playlist"))
                                .font(TextStyle.caption)
                                .foregroundStyle(ink.opacity(0.7))
                                .lineLimit(2)
                        }
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        // Its own tap goes first, so the card doesn't open too.
                        MenuDots(open: $menu, tint: ink)
                    }
                    .padding(EdgeInsets(top: 12, leading: 14, bottom: 16, trailing: 0))
                }
                .background(Color(argb: tints.card), in: RoundedRectangle(cornerRadius: Self.cardCorner, style: .continuous))
                .clipShape(RoundedRectangle(cornerRadius: Self.cardCorner, style: .continuous))
            }
            .animation(.easeOut(duration: 0.3), value: seed == nil)
        }
        .buttonStyle(PressStyle(pressed: 0.98))
        .task(id: url) {
            guard let url else { return }
            if let known = CardSeeds.cached(url) {
                seed = known
                return
            }
            if let found = await CardSeeds.seed(for: url), !Task.isCancelled { seed = found }
        }
        .sheet(isPresented: $menu) { PlaylistMenu(playlist: playlist) }
    }

    /// Whether it is one of the service's mixes, made for a video or a person, rather than someone's playlist.
    private var isMix: Bool { playlist.id.hasPrefix("RD") }

    /// One of the layers behind the card: a strip in its colour, rounded at the top.
    private func layer(_ color: Color) -> some View {
        color
            .frame(height: Self.layer)
            .clipShape(UnevenRoundedRectangle(topLeadingRadius: 12, topTrailingRadius: 12))
    }

    /// "Mix" with its sound-waves mark for a mix; otherwise how many videos, with a list mark.
    @ViewBuilder private var badge: some View {
        if let words = isMix ? "Mix" : playlist.sizeText {
            HStack(spacing: 5) {
                LineIcon(isMix ? .mix : .queue, size: 15)
                Text(words).font(Typeface.sans(13, weight: 600))
            }
            .foregroundStyle(colors.onScrim)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(colors.scrim, in: RoundedRectangle(cornerRadius: 6))
        }
    }

    private static let cardCorner: CGFloat = 16
    private static let layer: CGFloat = 6
    private static let layerGap: CGFloat = 2
    private static let backWidth: CGFloat = 0.87
    private static let frontWidth: CGFloat = 0.945
}

/// More for a playlist in a feed: keeping it in the library, and sharing it.
private struct PlaylistMenu: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let playlist: ItemPlaylist

    var body: some View {
        let kept = library.state.isSaved(playlistId: playlist.id)
        VStack(alignment: .leading, spacing: 0) {
            Text(playlist.title).font(TextStyle.title).foregroundStyle(colors.text).lineLimit(2)
                .padding(.horizontal, 20)
                .padding(.vertical, 6)
            row(kept ? .saveFilled : .save, kept ? "Remove from your library" : "Save to your library") {
                library.store.togglePlaylist(playlist: SavedPlaylist.Companion.shared.from(playlist: playlist))
                dismiss()
            }
            row(.share, "Share") {
                dismiss()
                openShareSheet(for: "https://youtube.com/playlist?list=\(playlist.id)")
            }
        }
        .padding(.top, 24)
        .padding(.bottom, 12)
        .fitsSheet(colors.surface)
    }

    private func row(_ glyph: Glyph, _ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                LineIcon(glyph, size: 20).foregroundStyle(colors.text)
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
