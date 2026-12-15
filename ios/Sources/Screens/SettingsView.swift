import BlazixCore
import SwiftUI
import UniformTypeIdentifiers

/// A choice with several answers, picked in a sheet.
private struct Picking: Identifiable {
    struct Option: Identifiable {
        let id: Int
        let title: String
        let help: String?
        let chosen: Bool
        let pick: () -> Void
    }

    let id = UUID()
    let title: String
    let options: [Option]

    init<T: Hashable>(_ title: String, _ choices: [Choice<T>], _ selected: T, _ onPick: @escaping (T) -> Void) {
        self.title = title
        options = choices.enumerated().map { index, choice in
            Option(id: index, title: choice.title, help: choice.help, chosen: choice.value == selected) { onPick(choice.value) }
        }
    }
}

/// Every setting, grouped by what it is about, each row saying what it does
/// and showing its current value. Changes are kept at once.
/// Settings in pages, as on Android: the first page finds a setting and leads to each part of them, Account,
/// Look & feel and Report a bug; each page holds one part's settings.
struct SettingsView: View {
    /// The page shown: one part's settings, by the name its section goes by; nil for the first page.
    var page: String? = nil
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var account: AccountModel
    @EnvironmentObject private var theme: ThemeModel
    @Environment(\.colors) private var colors
    @Environment(\.open) private var open
    @State private var picking: Picking?
    @State private var clearing: String?
    @State private var blocking = false
    @State private var reporting = false
    /// What happened to the last backup, restore or import, said under Your data.
    @State private var note: String?
    /// The file the system's save dialog is open for, and the one to open it for once the sheet before it has gone.
    @State private var saving: Saving?
    @State private var savingNext: Saving?
    /// What to say once the file being saved is saved.
    @State private var savedNote = ""
    @State private var importing: DataImport?
    @State private var pasting = false
    @State private var skipping = false
    @State private var unhiding = false
    @State private var quieting = false
    /// What is typed to find a setting.
    @State private var query = ""
    @FocusState private var searching: Bool

