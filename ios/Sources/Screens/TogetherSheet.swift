import BlazixCore
import SwiftUI

/// Watching together, as a sheet, as on Android: out of a room, a name and the choice to start one or join one by
/// its code; in one, its code to share, who is in it, who asks to come in, and the way out.
struct WatchTogetherSheet: View {
    @ObservedObject private var together = TogetherModel.shared
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        FitScroll {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 10) {
                    LineIcon(.person, size: 18)
                        .foregroundStyle(colors.accent)
                        .frame(width: 36, height: 36)
                        .background(colors.accent.opacity(0.15), in: Circle())
                    Text("Watch together").font(TextStyle.heading).foregroundStyle(colors.text)
                }
                let state = together.state
                if state is TogetherStateConnecting {
                    Waiting(words: "Reaching the watch-together server…", help: "After a quiet while it can take up to a minute to wake.") { Services.together.leave() }
                } else if let asking = state as? TogetherStateAsking {
                    Waiting(words: "Asking to join room \(asking.code)…", help: "The host lets you in.") { Services.together.leave() }
                } else if let room = state as? TogetherStateInRoom {
                    InRoom(room: room, asking: together.asking) { dismiss() }
                } else {
                    OutOfRoom(problem: (state as? TogetherStateEnded)?.reason)
                }
            }
            .padding(EdgeInsets(top: 24, leading: 20, bottom: 16, trailing: 20))
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }
}

private struct OutOfRoom: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var account: AccountModel
    @ObservedObject private var together = TogetherModel.shared
    @Environment(\.colors) private var colors
    let problem: String?
    @State private var name = ""
    @State private var code = ""
    @State private var filled = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Watch the same video at the same moment as friends who have Blazix. The host chooses what plays, and pauses and moves through it for everyone.")
                .font(TextStyle.body)
                .foregroundStyle(colors.muted)
            if let problem { Text(problem).font(TextStyle.caption).foregroundStyle(colors.accent) }
            TogetherField(text: $name, hint: "Your name, as others see it") { String($0.prefix(Self.nameMost)) }
            Button {
                keepName()
                Services.together.create(name: name)
            } label: {
                Text("Start a room")
                    .font(TextStyle.label)
                    .foregroundStyle(colors.onAccent)
                    .frame(maxWidth: .infinity)
                    .frame(height: 48)
                    .background(colors.accent, in: Capsule())
            }
            .buttonStyle(PressStyle())
            Text("Or join a friend's room").font(TextStyle.label).foregroundStyle(colors.muted).padding(.top, 4)
            HStack(spacing: 10) {
                TogetherField(text: $code, hint: "Room code", capitals: true) { String(TogetherRules.shared.tidyCode(typed: $0).prefix(Self.codeMost)) }
                let ready = code.count >= Self.codeLeast
                Button {
                    keepName()
                    Services.together.join(code: code, name: name)
                } label: {
                    Text("Join")
                        .font(Typeface.sans(13, weight: 600))
                        .foregroundStyle(ready ? colors.accent : colors.faint)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .disabled(!ready)
            }
        }
        .onAppear {
            guard !filled else { return }
            filled = true
            let kept = prefs.current.togetherName
            name = kept.isEmpty ? (account.account?.name ?? "") : kept
            if let preset = together.presetCode {
                code = preset
                together.presetCode = nil
            }
        }
        .onChange(of: together.presetCode) { _, preset in
            guard let preset else { return }
            code = preset
            together.presetCode = nil
        }
    }

    /// Starting or joining keeps the name for next time.
    private func keepName() {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty && trimmed != prefs.current.togetherName { prefs.update { $0.with(togetherName: trimmed) } }
    }

    private static let nameMost = 24
    private static let codeLeast = 4
    private static let codeMost = 12
}

private struct InRoom: View {
    @Environment(\.colors) private var colors
    let room: TogetherStateInRoom
    let asking: [TogetherMember]
    let onClose: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(spacing: 6) {
                Text("Room code").font(TextStyle.caption).foregroundStyle(colors.muted)
                Text(room.code)
                    .font(Typeface.display(30, weight: 700))
                    .tracking(4)
                    .foregroundStyle(colors.text)
                PrimaryButton(label: "Share the invitation") { openShareSheet(text: TogetherRules.shared.invitation(code: room.code)) }
            }
            .frame(maxWidth: .infinity)
            .padding(16)
            .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            Text(room.isHost
                ? "You choose what plays. Open any video and everyone watches it with you, at your moment."
                : "\(room.host?.name ?? "The host") chooses what plays. Your player follows theirs.")
                .font(TextStyle.body)
                .foregroundStyle(colors.muted)
            if room.isHost && !asking.isEmpty {
                Text("Asking to join").font(TextStyle.label).foregroundStyle(colors.muted)
                ForEach(asking, id: \.id) { person in
                    HStack(spacing: 8) {
                        Text(person.name).font(TextStyle.title).foregroundStyle(colors.text).frame(maxWidth: .infinity, alignment: .leading)
                        Button { Services.together.turnAway(userId: person.id) } label: {
                            Text("Not now").font(TextStyle.label).foregroundStyle(colors.muted).padding(.horizontal, 12).padding(.vertical, 8)
                        }
                        .buttonStyle(.plain)
                        PrimaryButton(label: "Let in") { Services.together.letIn(userId: person.id) }
                    }
                }
            }
            Text("In the room · \(room.members.count)").font(TextStyle.label).foregroundStyle(colors.muted)
            ForEach(room.members, id: \.id) { person in MemberRow(person: person, room: room) }
            Button {
                Services.together.leave()
                onClose()
            } label: {
                Text("Leave the room")
                    .font(Typeface.sans(13, weight: 600))
                    .foregroundStyle(colors.accent)
                    .padding(.horizontal, 4)
                    .padding(.vertical, 8)
            }
            .buttonStyle(.plain)
        }
    }
}

