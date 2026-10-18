import BlazixCore
import CoreText
import SwiftUI
import UIKit

/// The colours to draw with. They come from the shared engine's palette
/// builder (core/.../look/Palette.kt), the same code the Android and desktop
/// apps use, so every platform shows exactly the same colours for the same
/// choices. Views read them with `@Environment(\.colors)`.
struct ThemeColors: Equatable {
    var ground: Color
    var surface: Color
    var raised: Color
    var line: Color
    var bar: Color
    var text: Color
    var muted: Color
    var faint: Color
    var accent: Color
    var onAccent: Color
    var good: Color
    /// Behind labels on pictures; dark in both modes.
    var scrim: Color
    var isDark: Bool
    /// How big the words are, carried with the colours so every view that draws
    /// with them is drawn again when the size changes.
    var textScale: CGFloat = 1

    /// Text on a scrim, which is always light because the scrim is always dark.
    var onScrim: Color { Color(hex: 0xF3EFE8) }

    init(_ palette: Palette) {
        ground = Color(argb: palette.ground)
        surface = Color(argb: palette.surface)
        raised = Color(argb: palette.raised)
        line = Color(argb: palette.line)
        bar = Color(argb: palette.bar)
        text = Color(argb: palette.text)
        muted = Color(argb: palette.muted)
        faint = Color(argb: palette.faint)
        accent = Color(argb: palette.accent)
        onAccent = Color(argb: palette.onAccent)
        good = Color(argb: palette.good)
        scrim = Color(argb: palette.scrim)
        isDark = palette.isDark
    }

    /// Before the saved choices are read: dark, with the ember accent.
    static let fallback = ThemeColors(Palettes.shared.build(seed: Accent.ember.argb, dark: true, pureBlack: false))
}

private struct ColorsKey: EnvironmentKey {
    static let defaultValue = ThemeColors.fallback
}

private struct AppearanceKey: EnvironmentKey {
    static let defaultValue = Appearance.Companion.shared.standard
}

extension EnvironmentValues {
    var colors: ThemeColors {
        get { self[ColorsKey.self] }
        set { self[ColorsKey.self] = newValue }
    }

    /// Every look-and-feel choice, for components with more than one style.
    var appearance: Appearance {
        get { self[AppearanceKey.self] }
        set { self[AppearanceKey.self] = newValue }
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }

    /// A colour from the engine, which hands colours over as ARGB.
    init(argb: Int32) {
        let value = UInt32(bitPattern: argb)
        self.init(
            .sRGB,
            red: Double((value >> 16) & 0xFF) / 255,
            green: Double((value >> 8) & 0xFF) / 255,
            blue: Double(value & 0xFF) / 255,
            opacity: Double((value >> 24) & 0xFF) / 255
        )
    }
}

/// Bricolage Grotesque for display, Instrument Sans for everything else. Both
/// are variable fonts, so a weight is a position on the font's weight axis.
enum Typeface {
    /// How big the words are, from the look and feel: 1 is the size the app was drawn for.
    static var scale: CGFloat = 1
    private static var made: [String: Font] = [:]

    static func display(_ size: CGFloat, weight: CGFloat = 700) -> Font {
        font("Bricolage Grotesque", size: size, weight: weight)
    }

    static func sans(_ size: CGFloat, weight: CGFloat = 400) -> Font {
        font("Instrument Sans", size: size, weight: weight)
    }

    /// The four letters 'wght' as the number the font variation dictionary expects.
    private static let weightAxis = NSNumber(value: 0x7767_6874)

    private static func font(_ family: String, size: CGFloat, weight: CGFloat) -> Font {
        let scaled = (size * scale).rounded(.toNearestOrEven)
        let key = "\(family)|\(scaled)|\(weight)"
        if let known = made[key] { return known }
        let descriptor = UIFontDescriptor(fontAttributes: [
            .family: family,
            UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String): [weightAxis: weight],
        ])
        let font = Font(UIFont(descriptor: descriptor, size: scaled))
        made[key] = font
        return font
    }
}

/// The text styles, matching the shared Kotlin theme's.
enum TextStyle {
    /// The wordmark and screen titles.
    static var display: Font { Typeface.display(28) }
    /// Section headings.
    static var heading: Font { Typeface.display(20) }
    /// Video titles and row titles.
    static var title: Font { Typeface.sans(15, weight: 600) }
    static var body: Font { Typeface.sans(14) }
    /// Channel names, view counts, small print.
    static var caption: Font { Typeface.sans(12) }
    static var label: Font { Typeface.sans(13, weight: 600) }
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
    /// A choice changing state, such as a chip filling in.
    static let change = Animation.easeOut(duration: 0.32)
    /// Each item in a list starts this much after the one before it.
    static let stagger: Double = 0.05
    /// How long colours take to glide to a new theme.
    static let recolor = Animation.timingCurve(0.2, 0.7, 0.2, 1, duration: 0.6)
}