    var body: some View {
        let current = prefs.current
        // iPhone floats videos over other apps in the system's own window, so the popup is picture in picture here.
        let leaving = current.onLeave == LeaveAction.popup ? LeaveAction.pictureinpicture : current.onLeave
        VStack(spacing: 0) {
            ScreenHeader(page.flatMap { Self.sectionTitles[$0] } ?? "Settings")
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 12) {
                    if page == nil {
                        search(current)
                        if query.trimmingCharacters(in: .whitespaces).isEmpty { firstPage }
                    }
                    if page == "playing" {
                    CardGroup {
                        toggle(.next, "Autoplay", "Play the next video when one ends", current.autoplay) { on in prefs.update { $0.with(autoplay: on) } }
                        ValueRow(glyph: .wifi, title: "Quality on Wi-Fi", value: current.qualityOnWifi.label) {
                            picking = Picking("Quality on Wi-Fi", qualities, current.qualityOnWifi) { q in prefs.update { $0.with(qualityOnWifi: q) } }
                        }
                        ValueRow(glyph: .signal, title: "Quality on mobile data", value: current.qualityOnMobile.label) {
                            picking = Picking("Quality on mobile data", qualities, current.qualityOnMobile) { q in prefs.update { $0.with(qualityOnMobile: q) } }
                        }
                        ValueRow(
                            glyph: .signal,
                            title: "Mobile data budget",
                            value: current.dataBudgetMb == 0 ? "Off" : "\(sizeText(Services.dataUsage.thisMonth)) of \(budgetText(current.dataBudgetMb))",
                            help: "Quality steps down as the month's mobile data runs out"
                        ) {
                            picking = Picking("Mobile data budget", budgets, current.dataBudgetMb) { mb in prefs.update { $0.with(dataBudgetMb: mb) } }
                        }
                        toggle(.sun, "HDR video", "Plays the service's HDR versions where this phone's screen can show them", current.hdrVideo) { on in prefs.update { $0.with(hdrVideo: on) } }
                        ValueRow(glyph: .speed, title: "Speed", value: speedText(current.speed)) {
                            picking = Picking("Speed", speeds.map { Choice(value: $0, title: speedText($0), help: nil) }, current.speed) { s in prefs.update { $0.with(speed: s) } }
                        }
                        toggle(.captions, "Captions", "Show captions when a video has them", current.captions) { on in prefs.update { $0.with(captions: on) } }
                        toggle(.later, "Pick up where you left off", "Start videos you didn't finish from where you stopped", current.resume) { on in prefs.update { $0.with(resume: on) } }
                        toggle(.globe, "Original audio", "Play videos in the language they were made in, not a dubbed version", current.originalAudio) { on in prefs.update { $0.with(originalAudio: on) } }
                        toggle(.volume, "Even volume", "Quieten videos mastered louder than the rest", current.evenVolume) { on in prefs.update { $0.with(evenVolume: on) } }
                        toggle(.skip, "Skip silence", "Silent stretches and long pauses go by quicker, as in podcast players", current.skipSilence) { on in prefs.update { $0.with(skipSilence: on) } }
                        toggle(.bolt, "Save battery", "In Low Power Mode and not charging, videos play at 720p at most", current.saveBattery) { on in prefs.update { $0.with(saveBattery: on) } }
                        ValueRow(glyph: .bolt, title: "Hold to speed up", value: speedText(current.holdSpeed)) {
                            picking = Picking("Hold to speed up", [Float(1.5), 2, 2.5, 3, 4, 5, 6, 8, 10].map { Choice(value: $0, title: speedText($0), help: nil) }, current.holdSpeed) { s in prefs.update { $0.with(holdSpeed: s) } }
                        }
                        ValueRow(glyph: .touch, title: "Double tap jumps", value: "\(current.seekSeconds) seconds") {
                            picking = Picking("Double tap jumps", [Int32(5), 10, 15, 30, 60].map { Choice(value: $0, title: "\($0) seconds", help: nil) }, current.seekSeconds) { s in prefs.update { $0.with(seekSeconds: s) } }
                        }
                        ValueRow(glyph: .pictureInPicture, title: "When you leave the app", value: leaveChoices.first(where: { $0.value == leaving })?.title) {
                            picking = Picking("When you leave the app", leaveChoices, leaving) { a in prefs.update { $0.with(onLeave: a) } }
                        }
                        if current.onLeave == LeaveAction.background {
                            toggle(.volume, "Only with headphones or a speaker", "Without them, leaving the app pauses, so the sound never plays out loud by surprise", current.backgroundOnlyWithHeadphones) { on in
                                prefs.update { $0.with(backgroundOnlyWithHeadphones: on) }
                            }
                        }
                        toggle(.touch, "Headphone buttons jump", "Next and previous on headphones, a watch or in the car jump \(current.seekSeconds) seconds instead of changing video", current.buttonsJump) { on in
                            prefs.update { $0.with(buttonsJump: on) }
                        }
                        ValueRow(glyph: .exitFullscreen, title: "Mini player", value: miniPlayers.first(where: { $0.value == current.miniPlayer })?.title) {
                            picking = Picking("Mini player", miniPlayers, current.miniPlayer) { m in prefs.update { $0.with(miniPlayer: m) } }
                        }
                    }
                    }
                    if page == "feeds" {
                    CardGroup {
                        toggle(.history, "Continue watching on Home", "Show the videos you didn't finish at the top of Home. They're always in Library", current.homeContinueWatching) { on in prefs.update { $0.with(homeContinueWatching: on) } }
                        toggle(.shorts, "Shorts in feeds", "Mix short videos into Home. Off keeps them in the Shorts tab, and in a line of their own over search results", current.shortsInFeeds) { on in prefs.update { $0.with(shortsInFeeds: on) } }
                        toggle(.eye, "Previews", "Play a video silently in the feed when it stops scrolling", current.previews) { on in prefs.update { $0.with(previews: on) } }
                        toggle(.signal, "Previews on mobile data", "Off saves data", current.previewsOnMobile) { on in prefs.update { $0.with(previewsOnMobile: on) } }
                        toggle(.lock, "Hide members-only videos", "Leave out videos only a channel's paying members can watch", current.hideMembersOnly) { on in prefs.update { $0.with(hideMembersOnly: on) } }
                        toggle(.check, "Hide watched videos", "Leave out videos you have already watched to the end", current.hideWatched) { on in prefs.update { $0.with(hideWatched: on) } }
                        toggle(.shorts, "Short videos move on", "When a short video ends, the next one plays, instead of the same one again", current.shortsAutoAdvance) { on in prefs.update { $0.with(shortsAutoAdvance: on) } }
                        toggle(.globe, "Original titles", "Show titles as their makers wrote them, not translated", current.originalTitles) { on in prefs.update { $0.with(originalTitles: on) } }
                        // Only where the iPhone lets the app look in the background.
                        if NewVideoAlerts.possible {
                            toggle(.bell, "New video alerts", "A notification when a channel you follow puts out a video, looked for about every hour", current.uploadAlerts) { on in
                                prefs.update { $0.with(uploadAlerts: on) }
                                NewVideoAlerts.shared.turn(on: on)
                            }
                            if current.uploadAlerts {
                                ValueRow(
                                    glyph: .moon,
                                    title: "Quiet hours",
                                    value: current.quietFrom < 0 ? "Off" : "\(hourText(Int(current.quietFrom)))\u{2013}\(hourText(Int(current.quietTo)))",
                                    help: "Alerts wait until these hours end, then come together"
                                ) { quieting = true }
                            }
                        }
                        let hidden = library.state.hiddenVideos.count + library.state.hiddenChannels.count
                        if hidden > 0 {
                            ValueRow(glyph: .eye, title: "Hidden from feeds", value: "\(hidden)", help: "Videos marked not interesting, channels not to recommend") { unhiding = true }
                        }
                        ValueRow(glyph: .block, title: "Blocked words", value: current.blockedWords.isEmpty ? "None" : current.blockedWords.joined(separator: ", "), help: "Videos, channels and comments with them are left out") { blocking = true }
                    }
                    }
                    if page == "community" {
                    CardGroup {
                        toggle(.skip, "Skip sponsors", "Jump over parts that other viewers marked", current.skipSponsors) { on in prefs.update { $0.with(skipSponsors: on) } }
                        if current.skipSponsors {
                            ValueRow(glyph: .tune, title: "What to skip", value: "\(current.sponsorCategories.count) of \(skipKinds.count)") { skipping = true }
                            ValueRow(
                                glyph: .timer,
                                title: "Ignore parts shorter than",
                                value: shortestParts.first { $0.value == current.sponsorMinSeconds }?.title ?? "Skip all",
                                help: "Very short parts play through, with no skip or button"
                            ) {
                                picking = Picking("Ignore parts shorter than", shortestParts, current.sponsorMinSeconds) { s in prefs.update { $0.with(sponsorMinSeconds: s) } }
                            }
                        }
                        toggle(.thumbDown, "Dislike counts", "Show how many disliked a video, as other viewers estimate it", current.dislikes) { on in prefs.update { $0.with(dislikes: on) } }
                        toggle(.shield, "Clickbait-free titles and pictures", "Titles other viewers gave videos in place of the uploader's, and a frame from the moment they picked, from DeArrow", current.dearrow) { on in
                            prefs.update { $0.with(dearrow: on) }
                        }
                        toggle(.edit, "Calm ALL-CAPS titles", "Titles shouting in capitals written normally, keeping initials such as NASA", current.calmTitles) { on in
                            prefs.update { $0.with(calmTitles: on) }
                        }
                    }
                    }
                    // Focus: what can be left out, so a video is watched for itself.
                    if page == "focus" {
                    CardGroup {
                        ValueRow(glyph: .eye, title: "Video pictures", value: thumbnailChoices.first { $0.value == current.thumbnails }?.title ?? "As the uploader made them") {
                            picking = Picking("Video pictures", thumbnailChoices, current.thumbnails) { mode in prefs.update { $0.with(thumbnails: mode) } }
                        }
                        toggle(.chart, "Hide counts", "No view, like or subscriber numbers, in feeds, on videos or on channels", current.hideCounts) { on in prefs.update { $0.with(hideCounts: on) } }
                        toggle(.comment, "Hide comments", "No comments under videos", current.hideComments) { on in prefs.update { $0.with(hideComments: on) } }
                        toggle(.queue, "Hide Up next", "No list of videos to watch next under a video; autoplay still goes on to one", current.hideUpNext) { on in prefs.update { $0.with(hideUpNext: on) } }
                    }
                    }
                    if page == "downloads" {
                    CardGroup {
                        ValueRow(glyph: .quality, title: "Download quality", value: current.downloadQuality == Quality.automatic ? "Best available" : current.downloadQuality.label) {
                            let choices = qualities.map { $0.value == Quality.automatic ? Choice(value: Quality.automatic, title: "Best available", help: "The highest quality this device plays") : $0 }
                            picking = Picking("Download quality", choices, current.downloadQuality) { q in prefs.update { $0.with(downloadQuality: q) } }
                        }
                        toggle(.signal, "Download on mobile data", "Off waits for Wi-Fi", current.downloadOnMobile) { on in prefs.update { $0.with(downloadOnMobile: on) } }
                        toggle(.sparkle, "Offline picks", "Videos picked for you that you haven't watched, downloaded ahead so there's always something to watch with no connection", current.offlinePicks) { on in
                            prefs.update { $0.with(offlinePicks: on) }
                            OfflinePicksWork.turn(on: on || current.offlineShortPicks)
                        }
                        if current.offlinePicks {
                            ValueRow(glyph: .rows, title: "How many picks", value: "\(current.offlinePicksCount) videos") {
                                picking = Picking("How many picks", pickCounts, current.offlinePicksCount) { n in
                                    prefs.update { $0.with(offlinePicksCount: n) }
                                    Task { await OfflinePicksWork.refresh() }
                                }
                            }
                        }
                        toggle(.shorts, "Offline Shorts", "Shorts picked for you that you haven't watched, downloaded ahead to swipe through with no connection", current.offlineShortPicks) { on in
                            prefs.update { $0.with(offlineShortPicks: on) }
                            OfflinePicksWork.turn(on: on || current.offlinePicks)
                        }
                        if current.offlineShortPicks {
                            ValueRow(glyph: .rows, title: "How many Shorts", value: "\(current.offlineShortPicksCount) Shorts") {
                                picking = Picking("How many Shorts", shortPickCounts, current.offlineShortPicksCount) { n in
                                    prefs.update { $0.with(offlineShortPicksCount: n) }
                                    Task { await OfflinePicksWork.refresh() }
                                }
                            }
                        }
                        // Videos and Shorts come at one quality, and on the same networks.
                        if current.anyOfflinePicks {
                            ValueRow(glyph: .quality, title: "Picks quality", value: "\(current.offlinePicksHeight)p") {
                                picking = Picking("Picks quality", pickHeights, current.offlinePicksHeight) { h in
                                    prefs.update { $0.with(offlinePicksHeight: h) }
                                    // Picks still on their way come at the new quality too.
                                    Services.downloads.retargetPicks(maxHeight: h)
                                }
                            }
                            toggle(.wifi, "Picks only on Wi-Fi", "Off lets them download on mobile data too", current.offlinePicksWifiOnly) { on in
                                prefs.update { $0.with(offlinePicksWifiOnly: on) }
                                PickGate.shared.set(wifiOnly: on)
                                Services.downloads.nudge()
                            }
                        }
                    }
                    }
                    if page == "privacy" {
                    CardGroup {
                        toggle(.eye, "Incognito", "Nothing you watch or search is kept, and no places are saved, until you turn it off", current.incognito) { on in prefs.update { $0.with(incognito: on) } }
                        toggle(.history, "Pause history", "Don't keep what you watch while this is on", current.pauseHistory) { on in prefs.update { $0.with(pauseHistory: on) } }
                        toggle(.search, "Keep searches", "Remember what you search for, to find it again", current.keepSearches) { on in prefs.update { $0.with(keepSearches: on) } }
                        let canLock = AppLock.canLock
                        toggle(.lock, "Lock Blazix", canLock ? "Ask for your face, fingerprint or screen lock to open the app" : "Set a screen lock on this phone first", current.appLock && canLock) { on in
                            if !on {
                                prefs.update { $0.with(appLock: false) }
                            } else if canLock {
                                // Turning it on asks once first, so it is never turned on by someone who can't open it.
                                Task { if await AppLock.shared.ask("Turn on Lock Blazix") { prefs.update { $0.with(appLock: true) } } }
                            }
                        }
                        if current.appLock {
                            ValueRow(glyph: .timer, title: "Lock again after", value: lockAfterChoices.first { $0.value == current.lockAfter }?.title ?? "Right away") {
                                picking = Picking("Lock again after", lockAfterChoices, current.lockAfter) { m in prefs.update { $0.with(lockAfter: m) } }
                            }
                        }
                        ValueRow(glyph: .trash, title: "Clear history", value: nil) { clearing = "history" }
                        ValueRow(glyph: .trash, title: "Clear searches", value: nil) { clearing = "searches" }
                    }
                    }
                    if page == "wellbeing" {
                    TimeWatchedView()
                    SectionHeader(title: "Tools to watch less").padding(.top, 8)
                    CardGroup {
                        ValueRow(glyph: .timer, title: "Remind me to take a break", value: current.breakMinutes == 0 ? "Off" : "Every \(current.breakMinutes) min") {
                            picking = Picking("Remind me to take a break", breaks, current.breakMinutes) { m in prefs.update { $0.with(breakMinutes: m) } }
                        }
                        ValueRow(
                            glyph: .shorts,
                            title: "Daily limit for short videos",
                            value: current.shortsLimitMinutes == 0 ? "Off" : "\(current.shortsLimitMinutes) min",
                            help: "Short videos pause and ask once you reach it"
                        ) {
                            picking = Picking("Daily limit for short videos", shortsLimits, current.shortsLimitMinutes) { m in prefs.update { $0.with(shortsLimitMinutes: m) } }
                        }
                        ValueRow(
                            glyph: .moon,
                            title: "Bedtime reminder",
                            value: current.bedtime < 0 ? "Off" : hourText(Int(current.bedtime)),
                            help: "Pauses once a night, from then until morning"
                        ) {
                            picking = Picking("Bedtime reminder", bedtimes, current.bedtime) { h in prefs.update { $0.with(bedtime: h) } }
                        }
                    }
                    }
                    if page == "data" {
                    CardGroup {
                        ValueRow(glyph: .exportFile, title: "Back up everything", value: nil, help: "History, likes, follows, playlists, settings and look, in one file") {
                            let made = Int64(Date().timeIntervalSince1970 * 1000)
                            save(Saving(
                                file: TextFile(text: Backups.shared.export(library: library.store, preferences: prefs.store, appearance: theme.store, made: made)),
                                type: .json,
                                name: "blazix-backup",
                                done: "Backed up your history, likes, Watch later, follows, playlists, settings and look."
                            ))
                        }
                        ValueRow(
                            glyph: .calendar,
                            title: "Back up automatically",
                            value: AutoBackups.shared.periodText(everyDays: current.autoBackupDays),
                            help: AutoBackup.status(every: current.autoBackupDays)
                        ) {
                            picking = Picking("Back up automatically", backupEvery, current.autoBackupDays) { days in
                                prefs.update { $0.with(autoBackupDays: days) }
                                // Turned on, the first backup is made at once, then whenever one is due.
                                if days > 0 { AutoBackup.backUp(library: library.store, preferences: prefs.store, appearance: theme.store) }
                            }
                        }
                        ValueRow(glyph: .importFile, title: "Restore a backup", value: nil, help: "Joined with what is here, so nothing is lost") { importing = .restore }
                        ValueRow(glyph: .bell, title: "Import subscriptions", value: nil, help: "From another app, a feed reader, or the service's own data export") { importing = .subscriptions }
                        ValueRow(glyph: .share, title: "Export subscriptions", value: nil, help: "The channels you follow, as a file other apps and the service can read") {
                            let channels = library.state.subscriptions
                            guard !channels.isEmpty else { return note = "You don't follow any channels yet." }
                            picking = Picking("Export subscriptions", exportChoices, "") { format in
                                let csv = format == "csv"
                                // Saved once the choice's sheet has gone, as the iPhone opens one sheet at a time.
                                savingNext = Saving(
                                    file: TextFile(text: csv ? Backups.shared.subscriptionsCsv(channels: channels) : Backups.shared.subscriptionsJson(channels: channels)),
                                    type: csv ? .commaSeparatedText : .json,
                                    name: "blazix-subscriptions",
                                    done: channels.count == 1 ? "Saved the channel you follow." : "Saved the \(channels.count) channels you follow."
                                )
                            }
                        }
                        ValueRow(glyph: .link, title: "Follow channels by link", value: nil, help: "Paste channel links or @handles") { pasting = true }
                    }
                    if let note {
                        Text(note).font(TextStyle.caption).foregroundStyle(colors.accent).padding(.leading, 4)
                    }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.top, page == nil ? 0 : 4)
                .padding(.bottom, 32)
            }
            .scrollDismissesKeyboard(.immediately)
        }
        .background(colors.ground)
        .sheet(item: $picking, onDismiss: {
            if let next = savingNext {
                savingNext = nil
                save(next)
            }
        }) { PickerSheet(picking: $0) }
        .fileExporter(
            isPresented: Binding(get: { saving != nil }, set: { if !$0 { saving = nil } }),
            document: saving?.file,
            contentType: saving?.type ?? .json,
            defaultFilename: saving?.name
        ) { result in
            if case .success = result { note = savedNote }
        }
        .fileImporter(isPresented: Binding(get: { importing != nil }, set: { if !$0 { importing = nil } }), allowedContentTypes: [.json, .commaSeparatedText, .plainText, .xml, .data]) { result in
            let kind = importing
            importing = nil
            guard case .success(let url) = result, let kind else { return }
            let reachable = url.startAccessingSecurityScopedResource()
            defer { if reachable { url.stopAccessingSecurityScopedResource() } }
            guard let data = try? Data(contentsOf: url) else { return note = "That file couldn't be read." }
            if data.starts(with: [0x50, 0x4B]) {
                return note = "That's a ZIP: open it in the Files app first, then pick the subscriptions file inside it."
            }
            let text = String(decoding: data, as: UTF8.self)
            switch kind {
            case .restore:
                if let restored = Backups.shared.restore(text: text, library: library.store, preferences: prefs.store, appearance: theme.store, merge: true) {
                    note = "Restored \(restored.videos) videos, \(restored.channels) channels and \(restored.playlists) playlists, joined with what was here."
                } else {
                    note = "That file isn't a Blazix backup."
                }
            case .subscriptions:
                Task { note = await followFrom(text, library: library) }
            }
        }
        .nameDialog("Follow channels", isPresented: $pasting, initial: "", confirm: "Follow") { text in
            Task { note = await followFrom(text, library: library) }
        }
        .sheet(isPresented: $blocking) { BlockedWordsSheet() }
        .sheet(isPresented: $reporting) { ReportSheet() }
        .sheet(isPresented: $skipping) { SkipSheet() }
        .sheet(isPresented: $unhiding) { HiddenSheet() }
        .sheet(isPresented: $quieting) { QuietHoursSheet() }
        .confirmDialog(
            clearing == "history" ? "Clear history?" : "Clear searches?",
            isPresented: Binding(get: { clearing != nil }, set: { if !$0 { clearing = nil } }),
            message: clearing == "history" ? "Everything you watched goes, along with where you stopped." : "Your recent searches go.",
            confirm: "Clear"
        ) {
            if clearing == "history" {
                library.store.clearHistory()
                Services.engine.originalTitles.clear()
            } else {
                library.store.clearSearches()
            }
            clearing = nil
        }
    }

    // MARK: Search

    /// The field that finds a setting, and while something is typed, the settings it matches;
    /// a tap on one goes to its section.
    @ViewBuilder private func search(_ current: Preferences) -> some View {
        HStack(spacing: 10) {
            LineIcon(.search, size: 18).foregroundStyle(colors.muted)
            TextField("", text: $query, prompt: Text("Search settings").foregroundStyle(colors.faint))
                .font(TextStyle.body)
                .foregroundStyle(colors.text)
                .focused($searching)
                .submitLabel(.search)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if !query.isEmpty {
                IconButton(.close, label: "Clear", tint: colors.muted) { query = "" }
            }
        }
        .padding(.leading, 16)
        .padding(.trailing, query.isEmpty ? 16 : 2)
        .frame(height: 48)
        .background(colors.surface, in: Capsule())
        let asked = query.trimmingCharacters(in: .whitespaces)
        if !asked.isEmpty {
            let found = settingsIndex(current).filter { $0.matches(asked) }
            if found.isEmpty {
                Text("No setting matches \u{201C}\(asked)\u{201D}.")
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                    .padding(4)
            }
            ForEach(found, id: \.title) { entry in
                Button { goTo(entry) } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(entry.title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                        Text([Self.sectionTitles[entry.section] ?? "", entry.help].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(TextStyle.caption)
                            .foregroundStyle(colors.muted)
                            .lineLimit(2)
                    }
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
                    .contentShape(Rectangle())
                }
                .buttonStyle(PressStyle(pressed: 0.98))
            }
        }
    }

    /// The search clears, and the page the setting is on opens; one of the first page's own does what it does.
    private func goTo(_ entry: SettingEntry) {
        query = ""
        searching = false
        switch entry.title {
        case "Look & feel":
            LookAndFeelView.opening()
            open(.lookAndFeel)
        case "Account": open(.account)
        case "Report a bug": reporting = true
        case "Check for updates": UpdateModel.shared.checkNow()
        default: open(.settingsPage(entry.section))
        }
    }

    // MARK: The first page

    /// Each part of the settings, a tap away, then the developer.
    @ViewBuilder private var firstPage: some View {
        SectionHeader(title: "Watching").padding(.top, 8)
        CardGroup {
            ValueRow(glyph: .play, title: "Playing", value: nil, help: "Quality, speed, captions and what leaving the app does") { open(.settingsPage("playing")) }
            ValueRow(glyph: .home, title: "Feeds", value: nil, help: "Home, Shorts, previews, new video alerts and what's hidden") { open(.settingsPage("feeds")) }
            ValueRow(glyph: .offline, title: "Downloads", value: nil, help: "Download quality, mobile data and Offline picks") { open(.settingsPage("downloads")) }
            ValueRow(glyph: .shield, title: "Help from the community", value: nil, help: "Skipping sponsors, dislike counts and clickbait-free titles") { open(.settingsPage("community")) }
            ValueRow(glyph: .eye, title: "Focus", value: nil, help: "Hide counts, comments and Up next") { open(.settingsPage("focus")) }
        }
        SectionHeader(title: "You").padding(.top, 8)
        CardGroup {
            ValueRow(glyph: .person, title: "Account", value: nil, help: account.account.map { $0.name ?? "Signed in" } ?? "Not signed in") { open(.account) }
            ValueRow(glyph: .lock, title: "Privacy", value: nil, help: "History, searches and incognito") { open(.settingsPage("privacy")) }
            ValueRow(glyph: .timer, title: "Wellbeing", value: nil, help: "Time watched, breaks, bedtime and a limit for short videos") { open(.settingsPage("wellbeing")) }
            ValueRow(glyph: .save, title: "Your data", value: nil, help: "Back up, restore and bring in subscriptions") { open(.settingsPage("data")) }
        }
        SectionHeader(title: "App").padding(.top, 8)
        CardGroup {
            ValueRow(glyph: .palette, title: "Look & feel", value: nil, help: "Theme, colours, player, seek bar, layout and text") {
                LookAndFeelView.opening()
                open(.lookAndFeel)
            }
        }
        SectionHeader(title: "About").padding(.top, 8)
        AboutRows()
        SectionHeader(title: "Know about the developer").padding(.top, 8)
        DeveloperCard()
        DeveloperApps().padding(.top, 4)
        SectionHeader(title: "Help").padding(.top, 8)
        CardGroup {
            ValueRow(glyph: .info, title: "Report a bug", value: nil, help: "Copy what went wrong, with the app, the phone and the recent log, to send when you want; nothing is ever sent by itself") {
                reporting = true
            }
        }
    }

    /// The sections' titles, by the name each header goes by.
    private static let sectionTitles = [
        "playing": "Playing",
        "feeds": "Feeds",
        "community": "Help from the community",
        "focus": "Focus",
        "downloads": "Downloads",
        "privacy": "Privacy",
        "wellbeing": "Wellbeing",
        "data": "Your data",
        "more": "Settings",
    ]

    /// Every setting on this screen, for search: its section, name and help line as its row has
    /// them, and other words people may use for it. Rows shown only at times are found only then.
    private func settingsIndex(_ current: Preferences) -> [SettingEntry] {
        var all = [
            SettingEntry("playing", "Autoplay", "Play the next video when one ends"),
            SettingEntry("playing", "Quality on Wi-Fi"),
            SettingEntry("playing", "Quality on mobile data"),
            SettingEntry("playing", "Mobile data budget", "", words: "data saver allowance limit"),
            SettingEntry("playing", "HDR video", "Plays the service's HDR versions where this phone's screen can show them", words: "high dynamic range brightness colour color"),
            SettingEntry("playing", "Speed"),
            SettingEntry("playing", "Captions", "Show captions when a video has them", words: "subtitles"),
            SettingEntry("playing", "Pick up where you left off", "Start videos you didn't finish from where you stopped"),
            SettingEntry("playing", "Original audio", "Play videos in the language they were made in, not a dubbed version"),
            SettingEntry("playing", "Even volume", "Quieten videos mastered louder than the rest"),
            SettingEntry("playing", "Skip silence", "Silent stretches and long pauses go by quicker, as in podcast players", words: "pauses quiet podcast"),
            SettingEntry("playing", "Save battery", "In Low Power Mode and not charging, videos play at 720p at most", words: "power"),
            SettingEntry("playing", "Hold to speed up"),
            SettingEntry("playing", "Double tap jumps"),
            SettingEntry("playing", "When you leave the app", words: "background picture in picture popup"),
            SettingEntry("playing", "Headphone buttons jump", "Next and previous on headphones, a watch or in the car jump \(current.seekSeconds) seconds instead of changing video", words: "airpods car remote skip"),
            SettingEntry("playing", "Mini player"),
            SettingEntry("feeds", "Continue watching on Home", "Show the videos you didn't finish at the top of Home. They're always in Library"),
            SettingEntry("feeds", "Shorts in feeds", "Mix short videos into Home. Off keeps them in the Shorts tab, and in a line of their own over search results"),
            SettingEntry("feeds", "Previews", "Play a video silently in the feed when it stops scrolling"),
            SettingEntry("feeds", "Previews on mobile data", "Off saves data"),
            SettingEntry("feeds", "Hide members-only videos", "Leave out videos only a channel's paying members can watch"),
            SettingEntry("feeds", "Hide watched videos", "Leave out videos you have already watched to the end"),
            SettingEntry("feeds", "Short videos move on", "When a short video ends, the next one plays, instead of the same one again"),
            SettingEntry("feeds", "Original titles", "Show titles as their makers wrote them, not translated", words: "language translated translation"),
        ]
        // Shown only while leaving the app keeps the sound, as its row is.
        if current.onLeave == LeaveAction.background {
            all.append(SettingEntry("playing", "Only with headphones or a speaker", "Without them, leaving the app pauses, so the sound never plays out loud by surprise", words: "headphones speaker background"))
        }
        all.append(SettingEntry("feeds", "New video alerts", "A notification when a channel you follow puts out a video, looked for about every hour", words: "notifications"))
        all.append(SettingEntry("feeds", "Quiet hours", "Alerts wait until these hours end, then come together", words: "night sleep do not disturb notifications"))
        all.append(SettingEntry("feeds", "Hidden from feeds", "Videos marked not interesting, channels not to recommend"))
        all.append(SettingEntry("feeds", "Blocked words", "Videos, channels and comments with them are left out"))
        all.append(SettingEntry("community", "Skip sponsors", "Jump over parts that other viewers marked", words: "sponsorblock ads adverts"))
        all.append(SettingEntry("community", "What to skip"))
        all.append(SettingEntry("community", "Ignore parts shorter than", "Very short parts play through, with no skip or button", words: "sponsorblock minimum length short"))
        all += [
            SettingEntry("community", "Dislike counts", "Show how many disliked a video, as other viewers estimate it"),
            SettingEntry("community", "Clickbait-free titles and pictures", "Titles other viewers gave videos in place of the uploader's, and a frame from the moment they picked, from DeArrow", words: "dearrow clickbait thumbnails"),
            SettingEntry("community", "Calm ALL-CAPS titles", "Titles shouting in capitals written normally, keeping initials such as NASA", words: "capitals uppercase shouting"),
            SettingEntry("focus", "Video pictures", "As made, a frame from the video, blurred or hidden", words: "thumbnails clickbait blur"),
            SettingEntry("focus", "Hide counts", "No view, like or subscriber numbers, in feeds, on videos or on channels", words: "views likes subscribers numbers distraction"),
            SettingEntry("focus", "Hide comments", "No comments under videos", words: "distraction"),
            SettingEntry("focus", "Hide Up next", "No list of videos to watch next under a video; autoplay still goes on to one", words: "related recommendations distraction"),
            SettingEntry("downloads", "Download quality"),
            SettingEntry("downloads", "Offline picks", "Videos picked for you that you haven't watched, downloaded ahead so there's always something to watch with no connection", words: "smart auto downloads offline cache train bus"),
            SettingEntry("downloads", "Download on mobile data", "Off waits for Wi-Fi"),
            SettingEntry("privacy", "Incognito", "Nothing you watch or search is kept, and no places are saved, until you turn it off", words: "private secret"),
            SettingEntry("privacy", "Pause history", "Don't keep what you watch while this is on"),
            SettingEntry("privacy", "Keep searches", "Remember what you search for, to find it again"),
            SettingEntry("privacy", "Clear history"),
            SettingEntry("privacy", "Clear searches"),
            SettingEntry("privacy", "Lock Blazix", "Ask for your face, fingerprint or screen lock", words: "app lock password pin biometric face id passcode"),
            SettingEntry("wellbeing", "Time watched", "Charts of each day and week", words: "wellbeing screen time chart"),
            SettingEntry("wellbeing", "Remind me to take a break", words: "wellbeing screen time"),
            SettingEntry("wellbeing", "Daily limit for short videos", words: "wellbeing shorts limit"),
            SettingEntry("wellbeing", "Bedtime reminder", words: "wellbeing sleep night"),
            SettingEntry("data", "Back up everything", "History, likes, follows, playlists, settings and look, in one file"),
            SettingEntry("data", "Back up automatically", "Every day or every week, into the Files app", words: "schedule auto daily weekly"),
            SettingEntry("data", "Restore a backup", "Joined with what is here, so nothing is lost"),
            SettingEntry("data", "Import subscriptions", "From another app, a feed reader, or the service's own data export", words: "takeout export"),
            SettingEntry("data", "Export subscriptions", "The channels you follow, as a file other apps and the service can read", words: "takeout share json csv"),
            SettingEntry("data", "Follow channels by link", "Paste channel links or @handles"),
            SettingEntry("more", "Look & feel", "Theme, colours, player, seek bar, layout and text", words: "theme dark light colour color accent captions tabs"),
            SettingEntry("more", "Account"),
            SettingEntry("more", "Report a bug", "Copy what went wrong, with the app, the phone and the recent log, to send when you want; nothing is ever sent by itself", words: "bug problem report log diagnostics crash error copy"),
            SettingEntry("more", "Check for updates", "Looks for a newer Blazix now", words: "update new version release upgrade download about"),
        ]
        return all
    }

    /// How many Offline picks to keep ready, and the heights to download them at, with what each costs.
    private let pickCounts = [
        Choice(value: Int32(5), title: "5 videos", help: "About 0.5 GB at 480p"),
        Choice(value: Int32(10), title: "10 videos", help: "About 1 GB at 480p"),
        Choice(value: Int32(20), title: "20 videos", help: "About 2 GB at 480p"),
        Choice(value: Int32(30), title: "30 videos", help: "About 3 GB at 480p"),
    ]
    private let shortPickCounts = [
        Choice(value: Int32(10), title: "10 Shorts", help: "About 100 MB at 480p"),
        Choice(value: Int32(20), title: "20 Shorts", help: "About 200 MB at 480p"),
        Choice(value: Int32(30), title: "30 Shorts", help: "About 300 MB at 480p"),
        Choice(value: Int32(50), title: "50 Shorts", help: "About 500 MB at 480p"),
    ]
    private let pickHeights = [
        Choice(value: Int32(360), title: "360p", help: "The smallest, for small screens and little room"),
        Choice(value: Int32(480), title: "480p", help: "Clear on a phone, a good balance"),
        Choice(value: Int32(720), title: "720p", help: "HD, twice the room"),
        Choice(value: Int32(1080), title: "1080p", help: "Full HD, the most room"),
    ]

    /// The month's mobile data budgets, in megabytes; 0 is none.
    private let budgets = [
        Choice(value: Int32(0), title: "Off", help: "Quality follows your settings, however much data videos use"),
        Choice(value: Int32(1024), title: "1 GB", help: "About 10 hours of 360p, or 3 of 720p"),
        Choice(value: Int32(2048), title: "2 GB", help: nil),
        Choice(value: Int32(5120), title: "5 GB", help: nil),
        Choice(value: Int32(10240), title: "10 GB", help: nil),
        Choice(value: Int32(20480), title: "20 GB", help: nil),
        Choice(value: Int32(51200), title: "50 GB", help: nil),
    ]

    /// 5120 MB as "5 GB".
    private func budgetText(_ mb: Int32) -> String { mb % 1024 == 0 ? "\(mb / 1024) GB" : "\(mb) MB" }

    /// Opens the system's save dialog for `file`.
    private func save(_ file: Saving) {
        savedNote = file.done
        saving = file
    }

    private func toggle(_ glyph: Glyph, _ title: String, _ help: String, _ value: Bool, _ change: @escaping (Bool) -> Void) -> some View {
        ToggleRow(title: title, help: help, isOn: Binding(get: { value }, set: change), glyph: glyph)
    }
}

