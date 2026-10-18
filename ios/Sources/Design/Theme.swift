import CoreText
import SwiftUI
import UIKit

/// Blazix's colours. The same values live in the shared Kotlin theme
/// (ui/src/commonMain/kotlin/com/blazify/video/ui/theme/Theme.kt), so every
/// platform looks the same; change them together.
enum Palette {
    /// The screen behind everything.
    static let ground = Color(hex: 0x0A0A0B)
    /// Cards and fields.
    static let surface = Color(hex: 0x161618)
    /// Things that sit on a card: chips, the mini player.
    static let raised = Color(hex: 0x1E1E21)
    static let line = Color(hex: 0x2A2A2E)
    static let text = Color(hex: 0xF3EFE8)
    /// Secondary text. Still 7:1 against the ground.
    static let muted = Color(hex: 0xA39E96)
    static let faint = Color(hex: 0x7C7770)
    /// The one accent: ember.
    static let accent = Color(hex: 0xFF8A3D)
    /// Text and icons placed on the accent.
    static let onAccent = Color(hex: 0x1A0E05)
    static let good = Color(hex: 0x4CC38A)
}

extension Color {
    init(hex: UInt32) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }
}

/// Bricolage Grotesque for display, Instrument Sans for everything else. Both
/// are variable fonts, so a weight is a position on the font's weight axis.
enum Typeface {
    static func display(_ size: CGFloat, weight: CGFloat = 700) -> Font {
        font("Bricolage Grotesque", size: size, weight: weight)
    }

    static func sans(_ size: CGFloat, weight: CGFloat = 400) -> Font {
        font("Instrument Sans", size: size, weight: weight)
    }

    /// The four letters 'wght' as the number the font variation dictionary expects.
    private static let weightAxis = NSNumber(value: 0x7767_6874)

    private static func font(_ family: String, size: CGFloat, weight: CGFloat) -> Font {
        let descriptor = UIFontDescriptor(fontAttributes: [
            .family: family,
            UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String): [weightAxis: weight],
        ])
        return Font(UIFont(descriptor: descriptor, size: size))
    }
}

/// The text styles, matching the shared Kotlin theme's.
enum TextStyle {
    /// The wordmark and screen titles.
    static let display = Typeface.display(28)
    /// Section headings.
    static let heading = Typeface.display(20)
    /// Video titles and row titles.
    static let title = Typeface.sans(15, weight: 600)
    static let body = Typeface.sans(14)
    /// Channel names, view counts, small print.
    static let caption = Typeface.sans(12)
    static let label = Typeface.sans(13, weight: 600)
}

enum Corners {
    static let card: CGFloat = 18
    static let thumbnail: CGFloat = 16
    static let small: CGFloat = 12
}

/// How things move: short, eased, and the same everywhere.
enum Motion {
    /// Settles quickly without bouncing, for things arriving on screen.
    static let enter = Animation.timingCurve(0.2, 0.7, 0.2, 1, duration: 0.55)
    static let quick = Animation.easeOut(duration: 0.16)
    /// Each item in a list starts this much after the one before it.
    static let stagger: Double = 0.05
}
