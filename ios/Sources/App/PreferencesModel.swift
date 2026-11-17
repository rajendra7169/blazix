import BlazixCore
import SwiftUI

/// The person's settings from the shared store. Views redraw when they change.
@MainActor
final class PreferencesModel: ObservableObject {
    let store = PreferencesStore()
    private var watching: KotlinAutoCloseable?

    @Published private(set) var current: Preferences {
        // Kept in step before any screen redraws for the change, for what makes cards without the settings at hand.
        willSet { Focus.countsHidden = newValue.hideCounts }
    }

    init() {
        current = store.current
        Focus.countsHidden = current.hideCounts
        watching = store.watch { [weak self] next in
            Task { @MainActor in self?.current = next }
        }
    }

    deinit { watching?.close() }

    /// Saves a change at once, so a switch moves with the finger.
    func update(_ change: (Preferences) -> Preferences) {
        let next = change(current)
        current = next
        store.update { _ in next }
    }
}

/// Focus in Settings, as read where cards and rows are made away from the settings: no view, like or
/// subscriber counts anywhere while Hide counts is on. Kept in step by the settings themselves.
enum Focus {
    static var countsHidden = false
}

extension Preferences {
    /// A copy with some settings changed, the Swift way to call Kotlin's copy.
    func with(
        autoplay: Bool? = nil,
        qualityOnWifi: Quality? = nil,
        qualityOnMobile: Quality? = nil,
        speed: Float? = nil,
        captions: Bool? = nil,
        resume: Bool? = nil,
        seekSeconds: Int32? = nil,
        onLeave: LeaveAction? = nil,
        miniPlayer: MiniPlayer? = nil,
        originalAudio: Bool? = nil,
        evenVolume: Bool? = nil,
        shortsInFeeds: Bool? = nil,
        previews: Bool? = nil,
        previewsOnMobile: Bool? = nil,
        blockedWords: [String]? = nil,
        hideMembersOnly: Bool? = nil,
        skipSponsors: Bool? = nil,
        sponsorCategories: [String]? = nil,
        dislikes: Bool? = nil,
        downloadQuality: Quality? = nil,
        downloadOnMobile: Bool? = nil,
        pauseHistory: Bool? = nil,
        keepSearches: Bool? = nil,
        breakMinutes: Int32? = nil,
        hideWatched: Bool? = nil,
        shortsAutoAdvance: Bool? = nil,
        holdSpeed: Float? = nil,
        captionLanguage: String?? = nil,
        uploadAlerts: Bool? = nil,
        saveBattery: Bool? = nil,
        dataBudgetMb: Int32? = nil,
        incognito: Bool? = nil,
        offlinePicks: Bool? = nil,
        offlinePicksCount: Int32? = nil,
        offlinePicksHeight: Int32? = nil,
        offlinePicksWifiOnly: Bool? = nil,
        homeContinueWatching: Bool? = nil,
        offlineList: Bool? = nil,
        buttonsJump: Bool? = nil,
        backgroundOnlyWithHeadphones: Bool? = nil,
        channelSpeeds: [String: KotlinFloat]? = nil,
        autoSpeed: Bool? = nil,
        sponsorAsk: [String]? = nil,
        sponsorOffChannels: [String]? = nil,
        dearrow: Bool? = nil,
        calmTitles: Bool? = nil,
        skipSilence: Bool? = nil,
        hideCounts: Bool? = nil,
        hideComments: Bool? = nil,
        hideUpNext: Bool? = nil,
        thumbnails: String? = nil,
        startTab: String? = nil,
        shortsLimitMinutes: Int32? = nil,
        bedtime: Int32? = nil,
        appLock: Bool? = nil,
        lockAfter: Int32? = nil,
        pitchFollowsSpeed: Bool? = nil,
        pitchSemitones: Int32? = nil,
        quietFrom: Int32? = nil,
        quietTo: Int32? = nil,
        autoBackupDays: Int32? = nil,
        originalTitles: Bool? = nil,
        sponsorMinSeconds: Int32? = nil,
        togetherName: String? = nil,
        hdrVideo: Bool? = nil,
        offlineShortPicks: Bool? = nil,
        offlineShortPicksCount: Int32? = nil
    ) -> Preferences {
        doCopy(
            autoplay: autoplay ?? self.autoplay,
            qualityOnWifi: qualityOnWifi ?? self.qualityOnWifi,
            qualityOnMobile: qualityOnMobile ?? self.qualityOnMobile,
            speed: speed ?? self.speed,
            captions: captions ?? self.captions,
            resume: resume ?? self.resume,
            seekSeconds: seekSeconds ?? self.seekSeconds,
            onLeave: onLeave ?? self.onLeave,
            miniPlayer: miniPlayer ?? self.miniPlayer,
            originalAudio: originalAudio ?? self.originalAudio,
            evenVolume: evenVolume ?? self.evenVolume,
            shortsInFeeds: shortsInFeeds ?? self.shortsInFeeds,
            previews: previews ?? self.previews,
            previewsOnMobile: previewsOnMobile ?? self.previewsOnMobile,
            blockedWords: blockedWords ?? self.blockedWords,
            hideMembersOnly: hideMembersOnly ?? self.hideMembersOnly,
            skipSponsors: skipSponsors ?? self.skipSponsors,
            sponsorCategories: sponsorCategories ?? self.sponsorCategories,
            dislikes: dislikes ?? self.dislikes,
            downloadQuality: downloadQuality ?? self.downloadQuality,
            downloadOnMobile: downloadOnMobile ?? self.downloadOnMobile,
            pauseHistory: pauseHistory ?? self.pauseHistory,
            keepSearches: keepSearches ?? self.keepSearches,
            breakMinutes: breakMinutes ?? self.breakMinutes,
            hideWatched: hideWatched ?? self.hideWatched,
            shortsAutoAdvance: shortsAutoAdvance ?? self.shortsAutoAdvance,
            holdSpeed: holdSpeed ?? self.holdSpeed,
            captionLanguage: captionLanguage ?? self.captionLanguage,
            uploadAlerts: uploadAlerts ?? self.uploadAlerts,
            saveBattery: saveBattery ?? self.saveBattery,
            dataBudgetMb: dataBudgetMb ?? self.dataBudgetMb,
            incognito: incognito ?? self.incognito,
            offlinePicks: offlinePicks ?? self.offlinePicks,
            offlinePicksCount: offlinePicksCount ?? self.offlinePicksCount,
            offlinePicksHeight: offlinePicksHeight ?? self.offlinePicksHeight,
            offlinePicksWifiOnly: offlinePicksWifiOnly ?? self.offlinePicksWifiOnly,
            homeContinueWatching: homeContinueWatching ?? self.homeContinueWatching,
            offlineList: offlineList ?? self.offlineList,
            buttonsJump: buttonsJump ?? self.buttonsJump,
            backgroundOnlyWithHeadphones: backgroundOnlyWithHeadphones ?? self.backgroundOnlyWithHeadphones,
            channelSpeeds: channelSpeeds ?? self.channelSpeeds,
            autoSpeed: autoSpeed ?? self.autoSpeed,
            sponsorAsk: sponsorAsk ?? self.sponsorAsk,
            sponsorOffChannels: sponsorOffChannels ?? self.sponsorOffChannels,
            dearrow: dearrow ?? self.dearrow,
            calmTitles: calmTitles ?? self.calmTitles,
            skipSilence: skipSilence ?? self.skipSilence,
            hideCounts: hideCounts ?? self.hideCounts,
            hideComments: hideComments ?? self.hideComments,
            hideUpNext: hideUpNext ?? self.hideUpNext,
            thumbnails: thumbnails ?? self.thumbnails,
            startTab: startTab ?? self.startTab,
            shortsLimitMinutes: shortsLimitMinutes ?? self.shortsLimitMinutes,
            bedtime: bedtime ?? self.bedtime,
            appLock: appLock ?? self.appLock,
            lockAfter: lockAfter ?? self.lockAfter,
            pitchFollowsSpeed: pitchFollowsSpeed ?? self.pitchFollowsSpeed,
            pitchSemitones: pitchSemitones ?? self.pitchSemitones,
            quietFrom: quietFrom ?? self.quietFrom,
            quietTo: quietTo ?? self.quietTo,
            autoBackupDays: autoBackupDays ?? self.autoBackupDays,
            originalTitles: originalTitles ?? self.originalTitles,
            sponsorMinSeconds: sponsorMinSeconds ?? self.sponsorMinSeconds,
            togetherName: togetherName ?? self.togetherName,
            hdrVideo: hdrVideo ?? self.hdrVideo,
            offlineShortPicks: offlineShortPicks ?? self.offlineShortPicks,
            offlineShortPicksCount: offlineShortPicksCount ?? self.offlineShortPicksCount
        )
    }
}