private let qualities: [Choice<Quality>] = [
    Choice(value: Quality.automatic, title: "Auto", help: "The best this device plays smoothly"),
    Choice(value: Quality.p2160, title: "2160p", help: "4K"),
    Choice(value: Quality.p1440, title: "1440p", help: nil),
    Choice(value: Quality.p1080, title: "1080p", help: "Full HD"),
    Choice(value: Quality.p720, title: "720p", help: "HD, a good balance for mobile data"),
    Choice(value: Quality.p480, title: "480p", help: "Saves data"),
    Choice(value: Quality.p360, title: "360p", help: "Saves the most data"),
]

private let speeds: [Float] = [0.25, 0.5, 0.75, 1, 1.25, 1.5, 1.75, 2, 2.5, 3, 4, 5, 6, 8, 10]

/// How video pictures can show, so a clickbait picture doesn't decide what is watched.
private let thumbnailChoices: [Choice<String>] = [
    Choice(value: "normal", title: "As the uploader made them", help: nil),
    Choice(value: "frame", title: "A frame from the video", help: "A still from the middle of each video instead of its picture"),
    Choice(value: "blur", title: "Blurred", help: "Soft enough to read the title first"),
    Choice(value: "hidden", title: "Hidden", help: "No pictures, only the words"),
]

