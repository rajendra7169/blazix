import BlazixCore
import SwiftUI

/// One caption line in the person's caption style: its size, its letters and their colour, the box behind
/// them and how their edges stand out from the picture, as on Android.
struct CaptionText: View {
    @Environment(\.appearance) private var appearance
    let text: String
    let fullscreen: Bool

    var body: some View {
        let style = appearance.captionStyle
        let size = (fullscreen ? 15 : 13) * CGFloat(appearance.captionSize.factor)
        // Faint words and their edge are made see-through together, as one picture, so a word never shows
        // its own edge through itself.
        Edged(words: Self.words(text, style: style, size: size), style: style, step: CGFloat(appearance.captionSize.factor))
            .multilineTextAlignment(.center)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .compositingGroup()
            .opacity(Double(style.textAlpha))
            .background {
                if style.hasBox {
                    RoundedRectangle(cornerRadius: 6).fill(Color(argb: style.backgroundArgb))
                }
            }
    }

    /// The words in their letters; in small capitals, the small letters as capitals a little smaller.
    private static func words(_ text: String, style: CaptionStyle, size: CGFloat) -> Text {
        var shown = AttributedString()
        for run in style.runs(text: text) {
            var part = AttributedString(run.text)
            part.font = font(style.font, size: size * CGFloat(run.scale))
            shown.append(part)
        }
        return Text(shown)
    }

    /// The letters for `font` at `size`, grown or shrunk with the app's text like everything else.
    private static func font(_ font: CaptionFont, size: CGFloat) -> Font {
        let scaled = (size * Typeface.scale).rounded(.toNearestOrEven)
        switch font {
        case CaptionFont.serif: return .system(size: scaled, weight: .semibold, design: .serif)
        case CaptionFont.mono: return .system(size: scaled, weight: .semibold, design: .monospaced)
        // The iPhone's own chalkboard letters, its nearest to the casual ones Android has.
        case CaptionFont.casual: return .custom("ChalkboardSE-Bold", fixedSize: scaled)
        default: return Typeface.sans(size, weight: 600)
        }
    }
}

/// The words drawn with their edge. Where an edge needs more than one shadow, the same words are drawn more
/// than once, one exactly over the other: an outline around the letters, or the lit side under the shaded one.
private struct Edged: View {
    let words: Text
    let style: CaptionStyle
    /// One step of the edge, in points: wider for bigger captions.
    let step: CGFloat

    var body: some View {
        let edge = Color(argb: style.edgeArgb)
        let colored = words.foregroundStyle(Color(argb: style.color.argb))
        switch style.edge {
        case CaptionEdge.shadow:
            colored.shadow(color: edge, radius: 3, x: 0, y: 1)
        case CaptionEdge.outline:
            ZStack {
                ForEach(0..<8, id: \.self) { turn in
                    let angle = Double(turn) * .pi / 4
                    words
                        .foregroundStyle(edge)
                        .offset(x: CGFloat(cos(angle)) * step * 1.5, y: CGFloat(sin(angle)) * step * 1.5)
                }
                colored
            }
        case CaptionEdge.raised, CaptionEdge.depressed:
            // Raised letters are lit from above, so their light side is up and their shade down; pressed-in ones the other way.
            let up: CGFloat = style.edge == CaptionEdge.raised ? -step : step
            ZStack {
                colored.shadow(color: Color(argb: style.highlightArgb), radius: step / 2, x: up, y: up)
                colored.shadow(color: edge, radius: step / 2, x: -up, y: -up)
            }
        default:
            colored
        }
    }
}
