import Foundation

/// The hour of the day where the person is, from 0 to 23.
func localHour() -> Int {
    Calendar.current.component(.hour, from: Date())
}

/// An hour of the day as a clock shows it, such as "22:00".
func hourText(_ hour: Int) -> String {
    String(format: "%02d:00", hour)
}

/// The night that `hour` of `day` belongs to, as the day it began on, when it is after `bedtime` and before
/// morning; nil outside it or with bedtime off. Bedtime at 23:00 covers 23:00 to 05:00, and the hours after
/// midnight count as the night before, as on Android.
func nightOf(day: Int64, hour: Int, bedtime: Int) -> Int64? {
    guard bedtime >= 0 else { return nil }
    let evening = bedtime >= morningHour
    if evening && hour >= bedtime { return day }
    if hour < morningHour && (evening || hour >= bedtime) { return day - 1 }
    return nil
}

/// Bedtime lasts until this hour of the morning.
private let morningHour = 5

/// Why watching was paused to ask the person something.
enum WatchPause {
    case rest, shorts, bedtime
}