private let leaveChoices: [Choice<LeaveAction>] = [
    Choice(value: LeaveAction.pictureinpicture, title: "Picture in picture", help: "The system's floating video window"),
    Choice(value: LeaveAction.background, title: "Keep playing the sound", help: "With controls on the lock screen"),
    Choice(value: LeaveAction.pause, title: "Pause", help: "Stop when you leave"),
]

private let breaks: [Choice<Int32>] = [Choice(value: Int32(0), title: "Off", help: "Never pause for a break")] +
    [Int32(15), 30, 45, 60, 90, 120].map { Choice(value: $0, title: "Every \($0) minutes", help: "Pause and ask after \($0) minutes of watching") }

/// How long the app can be away before it asks to be unlocked again, in minutes.
private let lockAfterChoices: [Choice<Int32>] = [
    Choice(value: Int32(0), title: "Right away", help: "Every time the app is opened or comes back"),
    Choice(value: Int32(1), title: "1 minute", help: nil),
    Choice(value: Int32(5), title: "5 minutes", help: nil),
    Choice(value: Int32(15), title: "15 minutes", help: nil),
]

/// Daily limits for short videos, in minutes.
private let shortsLimits: [Choice<Int32>] = [Choice(value: Int32(0), title: "Off", help: "Short videos play for as long as you like")] +
    [Int32(15), 30, 45, 60, 90, 120].map { Choice(value: $0, title: "\($0) minutes a day", help: nil) }

