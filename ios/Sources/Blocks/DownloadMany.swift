import BlazixCore
import SwiftUI

/// Downloads many videos at once, as on Android: a whole playlist, or a channel's latest so many. The list is read
/// when a quality is picked, then each video not on the phone already goes into the usual downloads, at the
/// download quality set or as sound only. For `songs`, an album's or a music playlist's, it speaks of songs, and
/// the sound alone comes first.
struct DownloadManySheet: View {
    @EnvironmentObject private var downloads: DownloadsModel
    @EnvironmentObject private var prefs: PreferencesModel
    @Environment(\.colors) private var colors
    @Environment(\.dismiss) private var dismiss
    /// What is downloaded, as the title says it: "Download the latest from …".
    let name: String
    let load: () async -> [ItemVideo]
    /// How many of the latest to download, for a channel; nil for all of a playlist.
    var counts: [Int]? = nil
    var songs = false
    @State private var count: Int?
    @State private var working = false

    var body: some View {
        let best = prefs.current.downloadQuality.maxHeight?.int32Value
        FitScroll {
            VStack(alignment: .leading, spacing: 0) {
                Text("Download \(name)")
                    .font(TextStyle.heading)
                    .foregroundStyle(colors.text)
                    .lineLimit(2)
                    .padding(.horizontal, 20)
                Text(working ? (songs ? "Getting the list of songs…" : "Getting the list of videos…") : (songs ? "Each is kept inside Blazix, to listen to with no connection. Any already downloaded are left as they are." : "Each is kept inside Blazix, to watch with no connection. Any already downloaded are left as they are."))
                    .font(TextStyle.caption)
                    .foregroundStyle(colors.muted)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 4)
                if let counts {
                    HStack(spacing: 8) {
                        ForEach(counts, id: \.self) { n in
                            Chip(label: "Latest \(n)", selected: (count ?? counts.first) == n) { count = n }
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 8)
                }
                if songs { soundRow }
                row(best.map { "\($0)p" } ?? "Best available", "From your download settings") { start(maxHeight: best ?? 0, audioOnly: false) }
                if !songs { soundRow }
            }
            .padding(.top, 24)
            .padding(.bottom, 12)
        }
        // Rises only as high as what it holds, as every sheet does.
        .fitsSheet(colors.surface)
    }

    private var soundRow: some View {
        row("Sound only", songs ? "Best for music, the smallest of all" : "For listening, the smallest of all") { start(maxHeight: 0, audioOnly: true) }
    }

    private func row(_ title: String, _ help: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                LineIcon(.offline, size: 20).foregroundStyle(colors.accent)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(Typeface.sans(14, weight: 600)).foregroundStyle(colors.text)
                    Text(help).font(TextStyle.caption).foregroundStyle(colors.muted)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 13)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(working)
        .opacity(working ? 0.5 : 1)
    }

    private func start(maxHeight: Int32, audioOnly: Bool) {
        guard !working else { return }
        working = true
        let wanted = count ?? counts?.first
        Task { @MainActor in
            let all = await load().filter { !$0.isLive }
            let chosen = wanted.map { Array(all.prefix($0)) } ?? all
            let have = Set(downloads.items.map(\.id))
            let fresh = chosen.filter { !have.contains("\($0.id)") }
            for video in fresh { downloads.downloads.add(video: video, maxHeight: maxHeight, audioOnly: audioOnly) }
            Diagnostics.shared.info(area: "downloads", text: "\(fresh.count) \(songs ? "songs" : "videos") added at once, \(chosen.count - fresh.count) already there")
            dismiss()
        }
    }
}
