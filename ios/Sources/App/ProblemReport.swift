import AVFoundation
import BlazixCore
import SwiftUI
import UIKit

/// The app and the device, for the problem report and the line the notes start with.
enum DeviceAbout {
    /// This build's version, such as "0.0.1 (1)".
    static var version: String {
        let info = Bundle.main.infoDictionary
        let short = info?["CFBundleShortVersionString"] as? String ?? "?"
        let build = info?["CFBundleVersion"] as? String ?? "?"
        return "\(short) (\(build))"
    }

    /// The iPhone's model id, such as "iPhone16,1", which says the exact model.
    static var model: String {
        var info = utsname()
        uname(&info)
        return withUnsafeBytes(of: &info.machine) { raw in String(decoding: raw.prefix { $0 != 0 }, as: UTF8.self) }
    }

    /// The line the notes begin with as the app starts.
    @MainActor static var line: String {
        "Blazix \(version) on iOS \(UIDevice.current.systemVersion), \(model)"
    }

    /// Starts keeping the notes, before anything else runs, with what would end the app noted too.
    @MainActor static func startNotes() {
        SystemWatch.markStart()
        let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Blazix", isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        Diagnostics.shared.keepIn(folder: folder.path, about: line)
        // The screen stopping to answer touches is noted, from the engine, which asks the main thread every second.
        Diagnostics.shared.watchFreezes(onMain: { block in DispatchQueue.main.async { block() } })
        catchExceptions()
        SystemWatch.start()
    }

    /// An Objective-C exception that would end the app is noted, with where it happened, before it goes.
    nonisolated private static func catchExceptions() {
        NSSetUncaughtExceptionHandler { exception in
            let trace = exception.callStackSymbols.prefix(15).joined(separator: " | ")
            Diagnostics.shared.crashed(what: "\(exception.name.rawValue): \(exception.reason ?? "") | \(trace)")
        }
    }

    /// The device's lines of the report, in Android's order.
    @MainActor static func lines() -> [(String, String)] {
        var out: [(String, String)] = []
        out.append(("App", "Blazix \(version) (\(Bundle.main.bundleIdentifier ?? "?"))"))
        out.append(("Device", "\(model), iOS \(UIDevice.current.systemVersion)"))
        let screen = UIScreen.main
        out.append(("Screen", "\(Int(screen.bounds.width))×\(Int(screen.bounds.height)) pt at \(Int(screen.scale))x"))
        let home = URL(fileURLWithPath: NSHomeDirectory())
        if let free = (try? home.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey]))?.volumeAvailableCapacityForImportantUsage {
            out.append(("Storage free", "\(free >> 20) MB"))
        }
        out.append(("Memory", "\(ProcessInfo.processInfo.physicalMemory >> 20) MB in all"))
        out.append(("Language and region", Locale.current.identifier))
        out.append(("Video", AVPlayer.eligibleForHDRPlayback ? "HDR plays on this iPhone" : "no HDR on this iPhone"))
        return out
    }
}

/// The whole problem report: what the device is, what the app holds and how it is set, then everything
/// noted. No cookies, account names, search words or blocked words.
@MainActor
func problemReport(prefs: Preferences, appearance: Appearance, library: LibraryState, downloads: [DownloadItem], signedIn: Bool, kind: String?, happened: String) -> String {
    var about = DeviceAbout.lines()
    let network = NetworkState.shared
    about.append(("Connection now", !network.online ? "offline" : network.expensive ? "mobile data or a metered network" : "Wi-Fi or unmetered"))
    about.append(("Signed in", signedIn ? "yes" : "no"))
    about.append(("Settings", ReportAbout.shared.settings(prefs: prefs)))
    about.append(("Look", ReportAbout.shared.look(appearance: appearance)))
    about.append(("Library", ReportAbout.shared.library(library: library)))
    about.append(("Downloads", ReportAbout.shared.downloads(items: downloads)))
    about.append(("Casting", ReportAbout.shared.casting(casting: CastModel.shared.casting)))
    let text = Diagnostics.shared.report(about: Dictionary(about, uniquingKeysWith: { first, _ in first }), kind: kind, happened: happened)
    return inOrder(text, about)
}