/// Hours to be reminded of bedtime at.
private let bedtimes: [Choice<Int32>] = [Choice(value: Int32(-1), title: "Off", help: "Never pause for bedtime")] +
    [Int32(21), 22, 23, 0, 1].map { Choice(value: $0, title: hourText(Int($0)), help: "Until 05:00") }

private let miniPlayers: [Choice<MiniPlayer>] = [
    Choice(value: MiniPlayer.floating, title: "Floating", help: "A small window you can move anywhere; drop it on the tabs to close it"),
    Choice(value: MiniPlayer.docked, title: "Above the tabs", help: "A bar with the title, play and close"),
]

/// Settings › About: the version running, and a look for a newer one now, with the version found under it; Home
/// stops offering a version after Later, but here it always shows.
private struct AboutRows: View {
    @ObservedObject private var updates = UpdateModel.shared

    var body: some View {
        VStack(spacing: 12) {
            CardGroup {
                ValueRow(glyph: .refresh, title: "Check for updates", value: "Blazix \(updates.installed)", help: help) { updates.checkNow() }
            }
            UpdateBanner(always: true)
        }
    }

    private var help: String {
        if let found = updates.found { return "Blazix \(found.versionName) is available" }
        switch updates.step {
        case .checking: return "Looking…"
        case .upToDate: return "You have the newest version"
        case .failed: return "Couldn't reach the website or GitHub. Try again later"
        case .idle: return "Blazix looks once a day by itself"
        }
    }
}