private struct MemberRow: View {
    @Environment(\.colors) private var colors
    let person: TogetherMember
    let room: TogetherStateInRoom
    @State private var choosing = false

    var body: some View {
        let me = person.id == room.me
        VStack(alignment: .leading, spacing: 4) {
            Button { choosing.toggle() } label: {
                HStack(spacing: 10) {
                    Text(String(person.name.prefix(1)).uppercased())
                        .font(TextStyle.label)
                        .foregroundStyle(colors.text)
                        .frame(width: 32, height: 32)
                        .background(colors.raised, in: Circle())
                    Text(person.name + (me ? " (you)" : ""))
                        .font(TextStyle.body)
                        .foregroundStyle(person.connected ? colors.text : colors.faint)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if person.id == room.hostId {
                        Text("Host").font(Typeface.sans(12, weight: 600)).foregroundStyle(colors.accent)
                    } else if !person.connected {
                        Text("Reconnecting").font(TextStyle.caption).foregroundStyle(colors.muted)
                    }
                }
                .padding(.vertical, 6)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            // Only the host, and only for someone else.
            .disabled(!room.isHost || me)
            if choosing {
                HStack(spacing: 8) {
                    Button {
                        Services.together.makeHost(userId: person.id)
                        choosing = false
                    } label: {
                        Text("Make host").font(TextStyle.label).foregroundStyle(colors.accent).padding(.horizontal, 10).padding(.vertical, 6)
                    }
                    .buttonStyle(.plain)
                    Button {
                        Services.together.remove(userId: person.id)
                        choosing = false
                    } label: {
                        Text("Remove").font(TextStyle.label).foregroundStyle(colors.muted).padding(.horizontal, 10).padding(.vertical, 6)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.leading, 42)
            }
        }
    }
}

private struct Waiting: View {
    @Environment(\.colors) private var colors
    let words: String
    let help: String
    let onCancel: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                Spinner(size: 22, line: 2)
                VStack(alignment: .leading, spacing: 2) {
                    Text(words).font(TextStyle.title).foregroundStyle(colors.text)
                    Text(help).font(TextStyle.caption).foregroundStyle(colors.muted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            Button(action: onCancel) {
                Text("Cancel").font(TextStyle.label).foregroundStyle(colors.muted).padding(.horizontal, 4).padding(.vertical, 8)
            }
            .buttonStyle(.plain)
        }
    }
}

/// One line to type in, as the app's other fields look; `tidy` shapes what is typed.
private struct TogetherField: View {
    @Environment(\.colors) private var colors
    @Binding var text: String
    let hint: String
    var capitals = false
    let tidy: (String) -> String

    var body: some View {
        TextField("", text: Binding(get: { text }, set: { text = tidy($0) }), prompt: Text(hint).foregroundStyle(colors.faint))
            .font(TextStyle.body)
            .tracking(capitals ? 2 : 0)
            .foregroundStyle(colors.text)
            .textInputAutocapitalization(capitals ? .characters : .words)
            .autocorrectionDisabled()
            .padding(.horizontal, 14)
            .frame(height: 48)
            .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
    }
}

/// A small pill on the watch page while in a room: a live dot and how many are watching, or that the host
/// chooses, opening the room's sheet on a tap.
struct TogetherPill: View {
    @ObservedObject private var together = TogetherModel.shared
    @Environment(\.colors) private var colors

    var body: some View {
        if let room = together.inRoom {
            Button { together.open() } label: {
                HStack(spacing: 8) {
                    Circle().fill(colors.accent).frame(width: 8, height: 8)
                    Text(room.isHost ? "Watching together · \(room.members.count)" : "\(room.host?.name ?? "The host") chooses what plays")
                        .font(Typeface.sans(13, weight: 600))
                        .foregroundStyle(colors.accent)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(colors.accent.opacity(0.15), in: Capsule())
            }
            .buttonStyle(PressStyle())
            .padding(.bottom, 4)
        }
    }
}
