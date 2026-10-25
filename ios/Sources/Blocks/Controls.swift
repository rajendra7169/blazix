import BlazixCore
import SwiftUI

/// A filter or choice. The chosen chip fills in, softly.
struct Chip: View {
    @Environment(\.colors) private var colors
    let label: String
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(label)
                .font(TextStyle.label)
                .foregroundStyle(selected ? colors.ground : colors.text)
                .padding(.horizontal, 16)
                .frame(height: 40)
                .background(selected ? colors.text : colors.surface, in: Capsule())
                .overlay(Capsule().stroke(selected ? colors.text : colors.line, lineWidth: 1))
                .animates(Motion.change, value: selected)
        }
        .buttonStyle(PressStyle())
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }
}

/// The main action on a screen: an accent pill.
struct PrimaryButton: View {
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) { PillLabel(label) }
            .buttonStyle(PressStyle())
    }
}

/// What a primary button looks like, for links that lead somewhere too.
struct PillLabel: View {
    @Environment(\.colors) private var colors
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .font(TextStyle.label)
            .foregroundStyle(colors.onAccent)
            .padding(.horizontal, 18)
            .frame(height: 44)
            .background(colors.accent, in: Capsule())
    }
}

/// An on/off switch whose knob glides across and whose track warms to the accent.
struct EmberToggleStyle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        EmberToggle(configuration: configuration)
    }
}

/// A style cannot read the environment itself, so it hands over to this view.
private struct EmberToggle: View {
    @Environment(\.colors) private var colors
    @Environment(\.appearance) private var appearance
    let configuration: ToggleStyleConfiguration

    var body: some View {
        Button {
            withAnimation(appearance.moving(.timingCurve(0.2, 0.7, 0.2, 1, duration: 0.25))) {
                configuration.isOn.toggle()
            }
        } label: {
            HStack(spacing: 12) {
                configuration.label
                Spacer(minLength: 0)
                Capsule()
                    .fill(configuration.isOn ? colors.accent : colors.line)
                    .frame(width: 44, height: 26)
                    .overlay(alignment: configuration.isOn ? .trailing : .leading) {
                        Circle()
                            .fill(configuration.isOn ? colors.onAccent : colors.muted)
                            .frame(width: 20, height: 20)
                            .padding(3)
                    }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(.isButton)
        .accessibilityValue(configuration.isOn ? "On" : "Off")
    }
}

/// A setting: what it is, what it does, and its switch. The whole row is the target.
struct ToggleRow: View {
    @Environment(\.colors) private var colors
    let title: String
    let help: String?
    @Binding var isOn: Bool
    var glyph: Glyph?

    var body: some View {
        Toggle(isOn: $isOn) {
            HStack(spacing: 12) {
                if let glyph { SettingIcon(glyph: glyph) }
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                    if let help { Text(help).font(TextStyle.caption).foregroundStyle(colors.muted) }
                }
            }
        }
        .toggleStyle(EmberToggleStyle())
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
    }
}

/// A setting's icon: the accent on a soft round patch, the same for every row.
struct SettingIcon: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph

    var body: some View {
        LineIcon(glyph, size: 20)
            .foregroundStyle(colors.accent)
            .frame(width: 36, height: 36)
            .background(colors.accent.opacity(0.14), in: Circle())
    }
}

/// A section's heading, with an optional link on the right such as "See all".
struct SectionHeader: View {
    @Environment(\.colors) private var colors
    let title: String
    var action: String?
    var onAction: () -> Void = {}

    var body: some View {
        HStack(alignment: .lastTextBaseline) {
            Text(title).font(TextStyle.heading).foregroundStyle(colors.text)
            Spacer()
            if let action {
                Button(action: onAction) { Text(action).font(TextStyle.caption).foregroundStyle(colors.muted) }
            }
        }
    }
}

/// A round colour to pick, ringed and ticked when chosen. `edged` gives it a fine line, so black or white
/// still shows on any background.
struct Swatch: View {
    @Environment(\.colors) private var colors
    let color: Color
    let selected: Bool
    let label: String
    var edged = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Circle()
                .fill(color)
                .overlay(Circle().strokeBorder(colors.line, lineWidth: edged ? 1 : 0))
                .padding(selected ? 5 : 2)
                .overlay(Circle().strokeBorder(colors.text, lineWidth: selected ? 3 : 0))
                .frame(width: 48, height: 48)
                .animates(Motion.change, value: selected)
        }
        .buttonStyle(PressStyle(pressed: 0.9))
        .accessibilityLabel(label)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }
}

/// One option among several, with a line saying what it does. The chosen one
/// gets an accent edge; the whole card is the target.
struct ChoiceCard: View {
    @Environment(\.colors) private var colors
    let title: String
    let help: String?
    let selected: Bool
    let action: () -> Void

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Corners.card, style: .continuous)
        Button(action: action) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                if let help { Text(help).font(TextStyle.caption).foregroundStyle(colors.muted) }
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(colors.surface, in: shape)
            .overlay(shape.strokeBorder(selected ? colors.accent : colors.line, lineWidth: selected ? 2 : 1))
            .contentShape(shape)
            .animates(Motion.change, value: selected)
        }
        .buttonStyle(PressStyle(pressed: 0.98))
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }
}

/// One option for a stack of choice cards.
struct Choice<Value: Hashable>: Identifiable {
    let value: Value
    let title: String
    let help: String?
    var id: Value { value }
}

/// Choice cards stacked, where exactly one is chosen.
struct ChoiceCards<Value: Hashable>: View {
    let options: [Choice<Value>]
    let selected: Value
    let onSelect: (Value) -> Void

    var body: some View {
        VStack(spacing: 12) {
            ForEach(options) { option in
                ChoiceCard(title: option.title, help: option.help, selected: option.value == selected) {
                    onSelect(option.value)
                }
            }
        }
    }
}

/// A row of chips where exactly one is chosen, such as System, Light and Dark.
struct Segments<Option: Hashable>: View {
    let options: [Option]
    let selected: Option
    let label: (Option) -> String
    let onSelect: (Option) -> Void

    var body: some View {
        HStack(spacing: 8) {
            ForEach(options, id: \.self) { option in
                Chip(label: label(option), selected: option == selected) { onSelect(option) }
            }
        }
    }
}

/// Views set out in lines, as many to a line as fit, each new line starting under the first.
struct FlowRows: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var line: CGFloat = 0
        var widest: CGFloat = 0
        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x > 0, x + size.width > width {
                y += line + spacing
                x = 0
                line = 0
            }
            x += size.width + spacing
            line = max(line, size.height)
            widest = max(widest, x - spacing)
        }
        return CGSize(width: proposal.width ?? widest, height: subviews.isEmpty ? 0 : y + line)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        var y = bounds.minY
        var line: CGFloat = 0
        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x > bounds.minX, x + size.width > bounds.maxX {
                y += line + spacing
                x = bounds.minX
                line = 0
            }
            view.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            line = max(line, size.height)
        }
    }
}