/// A setting that opens a choice: its name, and its current value on the right.
private struct ValueRow: View {
    @Environment(\.colors) private var colors
    let glyph: Glyph
    let title: String
    let value: String?
    var help: String?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                SettingIcon(glyph: glyph)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                    if let help { Text(help).font(TextStyle.caption).foregroundStyle(colors.muted) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .layoutPriority(1)
                // The value is short, such as "720p"; a long one, such as a list of words, is cut so the name keeps its room.
                if let value {
                    Text(value).font(TextStyle.label).foregroundStyle(colors.accent).lineLimit(1).frame(maxWidth: 140, alignment: .trailing)
                }
            }
            .multilineTextAlignment(.leading)
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// The answers to one setting as choice cards; picking one keeps it and closes the sheet.
private struct PickerSheet: View {
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    let picking: Picking

    var body: some View {
        FitScroll {
            VStack(alignment: .leading, spacing: 12) {
                Text(picking.title).font(TextStyle.heading).foregroundStyle(colors.text)
                ForEach(picking.options) { option in
                    ChoiceCard(title: option.title, help: option.help, selected: option.chosen) {
                        option.pick()
                        dismiss()
                    }
                }
            }
            .padding(EdgeInsets(top: 28, leading: 20, bottom: 16, trailing: 20))
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }
}

/// Words and names whose videos, channels and playlists never show: typed in and
/// added, tapped to take away again. Every feed follows at once.
private struct BlockedWordsSheet: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @State private var typed = ""

