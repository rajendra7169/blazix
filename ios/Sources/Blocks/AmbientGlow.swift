import BlazixCore
import ImageIO
import SwiftUI
import UIKit

/// Ambient mode, as on Android: the video's colours glow softly around the open player, as light from a
/// screen would. Three colours from the video's picture as it opens, then, while it plays, from the frame
/// at where it is every few seconds when the video has its strip of frames, each set fading into the next.
/// With motion off the glow stays as it first came.
struct AmbientGlow: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    @Environment(\.models) private var models
    let id: String
    let storyboard: Storyboard?
    /// Where the player's foot is, from the top of the glow; the glow fades out `below` past it.
    let playerBottom: CGFloat
    @State private var shown: (count: Int, colors: [Color])?

    var body: some View {
        let height = playerBottom + Self.below
        ZStack {
            if let shown {
                glow(shown.colors, height: height)
                    .id(shown.count)
                    .transition(.opacity)
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: height)
        // Fading out past the player's foot into the page's ground.
        .mask {
            LinearGradient(stops: [
                Gradient.Stop(color: .black, location: 0),
                Gradient.Stop(color: .black, location: playerBottom / max(height, 1)),
                Gradient.Stop(color: .clear, location: 1),
            ], startPoint: .top, endPoint: .bottom)
        }
        .opacity(colors.isDark ? 0.45 : 0.25)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .task(id: "\(id)|\(storyboard != nil)") { await follow() }
    }

    /// Soft pools of each colour, side by side across the player and past its sides, with no blur to draw.
    private func glow(_ tints: [Color], height: CGFloat) -> some View {
        GeometryReader { box in
            let width = box.size.width + Self.past * 2
            ZStack {
                ForEach(Array(tints.enumerated()), id: \.offset) { index, tint in
                    RadialGradient(
                        colors: [tint, tint.opacity(0.6), tint.opacity(0)],
                        center: UnitPoint(x: (CGFloat(index) + 0.5) / CGFloat(max(tints.count, 1)), y: playerBottom * 0.55 / max(height, 1)),
                        startRadius: 0,
                        endRadius: width * 0.55
                    )
                }
            }
            .frame(width: width, height: height)
            .offset(x: -Self.past)
        }
    }

    private func follow() async {
        if let picture = URL(string: "https://i.ytimg.com/vi/\(id)/mqdefault.jpg"), let found = await AmbientColours.of(picture, crop: nil) {
            show(found, fading: shown != nil)
        }
        // With motion off, the glow stays as it first came.
        guard appearance.moving(Motion.change) != nil, let storyboard else { return }
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(Self.everySeconds))
            // In the background, as the sound plays on with the phone locked, no one sees the glow: nothing is fetched for it.
            guard UIApplication.shared.applicationState == .active else { continue }
            guard let playback = models.playback, playback.id == id, playback.playing, playback.duration > 0, !Task.isCancelled else { continue }
            let frame = storyboard.frameAt(positionMs: Int64(playback.position * 1000), durationMs: Int64(playback.duration * 1000))
            guard let sheet = URL(string: frame.url) else { continue }
            let crop = CGRect(x: Int(frame.x), y: Int(frame.y), width: Int(frame.width), height: Int(frame.height))
            if let found = await AmbientColours.of(sheet, crop: crop), !Task.isCancelled { show(found, fading: true) }
        }
    }

    private func show(_ tints: [Color], fading: Bool) {
        let next = ((shown?.count ?? 0) + 1, tints)
        if fading, let animation = appearance.moving(.easeInOut(duration: 1.5)) {
            withAnimation(animation) { shown = next }
        } else {
            shown = next
        }
    }

    /// How far the glow runs past the player's sides and below it, and how often it follows the video.
    private static let past: CGFloat = 24
    static let below: CGFloat = 140
    private static let everySeconds: Double = 8
}

/// The three colours of a picture, left, middle and right, from a small copy of it.
enum AmbientColours {
    static func of(_ url: URL, crop: CGRect?) async -> [Color]? {
        guard let data = (try? await Pictures.session.data(for: Pictures.request(url)))?.0 else { return nil }
        let found = await Task.detached(priority: .utility) { sample(data, crop: crop) }.value
        return found?.map { Color(red: $0.0, green: $0.1, blue: $0.2) }
    }

    nonisolated private static func sample(_ data: Data, crop: CGRect?) -> [(Double, Double, Double)]? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let whole = CGImageSourceCreateImageAtIndex(source, 0, nil) else { return nil }
        let picture = crop.flatMap { whole.cropping(to: $0) } ?? whole
        let width = 24, height = 8
        var bytes = [UInt8](repeating: 0, count: width * height * 4)
        let drawn: Bool = bytes.withUnsafeMutableBytes { raw in
            guard let context = CGContext(
                data: raw.baseAddress, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { return false }
            context.draw(picture, in: CGRect(x: 0, y: 0, width: width, height: height))
            return true
        }
        guard drawn else { return nil }
        // Each third of the picture's width, averaged.
        return (0..<3).map { band in
            var sum = (0.0, 0.0, 0.0)
            var count = 0.0
            for y in 0..<height {
                for x in (band * width / 3)..<((band + 1) * width / 3) {
                    let at = (y * width + x) * 4
                    sum.0 += Double(bytes[at])
                    sum.1 += Double(bytes[at + 1])
                    sum.2 += Double(bytes[at + 2])
                    count += 1
                }
            }
            return (sum.0 / count / 255, sum.1 / count / 255, sum.2 / count / 255)
        }
    }
}
