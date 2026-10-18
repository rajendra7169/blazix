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
                .animation(.easeOut(duration: 0.32), value: selected)
        }
        .buttonStyle(PressStyle())
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }
}

/// The main action on a screen: an accent pill.
struct PrimaryButton: View {
    @Environment(\.colors) private var colors
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(label)
                .font(TextStyle.label)
                .foregroundStyle(colors.onAccent)
                .padding(.horizontal, 18)
                .frame(height: 44)
                .background(colors.accent, in: Capsule())
        }
        .buttonStyle(PressStyle())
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
            withAnimation(appearance.motion == MotionLevel.off ? nil : .timingCurve(0.2, 0.7, 0.2, 1, duration: 0.25)) {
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

    var body: some View {
        Toggle(isOn: $isOn) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                if let help { Text(help).font(TextStyle.caption).foregroundStyle(colors.muted) }
            }
        }
        .toggleStyle(EmberToggleStyle())
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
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