    var body: some View {
        let words = prefs.current.blockedWords
        FitScroll {
            VStack(alignment: .leading, spacing: 14) {
                Text("Blocked words").font(TextStyle.heading).foregroundStyle(colors.text)
                Text("Videos, channels and playlists with these in their name never show, nor comments with them. Tap one to take it away.")
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                HStack(spacing: 0) {
                    TextField("", text: $typed, prompt: Text("A word or a channel's name").foregroundStyle(colors.faint))
                        .font(TextStyle.body)
                        .foregroundStyle(colors.text)
                        .submitLabel(.done)
                        .onSubmit(add)
                    PrimaryButton(label: "Add", action: add)
                }
                .padding(.leading, 16)
                .padding(.trailing, 6)
                .frame(height: 52)
                .background(colors.raised, in: Capsule())
                let flow = FlowRows(spacing: 8)
                flow {
                    ForEach(words, id: \.self) { word in
                        Chip(label: "\(word)  ×", selected: true) {
                            prefs.update { $0.with(blockedWords: words.filter { $0 != word }) }
                        }
                    }
                }
            }
            .padding(EdgeInsets(top: 28, leading: 20, bottom: 16, trailing: 20))
        }
        .tint(colors.accent)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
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

/// A file for the system's save dialog: its words, its kind and the name it starts with, and what to say once it is saved.
private struct Saving {
    let file: TextFile
    let type: UTType
    let name: String
    let done: String
}

/// How short a marked part can be and still be skipped, in seconds; 0 skips them all.
private let shortestParts: [Choice<Int32>] = [Choice(value: Int32(0), title: "Skip all", help: "Every marked part is skipped or offered, however short")] +
    [Int32(1), 2, 3, 5].map { Choice(value: $0, title: "\($0) s", help: "Parts under \($0) \($0 == 1 ? "second" : "seconds") play through") }

/// How often everything can be backed up by itself, in days.
private let backupEvery: [Choice<Int32>] = [
    Choice(value: Int32(0), title: "Off", help: "Back up only when you ask"),
    Choice(value: Int32(1), title: "Every day", help: "The newest five are kept in the Files app, On My iPhone › Blazix"),
    Choice(value: Int32(7), title: "Every week", help: "The newest five are kept in the Files app, On My iPhone › Blazix"),
]

/// The ways the channels followed can be saved: the list other apps read, or the service's own table.
private let exportChoices: [Choice<String>] = [
    Choice(value: "json", title: "As a list for other apps (JSON)", help: "Most video apps that bring in subscriptions read it"),
    Choice(value: "csv", title: "As the service's own export (CSV)", help: "The same table the service's data export gives"),
]

/// Which file the importer was opened for.
private enum DataImport {
    case restore, subscriptions
}

/// A file of text, such as a backup, for the system's save dialog.
struct TextFile: FileDocument {
    static var readableContentTypes: [UTType] { [.json, .commaSeparatedText, .plainText] }
    var text: String

    init(text: String) {
        self.text = text
    }

    init(configuration: ReadConfiguration) throws {
        text = String(decoding: configuration.file.regularFileContents ?? Data(), as: UTF8.self)
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: Data(text.utf8))
    }
}

/// Follows the channels named in `text`, a file from another app or links pasted, and fills in
/// the names of any known only by their id. What to tell the person.
@MainActor
func followFrom(_ text: String, library: LibraryModel) async -> String {
    var all = Backups.shared.channelsIn(text: text)
    for handle in Backups.shared.handlesIn(text: text) {
        if let id = try? await Services.engine.channels.idOf(handle: handle), !all.contains(where: { $0.id == id }) {
            all.append(SavedChannel(id: id, name: id, picture: nil, at: 0))
        }
    }
    if all.isEmpty { return "No channels found there." }
    let added = library.store.follow(channels: all)
    // Those known only by their id get their names and pictures from their pages.
    var named: [SavedChannel] = []
    for channel in all.filter({ $0.name == $0.id }).prefix(60) {
        if let described = try? await Services.engine.channels.describe(channel: channel) { named.append(described) }
    }
    if !named.isEmpty { library.store.describeChannels(channels: named) }
    switch added {
    case 0: return all.count == 1 ? "You already follow that channel." : "You already follow all \(all.count) of those channels."
    case 1: return "Following 1 new channel."
    default: return "Following \(added) new channels."
    }
}

/// Every kind of part viewers mark to skip, in the order the settings list them.
private let skipKinds: [SkipKind] = [
    SkipKind.sponsor, SkipKind.selfpromotion, SkipKind.interaction, SkipKind.intro, SkipKind.outro,
    SkipKind.preview, SkipKind.hook, SkipKind.filler, SkipKind.offtopic,
]

/// What happens to each kind of marked part, as on Android: skipped as it comes up, offered with a button to
/// skip it, or left to play.
private struct SkipSheet: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors

