import AVFoundation
import BlazixCore
import UIKit

/// What the iPhone itself does that can explain a problem, noted for the report: running short of memory,
/// getting hot, Low Power Mode, the sound being taken by a call or another app, and headphones going.
@MainActor
enum SystemWatch {
    private static var watching: [NSObjectProtocol] = []
    /// Whether the phone was last noted as hot, so cooling down again is noted once.
    private static var hot = false

    static func start() {
        guard watching.isEmpty else { return }
        let center = NotificationCenter.default
        watching.append(center.addObserver(forName: UIApplication.didReceiveMemoryWarningNotification, object: nil, queue: .main) { _ in
            Diagnostics.shared.warn(area: "app", text: "the phone is short of memory")
        })
        watching.append(center.addObserver(forName: ProcessInfo.thermalStateDidChangeNotification, object: nil, queue: .main) { _ in
            let state = ProcessInfo.processInfo.thermalState
            Task { @MainActor in heat(state) }
        })
        watching.append(center.addObserver(forName: .NSProcessInfoPowerStateDidChange, object: nil, queue: .main) { _ in
            let on = ProcessInfo.processInfo.isLowPowerModeEnabled
            Diagnostics.shared.info(area: "app", text: "Low Power Mode \(on ? "on" : "off")")
        })
        watching.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { note in
            let kind = (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt).flatMap(AVAudioSession.InterruptionType.init(rawValue:))
            let options = (note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt).map(AVAudioSession.InterruptionOptions.init(rawValue:)) ?? []
            switch kind {
            case .began:
                Diagnostics.shared.info(area: "playback", text: "sound interrupted (by a call or another app)")
            case .ended:
                Diagnostics.shared.info(area: "playback", text: "sound back, \(options.contains(.shouldResume) ? "resumes" : "stays paused")")
            default:
                break
            }
        })
        watching.append(center.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { note in
            let reason = (note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt).flatMap(AVAudioSession.RouteChangeReason.init(rawValue:))
            if reason == .oldDeviceUnavailable {
                Diagnostics.shared.info(area: "playback", text: "headphones or speaker disconnected")
            }
        })
    }

    private static func heat(_ state: ProcessInfo.ThermalState) {
        switch state {
        case .serious, .critical:
            hot = true
            Diagnostics.shared.warn(area: "app", text: "the phone is hot (\(state == .critical ? "critical" : "serious"))")
        default:
            if hot {
                hot = false
                Diagnostics.shared.info(area: "app", text: "the phone cooled down (\(state == .fair ? "fair" : "nominal"))")
            }
        }
    }

    // MARK: Launch time

    /// When this run of the app began: the process's own start, as the system keeps it, else as early as Swift runs.
    private static let swiftStart = Date()

    static var processStart: Date {
        #if canImport(Darwin)
        var info = kinfo_proc()
        var size = MemoryLayout<kinfo_proc>.stride
        var mib: [Int32] = [CTL_KERN, KERN_PROC, KERN_PROC_PID, getpid()]
        if sysctl(&mib, u_int(mib.count), &info, &size, nil, 0) == 0 {
            let start = info.kp_proc.p_un.__p_starttime
            return Date(timeIntervalSince1970: TimeInterval(start.tv_sec) + TimeInterval(start.tv_usec) / 1_000_000)
        }
        #endif
        return swiftStart
    }

    /// Reads the start time early, so the fallback is as close to the start as it can be.
    static func markStart() { _ = swiftStart }

    private static var shown = false

    /// The first screen appeared: how long it took from the start, once per run.
    static func firstScreen() {
        guard !shown else { return }
        shown = true
        let ms = Int(Date().timeIntervalSince(processStart) * 1000)
        Diagnostics.shared.info(area: "app", text: "first screen after \(ms) ms")
    }
}

/// Pictures that couldn't load, counted rather than noted one by one: one note a minute at most.
@MainActor
enum PictureFailures {
    private static var count = 0
    private static var waiting = false

    static func add() {
        count += 1
        guard !waiting else { return }
        waiting = true
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(60))
            if count > 0 {
                Diagnostics.shared.warn(area: "screen", text: "\(count) pictures couldn't load in the last minute")
            }
            count = 0
            waiting = false
        }
    }
}
