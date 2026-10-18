import BlazixCore
import SwiftUI

/// Every setting, grouped by what it is about, each showing its current value.
/// Changes are kept at once.
struct SettingsView: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @State private var clearing: String?
    @State private var blocking = false

    private let qualities: [(Quality, String)] = [
        (Quality.automatic, "Auto"), (Quality.p2160, "2160p"), (Quality.p1440, "1440p"), (Quality.p1080, "1080p"),
        (Quality.p720, "720p"), (Quality.p480, "480p"), (Quality.p360, "360p"),
    ]
    private let miniPlayers: [(MiniPlayer, String)] = [(MiniPlayer.floating, "Floating"), (MiniPlayer.docked, "Above the tabs")]
    private let breaks: [(Int32, String)] = [(0, "Off"), (15, "Every 15 minutes"), (30, "Every 30 minutes"), (45, "Every 45 minutes"), (60, "Every hour"), (90, "Every 90 minutes"), (120, "Every 2 hours")]
    private let leaving: [(LeaveAction, String)] = [
        (LeaveAction.popup, "Picture in picture"),
        (LeaveAction.pictureInPicture, "Picture in picture"),
        (LeaveAction.background, "Keep playing the sound"),
        (LeaveAction.pause, "Pause"),
    ]

    var body: some View {
        let current = prefs.current
        List {
            Section("Playing") {
                toggle("Autoplay", "Play the next video when one ends", current.autoplay) { on in prefs.update { $0.with(autoplay: on) } }
                picker("Quality on Wi-Fi", qualities, current.qualityOnWifi) { q in prefs.update { $0.with(qualityOnWifi: q) } }
                picker("Quality on mobile data", qualities, current.qualityOnMobile) { q in prefs.update { $0.with(qualityOnMobile: q) } }
                picker("Mini player", miniPlayers, current.miniPlayer) { m in prefs.update { $0.with(miniPlayer: m) } }
                picker("Speed", [Float(0.25), 0.5, 0.75, 1, 1.25, 1.5, 1.75, 2].map { ($0, speedText($0)) }, current.speed) { s in prefs.update { $0.with(speed: s) } }
                toggle("Captions", "Show captions when a video has them", current.captions) { on in prefs.update { $0.with(captions: on) } }
                toggle("Pick up where you left off", "Start videos you didn't finish from where you stopped", current.resume) { on in prefs.update { $0.with(resume: on) } }
                toggle("Original audio", "Play videos in the language they were made in, not a dubbed version", current.originalAudio) { on in prefs.update { $0.with(originalAudio: on) } }
                toggle("Even volume", "Quieten videos mastered louder than the rest", current.evenVolume) { on in prefs.update { $0.with(evenVolume: on) } }
                picker("Double tap jumps", [Int32(5), 10, 15, 30].map { ($0, "\($0) seconds") }, current.seekSeconds) { s in prefs.update { $0.with(seekSeconds: s) } }
                // iPhone floats videos over other apps in the system's own window, so the popup is picture in picture here.
                picker("When you leave the app", Array(leaving.dropFirst()), current.onLeave == LeaveAction.popup ? LeaveAction.pictureInPicture : current.onLeave) { a in prefs.update { $0.with(onLeave: a) } }
            }
            Section("Feeds") {
                toggle("Shorts in feeds", "Mix short videos into Home and search. Off keeps them in the Shorts tab only", current.shortsInFeeds) { on in prefs.update { $0.with(shortsInFeeds: on) } }
                toggle("Previews", "Play a video silently in the feed when it stops scrolling", current.previews) { on in prefs.update { $0.with(previews: on) } }
                toggle("Previews on mobile data", "Off saves data", current.previewsOnMobile) { on in prefs.update { $0.with(previewsOnMobile: on) } }
                toggle("Hide members-only videos", "Leave out videos only a channel's paying members can watch", current.hideMembersOnly) { on in prefs.update { $0.with(hideMembersOnly: on) } }
                Button { blocking = true } label: {
                    HStack {
                        Text("Blocked words").foregroundStyle(colors.text)
                        Spacer()
                        Text(current.blockedWords.isEmpty ? "None" : current.blockedWords.joined(separator: ", "))
                            .foregroundStyle(colors.muted)
                            .lineLimit(1)
                    }
                }
            }
            Section("Help from the community") {
                toggle("Skip sponsors", "Jump over sponsored parts that other viewers marked", current.skipSponsors) { on in prefs.update { $0.with(skipSponsors: on) } }
                toggle("Dislike counts", "Show how many disliked a video, as other viewers estimate it", current.dislikes) { on in prefs.update { $0.with(dislikes: on) } }
            }
            Section("Downloads") {
                picker("Download quality", qualities.map { ($0.0, $0.0 == Quality.automatic ? "Best available" : $0.1) }, current.downloadQuality) { q in prefs.update { $0.with(downloadQuality: q) } }
                toggle("Download on mobile data", "Off waits for Wi-Fi", current.downloadOnMobile) { on in prefs.update { $0.with(downloadOnMobile: on) } }
            }
            Section("Privacy") {
                toggle("Pause history", "Don't keep what you watch while this is on", current.pauseHistory) { on in prefs.update { $0.with(pauseHistory: on) } }
                toggle("Keep searches", "Remember what you search for, to find it again", current.keepSearches) { on in prefs.update { $0.with(keepSearches: on) } }
                Button("Clear history") { clearing = "history" }.foregroundStyle(colors.accent)
                Button("Clear searches") { clearing = "searches" }.foregroundStyle(colors.accent)
            }
            Section("Wellbeing") {
                picker("Remind me to take a break", breaks, current.breakMinutes) { m in prefs.update { $0.with(breakMinutes: m) } }
            }
            Section("More") {
                Button("Look & feel") { open(.lookAndFeel) }.foregroundStyle(colors.text)
                Button("Account") { open(.account) }.foregroundStyle(colors.text)
            }
        }
        .scrollContentBackground(.hidden)
        .background(colors.ground)
        .tint(colors.accent)
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $blocking) { BlockedWordsSheet() }
        .alert(clearing == "history" ? "Clear history?" : "Clear searches?", isPresented: Binding(get: { clearing != nil }, set: { if !$0 { clearing = nil } })) {
            Button("Clear", role: .destructive) {
                if clearing == "history" { library.store.clearHistory() } else { library.store.clearSearches() }
                clearing = nil
            }
            Button("Cancel", role: .cancel) { clearing = nil }
        }
    }

    private func toggle(_ title: String, _ help: String, _ value: Bool, _ change: @escaping (Bool) -> Void) -> some View {
        Toggle(isOn: Binding(get: { value }, set: change)) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).foregroundStyle(colors.text)
                Text(help).font(TextStyle.caption).foregroundStyle(colors.muted)
            }
        }
    }

    private func picker<T: Hashable>(_ title: String, _ options: [(T, String)], _ value: T, _ change: @escaping (T) -> Void) -> some View {
        Picker(title, selection: Binding(get: { value }, set: change)) {
            ForEach(options, id: \.0) { option in Text(option.1).tag(option.0) }
        }
        .foregroundStyle(colors.text)
    }
}