/// The engine gets the device's lines as a dictionary, which comes back in any order, so they are put
/// back in the order Android gives them: they stand between the report's first line and its counts.
private func inOrder(_ text: String, _ about: [(String, String)]) -> String {
    guard let top = text.range(of: "\n\n"), let counts = text.range(of: "\nSince the app opened:", range: top.upperBound..<text.endIndex) else { return text }
    let lines = about.map { "\($0.0): \($0.1.replacingOccurrences(of: "\n", with: " "))\n" }.joined()
    return String(text[..<top.upperBound]) + lines + String(text[counts.lowerBound...])
}

/// How many notes there are and how many of them are problems, read from the report's own count.
func noteCounts(_ report: String) -> (all: Int, problems: Int) {
    guard let start = report.range(of: "What went wrong, by area ("), let end = report.range(of: " notes)", range: start.upperBound..<report.endIndex) else { return (0, 0) }
    let parts = report[start.upperBound..<end.lowerBound].components(separatedBy: " of ")
    guard parts.count == 2, let problems = Int(parts[0]), let all = Int(parts[1]) else { return (0, 0) }
    return (all, problems)
}

/// The one-tap answers to "what's wrong?": the same words as the engine's Diagnostics.PROBLEM_KINDS.
private let problemKinds = ["Video won't play", "No sound", "Stops or buffers", "A page won't load", "App closes or freezes", "Something else"]

/// Report a bug: what went wrong (picked and optional words), how much is noted, and the whole report to copy at
/// once or share, or the notes to clear. Everything stays on the phone until the person sends it themselves.
struct ReportSheet: View {
    @EnvironmentObject private var prefs: PreferencesModel
    @EnvironmentObject private var library: LibraryModel
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var account: AccountModel
    @EnvironmentObject private var theme: ThemeModel
    @Environment(\.colors) private var colors
    @State private var copied = false
    @State private var kind: String?
    @State private var happened = ""
    @State private var counts: (all: Int, problems: Int) = (0, 0)

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Report a bug").font(TextStyle.heading).foregroundStyle(colors.text)
            Text("Pick what went wrong, then say what happened if you like. The report also holds the app and phone versions, the language, what the app was doing, and the recent log: \(counts.all) notes, \(counts.problems) of them problems. Nothing is ever sent by itself, and nothing private is in it.")
                .font(TextStyle.caption)
                .foregroundStyle(colors.muted)
                .fixedSize(horizontal: false, vertical: true)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(problemKinds, id: \.self) { label in
                        let on = kind == label
                        Button {
                            kind = on ? nil : label
                            copied = false
                        } label: {
                            Text(label)
                                .font(TextStyle.label)
                                .foregroundStyle(on ? colors.accent : colors.muted)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .overlay(Capsule().strokeBorder(on ? colors.accent : colors.muted.opacity(0.5), lineWidth: 1))
                                .contentShape(Capsule())
                        }
                        .buttonStyle(PressStyle())
                    }
                }
            }
            TextField("What were you doing when it happened? (optional)", text: $happened, axis: .vertical)
                .lineLimit(3...6)
                .font(TextStyle.body)
                .foregroundStyle(colors.text)
                .padding(14)
                .background(colors.raised, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            PrimaryButton(label: copied ? "Copied" : "Copy report") {
                UIPasteboard.general.string = report()
                copied = true
            }
            Button { openShareSheet(text: report()) } label: {
                Text("Share the report").font(TextStyle.label).foregroundStyle(colors.accent).padding(.vertical, 6).contentShape(Capsule())
            }
            .buttonStyle(PressStyle())
            Button {
                Diagnostics.shared.clear()
                copied = false
                recount()
            } label: {
                Text("Clear the notes").font(TextStyle.label).foregroundStyle(colors.muted).padding(.vertical, 6).contentShape(Capsule())
            }
            .buttonStyle(PressStyle())
        }
        .padding(EdgeInsets(top: 24, leading: 20, bottom: 24, trailing: 20))
        .frame(maxWidth: .infinity, alignment: .leading)
        .fitsSheet(colors.surface)
        .onAppear { recount() }
    }

    private func report() -> String {
        problemReport(prefs: prefs.current, appearance: theme.appearance, library: library.state, downloads: downloads.items, signedIn: account.account != nil, kind: kind, happened: happened)
    }

    private func recount() {
        counts = noteCounts(Diagnostics.shared.report(about: [:], kind: nil, happened: ""))
    }
}
