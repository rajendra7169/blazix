import AVKit
import BlazixCore
import SwiftUI

/// The cast button: opens the list of TVs and speakers, lit while one plays.
struct CastButton: View {
    @ObservedObject private var cast = CastModel.shared
    @Environment(\.colors) private var colors
    let tint: Color
    var size: CGFloat = 22

    var body: some View {
        let on = cast.live != nil
        Button { cast.choose() } label: {
            LineIcon(.cast, size: size)
                .foregroundStyle(on ? colors.accent : tint)
                .frame(width: 44, height: 44)
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(on ? "Casting" : "Cast")
    }
}

/// What the video's place shows while it plays on a TV or speaker: its picture, dimmed, and where it plays.
struct PlayingThere: View {
    @Environment(\.colors) private var colors
    let tv: CastConnection
    let id: String?
    /// In the mini player there is room only for the icon.
    var small = false

    var body: some View {
        ZStack {
            Color.black
            if let id {
                Thumbnail(url: URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"), radius: 0)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .clipped()
            }
            Color.black.opacity(0.62)
            VStack(spacing: 8) {
                LineIcon(tv.target.speaker ? .speaker : .cast, size: small ? 22 : 34).foregroundStyle(colors.accent)
                if !small {
                    Text(words)
                        .font(TextStyle.label)
                        .foregroundStyle(.white)
                        .multilineTextAlignment(.center)
                }
            }
            .padding(16)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(words)
    }

    private var words: String {
        switch tv.link {
        case CastLink.connecting: "Connecting to \(tv.target.name)…"
        case CastLink.reconnecting: "Reconnecting to \(tv.target.name)…"
        default: "Playing on \(tv.target.name)"
        }
    }
}

/// Where videos play: the TVs and speakers on this Wi-Fi and the TVs linked by their code, to
/// pick from; or, while one plays, its name, its loudness and Stop casting. Any TV with YouTube can
/// be linked by the code it shows, wherever it is.
struct CastSheet: View {
    @ObservedObject private var cast = CastModel.shared
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @State private var linking = false
    /// The loudness the slider shows, which follows the TV's except while a finger moves it.
    @State private var level: Double = 100
    @State private var sliding = false
    /// Each look around the Wi-Fi, and whether it has gone on long enough to say nothing answered; a TV that
    /// answers later still shows.
    @State private var round = 0
    @State private var gaveUp = false

    var body: some View {
        FitScroll {
            VStack(alignment: .leading, spacing: 6) {
                if let up = cast.live {
                    connected(up)
                } else {
                    choosing
                }
            }
            .padding(.horizontal, 20)
            .padding(.top, 24)
            .padding(.bottom, 24)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .task { try? await cast.casting.checkLinked() }
        .task(id: round) {
            gaveUp = false
            if round > 0 { cast.lookAgain() }
            try? await Task.sleep(nanoseconds: 9_000_000_000)
            if !Task.isCancelled { gaveUp = true }
        }
        .fullScreenCover(isPresented: $linking) {
            TvCodeDialog(casting: cast.casting, onLinked: { id in
                quietly { linking = false }
                cast.casting.connect(id: id)
            }, onCancel: { quietly { linking = false } })
            .presentationBackground(.clear)
        }
    }

    // MARK: Playing there

    @ViewBuilder private func connected(_ up: CastConnection) -> some View {
        HStack(spacing: 12) {
            LineIcon(up.target.speaker ? .speaker : .tv, size: 28).foregroundStyle(colors.accent)
            VStack(alignment: .leading, spacing: 2) {
                Text(up.target.name).font(TextStyle.heading).foregroundStyle(colors.text).lineLimit(1)
                Text(status(up)).font(TextStyle.caption).foregroundStyle(colors.muted)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if up.link != CastLink.connected { LogoLoader(size: 20) }
        }
        if let problem = up.problem {
            Text(problem).font(TextStyle.caption).foregroundStyle(colors.muted)
        }
        HStack(spacing: 12) {
            Button { cast.casting.setMuted(muted: !up.state.muted) } label: {
                LineIcon(.volume, size: 22)
                    .foregroundStyle(colors.muted)
                    .frame(width: 36, height: 36)
                    .contentShape(Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(up.state.muted ? "Sound on" : "Sound off")
            Slider(
                value: Binding(get: { up.state.muted ? 0 : level }, set: { level = $0 }),
                in: 0...100,
                onEditingChanged: { editing in
                    sliding = editing
                    // Set once the finger lets go, so the TV isn't sent every step on the way.
                    if !editing { cast.casting.setVolume(level: Int32(level)) }
                }
            )
            .tint(colors.accent)
            .accessibilityLabel("Loudness")
        }
        .padding(.top, 12)
        .onChange(of: Int(up.state.volume), initial: true) { _, now in
            if !sliding { level = Double(now) }
        }
        Button {
            cast.casting.disconnect(stopPlaying: true)
            dismiss()
        } label: {
            Text("Stop casting")
                .font(Typeface.sans(14, weight: 700))
                .foregroundStyle(colors.text)
                .frame(maxWidth: .infinity)
                .frame(height: 46)
                .overlay(RoundedRectangle(cornerRadius: 28, style: .continuous).stroke(colors.accent, lineWidth: 2))
                .contentShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
        }
        .buttonStyle(PressStyle())
        .padding(.top, 12)
    }

    private func status(_ up: CastConnection) -> String {
        switch up.link {
        case CastLink.connecting: "Connecting…"
        case CastLink.reconnecting: "Reconnecting…"
        default: up.state.videoId == nil ? "Connected" : "Playing here"
        }
    }

    // MARK: Picking one

    @ViewBuilder private var choosing: some View {
        HStack(spacing: 12) {
            LineIcon(.cast, size: 26).foregroundStyle(colors.accent)
            Text("Play on a TV or speaker").font(TextStyle.heading).foregroundStyle(colors.text)
        }
        .padding(.bottom, 8)
        if let problem = cast.connection?.problem {
            Text(problem).font(TextStyle.caption).foregroundStyle(colors.accent).padding(.bottom, 6)
        }
        if cast.targets.isEmpty && !gaveUp {
            HStack(spacing: 12) {
                LogoLoader(size: 20)
                Text("Looking for TVs and speakers on this Wi-Fi…").font(TextStyle.body).foregroundStyle(colors.muted)
            }
            .padding(.vertical, 10)
        } else if cast.targets.isEmpty {
            nothingFound
        }
        ForEach(cast.targets, id: \.id) { target in targetRow(target) }
        actionRow(.plus, "Link with TV code", "For a TV with YouTube anywhere, even on another network") {
            quietly { linking = true }
        }
        // The system's own choice of where the sound and picture play: AirPlay, Bluetooth and this phone.
        actionLabel(.volume, "AirPlay, Bluetooth and this phone", nil)
            .overlay { RoutePicker() }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("AirPlay, Bluetooth and this phone")
            .accessibilityAddTraits(.isButton)
        Text("TVs and speakers show up when they're on the same Wi-Fi as this phone. To link a TV by its code, open YouTube on the TV, then Settings, then Link with TV code.")
            .font(TextStyle.caption)
            .foregroundStyle(colors.faint)
            .padding(.top, 10)
    }

    /// Said once the look has gone on a while with no answer, with the usual reasons and a way to look again.
    private var nothingFound: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("No TV or speaker found").font(TextStyle.title).foregroundStyle(colors.text)
            Text("Check that it's switched on and on the same Wi-Fi as this phone, and that Blazix may use the local network in Settings, then look again.")
                .font(TextStyle.caption)
                .foregroundStyle(colors.muted)
            Button { round += 1 } label: {
                Text("Look again")
                    .font(Typeface.sans(14, weight: 700))
                    .foregroundStyle(colors.text)
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .overlay(RoundedRectangle(cornerRadius: 28, style: .continuous).stroke(colors.accent, lineWidth: 2))
                    .contentShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
            }
            .buttonStyle(PressStyle())
            .padding(.top, 8)
        }
        .padding(.vertical, 6)
    }

    private func targetRow(_ target: CastTarget) -> some View {
        let detail = target.linked && !target.online ? "Linked TV · open YouTube on it to play" : target.linked ? "Linked TV" : target.model
        return HStack(spacing: 0) {
            Button { cast.casting.connect(id: target.id) } label: {
                HStack(spacing: 14) {
                    LineIcon(target.speaker ? .speaker : .tv, size: 24).foregroundStyle(target.online ? colors.text : colors.faint)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(target.name).font(TextStyle.body).foregroundStyle(target.online ? colors.text : colors.muted).lineLimit(1)
                        if let detail { Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted).lineLimit(1) }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.vertical, 10)
                .padding(.horizontal, 4)
                .contentShape(Rectangle())
            }
            .buttonStyle(PressStyle(pressed: 0.98))
            if target.linked {
                IconButton(.close, label: "Forget \(target.name)", tint: colors.faint) { cast.casting.forget(id: target.id) }
            }
        }
    }

    private func actionRow(_ glyph: Glyph, _ title: String, _ detail: String?, action: @escaping () -> Void) -> some View {
        Button(action: action) { actionLabel(glyph, title, detail) }
            .buttonStyle(PressStyle(pressed: 0.98))
    }

    private func actionLabel(_ glyph: Glyph, _ title: String, _ detail: String?) -> some View {
        HStack(spacing: 14) {
            LineIcon(glyph, size: 24).foregroundStyle(colors.accent)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(TextStyle.body).foregroundStyle(colors.text)
                if let detail { Text(detail).font(TextStyle.caption).foregroundStyle(colors.muted) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, 10)
        .padding(.horizontal, 4)
        .contentShape(Rectangle())
    }

    /// The code card comes and goes without the full-screen slide, as the app's other dialogs do.
    private func quietly(_ change: () -> Void) {
        var quiet = Transaction()
        quiet.disablesAnimations = true
        withTransaction(quiet, change)
    }
}

/// Asks for the code a TV shows under YouTube's Settings, Link with TV code, and links that TV;
/// `onLinked` gets its target id.
private struct TvCodeDialog: View {
    @Environment(\.colors) private var colors
    let casting: Casting
    let onLinked: (String) -> Void
    let onCancel: () -> Void
    @State private var digits = ""
    @State private var busy = false
    @State private var problem: String?
    @FocusState private var focused: Bool

    var body: some View {
        ZStack {
            Color.black.opacity(0.5).ignoresSafeArea().onTapGesture(perform: onCancel)
            VStack(alignment: .leading, spacing: 14) {
                Text("Link with TV code").font(TextStyle.heading).foregroundStyle(colors.text)
                Text("On the TV, open YouTube, then Settings, then Link with TV code, and type the code it shows.")
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                ZStack {
                    if digits.isEmpty {
                        Text("000 000 000 000").font(Typeface.sans(22, weight: 700)).foregroundStyle(colors.faint)
                    }
                    // The numbers show in threes, "534 658 278 029", as the TV shows them.
                    TextField("", text: Binding(get: { Self.grouped(digits) }, set: { typed in
                        digits = String(typed.filter(\.isNumber).prefix(Self.codeDigits))
                        problem = nil
                    }))
                    .font(Typeface.sans(22, weight: 700))
                    .foregroundStyle(colors.text)
                    .multilineTextAlignment(.center)
                    .keyboardType(.numberPad)
                    .focused($focused)
                    .accessibilityLabel("TV code")
                }
                .frame(height: 56)
                .padding(.horizontal, 14)
                .background(colors.raised, in: RoundedRectangle(cornerRadius: Corners.small, style: .continuous))
                if let problem {
                    Text(problem).font(TextStyle.caption).foregroundStyle(colors.accent)
                }
                HStack(spacing: 8) {
                    Spacer(minLength: 0)
                    if busy { LogoLoader(size: 20) }
                    Button(action: onCancel) {
                        Text("Cancel")
                            .font(TextStyle.label)
                            .foregroundStyle(colors.muted)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .contentShape(Capsule())
                    }
                    .buttonStyle(PressStyle())
                    PrimaryButton(label: "Link") { link() }
                }
            }
            .padding(20)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
            .padding(.horizontal, 24)
        }
        .onAppear { focused = true }
    }

    private func link() {
        guard !busy else { return }
        guard digits.count == Self.codeDigits else {
            problem = "The code has 12 numbers."
            return
        }
        busy = true
        problem = nil
        let code = digits
        Task { @MainActor in
            let answer = try? await casting.linkWithCode(code: code)
            busy = false
            if let linked = answer as? CodeAnswerLinked {
                onLinked("tv:\(linked.tv.screenId)")
            } else if answer is CodeAnswerWrongCode {
                problem = "That code didn't work. Check the code on the TV and try again."
            } else {
                problem = "No connection. Try again when this phone is online."
            }
        }
    }

    private static func grouped(_ digits: String) -> String {
        var out = ""
        for (index, digit) in digits.enumerated() {
            if index > 0 && index % 3 == 0 { out.append(" ") }
            out.append(digit)
        }
        return out
    }

    private static let codeDigits = 12
}

/// The system's AirPlay and Bluetooth picker with its own icon hidden, to lie over a label of the app's.
struct RoutePicker: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.tintColor = .clear
        picker.activeTintColor = .clear
        picker.prioritizesVideoDevices = true
        return picker
    }

    func updateUIView(_ view: AVRoutePickerView, context: Context) {}
}