/// Words and names whose videos, channels and playlists never show: typed in
/// and added, swiped away again. Every feed follows at once.
private struct BlockedWordsSheet: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @State private var typed = ""

    var body: some View {
        let words = prefs.current.blockedWords
        NavigationStack {
            List {
                Section {
                    HStack {
                        TextField("A word or a channel's name", text: $typed)
                            .submitLabel(.done)
                            .onSubmit(add)
                        Button("Add", action: add)
                            .disabled(typed.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                } footer: {
                    Text("Videos, channels and playlists with these in their name never show. Swipe one away to take it off.")
                }
                Section {
                    ForEach(words, id: \.self) { word in Text(word).foregroundStyle(colors.text) }
                        .onDelete { offsets in
                            let remaining = words.enumerated().filter { !offsets.contains($0.offset) }.map { $0.element }
                            prefs.update { $0.with(blockedWords: remaining) }
                        }
                }
            }
            .scrollContentBackground(.hidden)
            .background(colors.ground)
            .tint(colors.accent)
            .navigationTitle("Blocked words")
            .navigationBarTitleDisplayMode(.inline)
        }
        .presentationDetents([.medium, .large])
    }

    private func add() {
        let word = typed.trimmingCharacters(in: .whitespaces)
        let words = prefs.current.blockedWords
        if !word.isEmpty, !words.contains(where: { $0.caseInsensitiveCompare(word) == .orderedSame }) {
            prefs.update { $0.with(blockedWords: words + [word]) }
        }
        typed = ""
    }
}
