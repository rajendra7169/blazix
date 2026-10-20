import BlazixCore
import Foundation

/// Backing up by itself on the iPhone, as on Android: every day or every week, the same file "Back up
/// everything" makes is written into the app's own folder, which the Files app shows under On My iPhone ›
/// Blazix, named by its date, and only the newest five made this way are kept there. It backs up whenever
/// the app comes to the front and one is due.
@MainActor
enum AutoBackup {
    /// Where the backups are kept: the app's own folder, as the Files app shows it.
    static var folder: URL { FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0] }

    /// Backs up when one is due, or at once with `now`, as when it has just been turned on. True when a backup was made.
    @discardableResult
    static func backUp(library: LibraryStore, preferences: PreferencesStore, appearance: AppearanceStore, now: Bool = false) -> Bool {
        let every = preferences.current.autoBackupDays
        let today = localDay()
        guard every > 0, now || AutoBackups.shared.isDue(lastDay: lastDay, today: today, everyDays: every) else { return false }
        let made = Int64(Date().timeIntervalSince1970 * 1000)
        let text = Backups.shared.export(library: library, preferences: preferences, appearance: appearance, made: made)
        do {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try Data(text.utf8).write(to: folder.appendingPathComponent(AutoBackups.shared.fileName(day: today)), options: .atomic)
        } catch {
            Diagnostics.shared.warn(area: "app", text: "backing up by itself failed: \(error.localizedDescription)")
            return false
        }
        UserDefaults.standard.set(Int(today), forKey: lastDayKey)
        // Only the newest five made this way stay; any other file there is left alone.
        let names = (try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? []
        for old in AutoBackups.shared.toLetGo(names: names, keep: AutoBackups.shared.KEPT) {
            try? FileManager.default.removeItem(at: folder.appendingPathComponent(old))
        }
        Diagnostics.shared.info(area: "app", text: "backed up by itself")
        return true
    }

    /// The local day the last backup was made, or -1 for none yet.
    static var lastDay: Int64 {
        UserDefaults.standard.object(forKey: lastDayKey) == nil ? -1 : Int64(UserDefaults.standard.integer(forKey: lastDayKey))
    }

    /// What the setting's row says under it, backing up every `every` days.
    static func status(every: Int32) -> String {
        guard every > 0 else { return "Every day or every week, into the Files app" }
        return "\(AutoBackups.shared.lastText(lastDay: lastDay, today: localDay())). In the Files app, On My iPhone › Blazix"
    }

    private static let lastDayKey = "autoBackup.lastDay"
}
