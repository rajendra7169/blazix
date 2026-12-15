import BlazixCore
import SwiftUI

/// Newer versions of Blazix. An app put on the iPhone by hand can't update itself, so this only says when one is
/// out, with what's new, and opens its download page. It looks once a day as the app opens, and when asked in
/// Settings, on the website first and then GitHub, GitLab and Codeberg, as Android does ([UpdateFinder]).
@MainActor
final class UpdateModel: ObservableObject {
    static let shared = UpdateModel()

    enum Step { case idle, checking, upToDate, failed }

    /// The newer version found, while there is one.
    @Published private(set) var found: AppRelease?
    /// True after Later: it doesn't pop up by itself, Settings and the account page still show it.
    @Published private(set) var hidden = false
    @Published private(set) var step: Step = .idle
    /// True once the account page asked to see the version found: its card shows even after Later.
    @Published private(set) var asked = false
    /// True once Update opened the version's page: the card waits for the next time the app opens.
    @Published private(set) var pageOpened = false

    /// Whether the update card is on screen: a version found, not put off with Later, or asked for.
    var prompting: Bool { found != nil && (asked || (!hidden && !pageOpened)) }

    /// The version running now, such as 1.0.0, and its build number.
    let installed: String
    private let build: Int32
    private let finder = UpdateFinder()
    private let defaults = UserDefaults.standard

    private init() {
        let info = Bundle.main.infoDictionary
        installed = info?["CFBundleShortVersionString"] as? String ?? "0"
        build = Int32(info?["CFBundleVersion"] as? String ?? "") ?? 0
        // The version found on an earlier day shows again at once, unless it is installed by now.
        if let text = defaults.string(forKey: Self.keptKey), let release = UpdateFeeds.shared.fromKept(text: text) {
            if UpdateRules.shared.isNewer(release: release, installedName: installed, installedCode: build) {
                found = release
                hidden = !UpdateRules.shared.offer(release: release, laterVersion: defaults.string(forKey: Self.laterKey))
            } else {
                defaults.removeObject(forKey: Self.keptKey)
            }
        }
    }

    /// Looks by itself, as the app opens, at most once a day; the look, to wait for, when one started.
    @discardableResult
    func lookIfDue() -> Task<Void, Never>? {
        let last = Int64(defaults.double(forKey: Self.lastLookKey))
        guard UpdateRules.shared.due(lastCheckedMs: last, nowMs: Self.nowMs) else { return nil }
        return Task { await look(manual: false) }
    }

    /// From the account page: shows the card for the version found, or looks now and shows it if one is found.
    func ask() {
        asked = true
        pageOpened = false
        if found == nil { checkNow() }
    }

    /// Update opened the version's page: the card goes until the app opens again.
    func openedPage() {
        asked = false
        pageOpened = true
    }

    /// Looks now, from Settings: a version found shows again even after Later.
    func checkNow() {
        Task { await look(manual: true) }
    }

    /// Leaves the version found alone until a newer one comes out.
    func later() {
        guard let found else { return }
        defaults.set(found.versionName, forKey: Self.laterKey)
        hidden = true
        asked = false
    }

    /// The download page of the version found: its own page, or the releases page.
    var page: URL? {
        URL(string: found?.page ?? UpdateFeeds.shared.RELEASES_PAGE)
    }

    private func look(manual: Bool) async {
        guard step != .checking else { return }
        step = .checking
        let language = Locale.preferredLanguages.first ?? "en"
        let release = try? await finder.latest(platform: UpdatePlatform.iphone, language: language, website: nil, allowHttp: false)
        // Nobody answering, as with no connection as the app opens, is tried again in an hour, not a day.
        let now = Self.nowMs
        defaults.set(Double(release != nil ? now : now - UpdateRules.shared.CHECK_EVERY_MS + Self.retryMs), forKey: Self.lastLookKey)
        guard let release else {
            step = manual && found == nil ? .failed : .idle
            if found == nil { asked = false }
            return
        }
        if UpdateRules.shared.isNewer(release: release, installedName: installed, installedCode: build) {
            defaults.set(UpdateFeeds.shared.toWebsiteJson(release: release), forKey: Self.keptKey)
            found = release
            hidden = !manual && !UpdateRules.shared.offer(release: release, laterVersion: defaults.string(forKey: Self.laterKey))
            step = .idle
        } else {
            defaults.removeObject(forKey: Self.keptKey)
            found = nil
            asked = false
            step = manual ? .upToDate : .idle
        }
    }

    private static var nowMs: Int64 { Int64(Date().timeIntervalSince1970 * 1000) }
    private static let retryMs: Int64 = 60 * 60 * 1000
    private static let keptKey = "updates.release"
    private static let laterKey = "updates.later"
    private static let lastLookKey = "updates.lastLook"
}

/// A newer version of Blazix: what's new, and Download or Later. It moves only as something changes.
struct UpdateBanner: View {
    @ObservedObject private var updates = UpdateModel.shared
    @Environment(\.colors) private var colors
    @Environment(\.openURL) private var openURL
    @State private var expanded = false
    /// True in Settings, where it shows even after Later.
    var always = false

    var body: some View {
        if let release = updates.found, always || !updates.hidden {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 12) {
                    LineIcon(.refresh, size: 22).foregroundStyle(colors.accent)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Blazix \(release.versionName) is available").font(TextStyle.title).foregroundStyle(colors.text)
                        Text("You have \(updates.installed)").font(TextStyle.caption).foregroundStyle(colors.muted)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                if !release.notes.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("What's new").font(TextStyle.label).foregroundStyle(colors.text)
                        Text(release.notes)
                            .font(TextStyle.body)
                            .foregroundStyle(colors.muted)
                            .lineLimit(expanded ? nil : 5)
                            .fixedSize(horizontal: false, vertical: true)
                        if release.notes.count > 280 || release.notes.split(separator: "\n").count > 5 {
                            Button(expanded ? "Less" : "More") { expanded.toggle() }
                                .font(TextStyle.label)
                                .foregroundStyle(colors.accent)
                                .buttonStyle(.plain)
                        }
                    }
                }
                Text("Download it, then install it the way you installed Blazix.").font(TextStyle.caption).foregroundStyle(colors.muted)
                HStack(spacing: 8) {
                    Spacer(minLength: 0)
                    if !always || !updates.hidden {
                        Button("Later") { updates.later() }
                            .font(TextStyle.label)
                            .foregroundStyle(colors.muted)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .buttonStyle(PressStyle())
                    }
                    PrimaryButton(label: "Download") {
                        if let page = updates.page { openURL(page) }
                    }
                }
            }
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(colors.surface, in: RoundedRectangle(cornerRadius: Corners.card, style: .continuous))
        }
    }
}