    private enum Way { case skip, ask, off }

    var body: some View {
        let chosen = prefs.current.sponsorCategories
        let asks = prefs.current.sponsorAsk
        FitScroll {
            VStack(alignment: .leading, spacing: 4) {
                Text("What to skip").font(TextStyle.heading).foregroundStyle(colors.text)
                Text("Parts of videos other viewers marked: skipped as they come up, or a button to skip them, or left to play.")
                    .font(TextStyle.caption).foregroundStyle(colors.muted)
                    .padding(.bottom, 8)
                ForEach(skipKinds, id: \.key) { kind in
                    let on = chosen.contains(kind.key)
                    let asking = on && asks.contains(kind.key)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(kind.title).font(TextStyle.title).foregroundStyle(colors.text)
                        Text(kind.help).font(TextStyle.caption).foregroundStyle(colors.muted)
                        HStack(spacing: 8) {
                            Chip(label: "Skip", selected: on && !asking) { set(kind.key, .skip) }
                            Chip(label: "Ask", selected: asking) { set(kind.key, .ask) }
                            Chip(label: "Off", selected: !on) { set(kind.key, .off) }
                        }
                        .padding(.top, 6)
                    }
                    .padding(.vertical, 10)
                }
            }
            .padding(EdgeInsets(top: 28, leading: 20, bottom: 16, trailing: 20))
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }

    /// Off isn't among the kinds skipped; Ask is among them and among those that ask first; Skip among them only.
    private func set(_ key: String, _ way: Way) {
        prefs.update { now in
            let skipped = now.sponsorCategories.filter { $0 != key } + (way == .off ? [] : [key])
            let asked = now.sponsorAsk.filter { $0 != key } + (way == .ask ? [key] : [])
            return now.with(sponsorCategories: skipped, sponsorAsk: asked)
        }
    }
}

/// Quiet hours for new video alerts, as on Android: on or off, and from which hour until which, an hour at
/// a time. Alerts found in them wait, and come together once they end.
private struct QuietHoursSheet: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors

    var body: some View {
        let current = prefs.current
        let on = current.quietFrom >= 0
        FitScroll {
            VStack(alignment: .leading, spacing: 12) {
                Text("Quiet hours").font(TextStyle.heading).foregroundStyle(colors.text)
                Text("New video alerts found in these hours wait, and come together once they end, as one alert saying how many when there are several.")
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                ToggleRow(
                    title: "Quiet hours",
                    help: on ? "From \(hourText(Int(current.quietFrom))) until \(hourText(Int(current.quietTo)))" : "Alerts show as soon as they are found",
                    isOn: Binding(get: { on }, set: { now in
                        prefs.update { $0.with(quietFrom: now ? QuietHours.shared.FROM : -1, quietTo: now ? QuietHours.shared.TO : $0.quietTo) }
                    }),
                    glyph: .moon
                )
                if on {
                    hours("From", current.quietFrom, except: current.quietTo) { hour in prefs.update { $0.with(quietFrom: hour) } }
                    hours("Until", current.quietTo, except: current.quietFrom) { hour in prefs.update { $0.with(quietTo: hour) } }
                }
            }
            .padding(EdgeInsets(top: 28, leading: 20, bottom: 16, trailing: 20))
        }
        .tint(colors.accent)
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }

    /// The hours of the day as chips in a row, brought to `hour`, which is picked; `except` can't be, so the two ends never meet.
    private func hours(_ title: String, _ hour: Int32, except: Int32, pick: @escaping (Int32) -> Void) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
            ScrollViewReader { reader in
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach((Int32(0)...Int32(23)).filter { $0 != except }, id: \.self) { each in
                            Chip(label: hourText(Int(each)), selected: each == hour) { pick(each) }.id(each)
                        }
                    }
                    .padding(.horizontal, 20)
                }
                .padding(.horizontal, -20)
                .onAppear { reader.scrollTo(hour, anchor: .center) }
            }
        }
    }
}

/// What feeds leave out at the person's word, each with a way to show it again.
private struct HiddenSheet: View {
    @EnvironmentObject private var library: LibraryModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    @State private var names: [String: String] = [:]

    var body: some View {
        let channels = library.state.hiddenChannels
        let videos = library.state.hiddenVideos
        FitScroll {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("Hidden from feeds").font(TextStyle.heading).foregroundStyle(colors.text)
                    Spacer()
                    HeaderTextButton("Show all") {
                        library.store.unhideAll()
                        dismiss()
                    }
                }
                if !channels.isEmpty { Text("Channels").font(TextStyle.title).foregroundStyle(colors.text) }
                ForEach(channels, id: \.self) { id in
                    row(picture: nil, name: names[id] ?? id) { library.store.unhideChannel(channelId: id) }
                }
                if !videos.isEmpty { Text("Videos").font(TextStyle.title).foregroundStyle(colors.text).padding(.top, 6) }
                ForEach(videos, id: \.self) { id in
                    row(picture: URL(string: "https://i.ytimg.com/vi/\(id)/mqdefault.jpg"), name: nil) { library.store.unhideVideo(id: id) }
                }
            }
            .padding(EdgeInsets(top: 28, leading: 20, bottom: 16, trailing: 20))
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
        .task {
            for id in library.state.hiddenChannels.prefix(30) {
                if let page = try? await Services.engine.channels.get(id: id) { names[id] = page.name }
            }
        }
    }

    private func row(picture: URL?, name: String?, show: @escaping () -> Void) -> some View {
        HStack(spacing: 12) {
            if let picture { Thumbnail(url: picture, radius: Corners.small).frame(width: 112, height: 63) }
            Text(name ?? "").font(TextStyle.label).foregroundStyle(colors.text).lineLimit(1)
            Spacer(minLength: 0)
            HeaderTextButton("Show again", action: show)
        }
    }
}

/// One setting as search finds it: its section, its name, its help line and other words people may use for it.
private struct SettingEntry {
    let section: String
    let title: String
    let help: String
    let words: String

    init(_ section: String, _ title: String, _ help: String = "", words: String = "") {
        self.section = section
        self.title = title
        self.help = help
        self.words = words
    }

    /// True when every word typed is in its name, help line or other words.
    func matches(_ query: String) -> Bool {
        let text = "\(title) \(help) \(words)".lowercased()
        return query.lowercased().split(separator: " ").allSatisfy { text.contains($0) }
    }
}
