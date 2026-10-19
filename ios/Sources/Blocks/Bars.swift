import SwiftUI
import UIKit

/// An icon that is a button, with room around it for a thumb, as on Android.
struct IconButton: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let label: String
    var tint: Color?
    let action: () -> Void

    init(_ glyph: Glyph, label: String, tint: Color? = nil, action: @escaping () -> Void) {
        self.glyph = glyph
        self.label = label
        self.tint = tint
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            LineIcon(glyph)
                .foregroundStyle(tint ?? colors.text)
                .frame(width: 44, height: 44)
                .contentShape(Circle())
        }
        .buttonStyle(PressStyle(pressed: 0.9))
        .accessibilityLabel(label)
    }
}

/// The top of a screen opened from another, as on Android: a way back, its title, and room for actions.
/// Screens that show it hide the system's own bar; swiping in from the left edge still goes back.
struct ScreenHeader<Actions: View>: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colors) private var colors
    let title: String
    let back: (() -> Void)?
    let actions: Actions

    init(_ title: String, back: (() -> Void)? = nil, @ViewBuilder actions: () -> Actions) {
        self.title = title
        self.back = back
        self.actions = actions()
    }

    var body: some View {
        HStack(spacing: 4) {
            IconButton(.back, label: "Back") {
                if let back { back() } else { dismiss() }
            }
            Text(title)
                .font(TextStyle.title)
                .foregroundStyle(colors.text)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
            actions
        }
        .frame(height: 56)
        .padding(.horizontal, 8)
    }
}

extension ScreenHeader where Actions == EmptyView {
    init(_ title: String, back: (() -> Void)? = nil) {
        self.init(title, back: back) { EmptyView() }
    }
}

// With the system's bar hidden for Blazix's own header, a swipe in from the left edge still goes back,
// as it does everywhere else on the iPhone.
extension UINavigationController: UIGestureRecognizerDelegate {
    override open func viewDidLoad() {
        super.viewDidLoad()
        interactivePopGestureRecognizer?.delegate = self
    }

    public func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        viewControllers.count > 1
    }
}

/// A word that is a button in a screen's header, such as Clear or Edit, in the accent, as on Android.
struct HeaderTextButton: View {
    @Environment(\.colors) private var colors
    let label: String
    let action: () -> Void

    init(_ label: String, action: @escaping () -> Void) {
        self.label = label
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            Text(label)
                .font(TextStyle.label)
                .foregroundStyle(colors.accent)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .contentShape(Capsule())
        }
        .buttonStyle(PressStyle())
    }
}

/// The top of a sheet, as on Android: its title, and a way to close it.
struct SheetHeader: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colors) private var colors
    let title: String

    init(_ title: String) {
        self.title = title
    }

    var body: some View {
        HStack(spacing: 4) {
            Text(title)
                .font(TextStyle.heading)
                .foregroundStyle(colors.text)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
            IconButton(.close, label: "Close", tint: colors.muted) { dismiss() }
        }
        .padding(.leading, 20)
        .padding(.trailing, 8)
        .padding(.top, 12)
    }
}

/// A turning ring in the accent colour, the same spinner as on Android, in place of the system's spokes.
struct Spinner: View {
    @Environment(\.colors) private var colors
    var size: CGFloat = 40
    var line: CGFloat = 3

    var body: some View {
        TimelineView(.animation) { context in
            let turn = context.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: Self.turnSeconds) / Self.turnSeconds
            Circle()
                .trim(from: 0, to: 0.72)
                .stroke(colors.accent, style: StrokeStyle(lineWidth: line, lineCap: .round))
                .rotationEffect(.degrees(turn * 360))
        }
        .frame(width: size, height: size)
        .accessibilityLabel("Loading")
    }

    private static let turnSeconds = 0.9
}

/// The round play button, or while the video loads, the same circle with the spinner turning inside it,
/// so the buttons beside it stay where they are and nothing is drawn over them.
struct PlayOrWait: View {
    let loading: Bool
    let playing: Bool
    var size: CGFloat
    let action: () -> Void

    var body: some View {
        if loading {
            Spinner(size: size * 0.5, line: 3)
                .frame(width: size, height: size)
                .background(Color.black.opacity(0.45), in: Circle())
        } else {
            RoundButton(playing ? .pause : .play, label: playing ? "Pause" : "Play", size: size, action: action)
        }
    }
}

/// A round control on the picture: a white icon on a dark circle.
struct RoundButton: View {
    let glyph: Glyph
    let label: String
    var size: CGFloat = 44
    let action: () -> Void

    init(_ glyph: Glyph, label: String, size: CGFloat = 44, action: @escaping () -> Void) {
        self.glyph = glyph
        self.label = label
        self.size = size
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            LineIcon(glyph, size: size * 0.45)
                .foregroundStyle(.white)
                .frame(width: size, height: size)
                .background(Color.black.opacity(0.45), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}
