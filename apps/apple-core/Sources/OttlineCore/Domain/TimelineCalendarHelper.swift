import Foundation

/// Device-local-timezone calendar math, filtering, sorting, formatting, and validation helpers.
/// Always accepts an explicit `TimeZone` (defaulting to `.current`) rather than `RecordDate`'s KST-pinned formatters.
public enum TimelineCalendarHelper {
    private static let monthRegex = try! NSRegularExpression(pattern: #"^\d{4}-(0[1-9]|1[0-2])$"#)
    private static let dayRegex = try! NSRegularExpression(pattern: #"^\d{4}-\d{2}-\d{2}$"#)
    private static let lock = NSLock()

    private static let isoFractional: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let isoStandard: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        return f
    }()

    private static func makeGregorianCalendar(timeZone: TimeZone) -> Calendar {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZone
        cal.locale = Locale(identifier: "en_US_POSIX")
        return cal
    }

    private static func makeFormatter(_ format: String, timeZone: TimeZone, localeId: String) -> DateFormatter {
        let df = DateFormatter()
        df.calendar = makeGregorianCalendar(timeZone: timeZone)
        df.timeZone = timeZone
        df.locale = Locale(identifier: localeId)
        df.dateFormat = format
        return df
    }

    private static func matches(_ regex: NSRegularExpression, _ value: String) -> Bool {
        let range = NSRange(location: 0, length: value.utf16.count)
        return regex.firstMatch(in: value, options: [], range: range) != nil
    }

    public static func isValidMonthKey(_ month: String?) -> Bool {
        guard let raw = month?.trimmingCharacters(in: .whitespacesAndNewlines),
              raw.count == 7,
              matches(monthRegex, raw),
              let year = Int(raw.prefix(4)),
              year >= 1 else {
            return false
        }
        return true
    }

    public static func isValidCalendarDay(_ day: String?) -> Bool {
        guard let raw = day?.trimmingCharacters(in: .whitespacesAndNewlines),
              raw.count == 10,
              matches(dayRegex, raw) else {
            return false
        }
        let tz = TimeZone(secondsFromGMT: 0)!
        let df = makeFormatter("yyyy-MM-dd", timeZone: tz, localeId: "en_US_POSIX")
        guard let parsed = df.date(from: raw) else { return false }
        return df.string(from: parsed) == raw
    }

    public static func parseInstantDate(_ iso: String?) -> Date? {
        guard let raw = iso?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        lock.lock()
        defer { lock.unlock() }
        return isoFractional.date(from: raw) ?? isoStandard.date(from: raw)
    }

    public static func parseInstantMillis(_ iso: String?) -> Int64 {
        guard let date = parseInstantDate(iso) else { return 0 }
        return Int64((date.timeIntervalSince1970 * 1000.0).rounded())
    }

    public static func nowIso(from date: Date = Date()) -> String {
        lock.lock()
        defer { lock.unlock() }
        return isoFractional.string(from: date)
    }

    public static func localDateString(from date: Date, timeZone: TimeZone = .current) -> String {
        makeFormatter("yyyy-MM-dd", timeZone: timeZone, localeId: "en_US_POSIX").string(from: date)
    }

    /// Converts an ISO-8601 instant into `YYYY-MM-DD` in `timeZone`.
    /// Date-only `YYYY-MM-DD` strings are preserved verbatim.
    public static func localDateString(fromIso iso: String?, timeZone: TimeZone = .current) -> String? {
        guard let raw = iso?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if raw.count == 10 && isValidCalendarDay(raw) {
            return raw
        }
        guard let instant = parseInstantDate(raw) else {
            return nil
        }
        return localDateString(from: instant, timeZone: timeZone)
    }

    public static func localMonthKey(from date: Date, timeZone: TimeZone = .current) -> String {
        makeFormatter("yyyy-MM", timeZone: timeZone, localeId: "en_US_POSIX").string(from: date)
    }

    /// Computes Monday-start `weekStart` (`YYYY-MM-DD`) in `timeZone`, matching Java `TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)`.
    public static func localWeekStartMonday(from date: Date, timeZone: TimeZone = .current) -> String {
        let cal = makeGregorianCalendar(timeZone: timeZone)
        let start = cal.startOfDay(for: date)
        let weekday = cal.component(.weekday, from: start) // Sun=1, Mon=2, ..., Sat=7
        let daysFromMonday = (weekday + 5) % 7 // Mon->0, Tue->1, ..., Sun->6
        let monday = cal.date(byAdding: .day, value: -daysFromMonday, to: start) ?? start
        return localDateString(from: monday, timeZone: timeZone)
    }

    private static func noonUtcDate(forDay day: String) -> Date? {
        guard isValidCalendarDay(day) else { return nil }
        let utc = TimeZone(secondsFromGMT: 0)!
        let df = makeFormatter("yyyy-MM-dd", timeZone: utc, localeId: "en_US_POSIX")
        guard let start = df.date(from: day) else { return nil }
        return start.addingTimeInterval(12 * 3600)
    }

    public static func shiftMonth(_ month: String, by offset: Int) -> String {
        guard isValidMonthKey(month), let anchor = noonUtcDate(forDay: "\(month)-01") else {
            return month
        }
        let utc = TimeZone(secondsFromGMT: 0)!
        let cal = makeGregorianCalendar(timeZone: utc)
        guard let shifted = cal.date(byAdding: .month, value: offset, to: anchor) else {
            return month
        }
        let result = localMonthKey(from: shifted, timeZone: utc)
        return isValidMonthKey(result) ? result : month
    }

    public static func shiftDay(_ day: String, by offset: Int) -> String {
        guard let anchor = noonUtcDate(forDay: day) else { return day }
        let utc = TimeZone(secondsFromGMT: 0)!
        let cal = makeGregorianCalendar(timeZone: utc)
        guard let shifted = cal.date(byAdding: .day, value: offset, to: anchor) else {
            return day
        }
        return localDateString(from: shifted, timeZone: utc)
    }

    public static func firstDayOfMonth(_ month: String) -> String {
        "\(month)-01"
    }

    public static func lastDayOfMonth(_ month: String) -> String {
        guard isValidMonthKey(month), let start = noonUtcDate(forDay: "\(month)-01") else {
            return "\(month)-28"
        }
        let utc = TimeZone(secondsFromGMT: 0)!
        let cal = makeGregorianCalendar(timeZone: utc)
        guard let range = cal.range(of: .day, in: .month, for: start),
              let maxDay = range.last else {
            return "\(month)-28"
        }
        return String(format: "%@-%02d", month, maxDay)
    }

    /// Computes DST-safe `[from, to)` epoch millisecond boundaries for `month` in `timeZone`.
    public static func monthStartEndBoundsMillis(_ month: String, timeZone: TimeZone) -> (fromMs: Int64, toMs: Int64)? {
        guard isValidMonthKey(month) else { return nil }
        let cal = makeGregorianCalendar(timeZone: timeZone)
        let parts = month.split(separator: "-")
        guard parts.count == 2, let year = Int(parts[0]), let monthNum = Int(parts[1]) else {
            return nil
        }
        var fromComps = DateComponents()
        fromComps.year = year
        fromComps.month = monthNum
        fromComps.day = 1
        fromComps.hour = 0
        fromComps.minute = 0
        fromComps.second = 0

        guard let rawFrom = cal.date(from: fromComps) else { return nil }
        let fromDate = cal.startOfDay(for: rawFrom)
        guard let nextMonthAnchor = cal.date(byAdding: .month, value: 1, to: fromDate) else { return nil }
        let toDate = cal.startOfDay(for: nextMonthAnchor)
        return (
            fromMs: Int64((fromDate.timeIntervalSince1970 * 1000.0).rounded()),
            toMs: Int64((toDate.timeIntervalSince1970 * 1000.0).rounded())
        )
    }

    /// Sunday-first 7-column calendar weeks padded with `nil` outside `month`.
    public static func weeksInMonth(_ month: String) -> [[String?]] {
        guard isValidMonthKey(month), let start = noonUtcDate(forDay: "\(month)-01") else {
            return []
        }
        let utc = TimeZone(secondsFromGMT: 0)!
        let cal = makeGregorianCalendar(timeZone: utc)
        let firstWeekday = cal.component(.weekday, from: start) - 1 // Sun=0 ... Sat=6
        let daysInMonth = cal.range(of: .day, in: .month, for: start)?.count ?? 28
        let totalCells = ((firstWeekday + daysInMonth + 6) / 7) * 7
        var weeks: [[String?]] = []
        var currentWeek: [String?] = []
        currentWeek.reserveCapacity(7)
        for index in 0..<totalCells {
            let dayNum = index - firstWeekday + 1
            if (1...daysInMonth).contains(dayNum) {
                currentWeek.append(String(format: "%@-%02d", month, dayNum))
            } else {
                currentWeek.append(nil)
            }
            if currentWeek.count == 7 {
                weeks.append(currentWeek)
                currentWeek = []
                currentWeek.reserveCapacity(7)
            }
        }
        return weeks
    }

    public static func weekdayShortLabels(locale: String) -> [String] {
        locale.lowercased().hasPrefix("en")
            ? ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"]
            : ["일", "월", "화", "수", "목", "금", "토"]
    }

    public static func formatMonthHeading(_ month: String, locale: String) -> String {
        guard isValidMonthKey(month), let anchor = noonUtcDate(forDay: "\(month)-01") else {
            return month
        }
        let utc = TimeZone(secondsFromGMT: 0)!
        let isEn = locale.lowercased().hasPrefix("en")
        let df = makeFormatter(isEn ? "MMMM yyyy" : "yyyy년 M월", timeZone: utc, localeId: isEn ? "en_US" : "ko_KR")
        return df.string(from: anchor)
    }

    public static func formatFullDayLabel(_ day: String, locale: String) -> String {
        guard let anchor = noonUtcDate(forDay: day) else { return day }
        let utc = TimeZone(secondsFromGMT: 0)!
        let isEn = locale.lowercased().hasPrefix("en")
        let df = makeFormatter(
            isEn ? "EEEE, MMMM d, yyyy" : "yyyy년 M월 d일 EEEE",
            timeZone: utc,
            localeId: isEn ? "en_US" : "ko_KR"
        )
        return df.string(from: anchor)
    }

    public static func formatDayPanelHeading(_ day: String, locale: String) -> String {
        guard let anchor = noonUtcDate(forDay: day) else { return day }
        let utc = TimeZone(secondsFromGMT: 0)!
        let isEn = locale.lowercased().hasPrefix("en")
        let df = makeFormatter(
            isEn ? "EEE, MMM d" : "M월 d일 (E)",
            timeZone: utc,
            localeId: isEn ? "en_US" : "ko_KR"
        )
        return df.string(from: anchor)
    }

    public static func formatLastChecked(_ iso: String, locale: String, timeZone: TimeZone = .current) -> String {
        guard let date = parseInstantDate(iso) else { return "" }
        let isEn = locale.lowercased().hasPrefix("en")
        let df = makeFormatter(
            isEn ? "MMM d, HH:mm" : "M월 d일 HH:mm",
            timeZone: timeZone,
            localeId: isEn ? "en_US" : "ko_KR"
        )
        return df.string(from: date)
    }

    public static func dayAccessibilityLabel(day: String, count: Int, locale: String) -> String {
        let full = formatFullDayLabel(day, locale: locale)
        if locale.lowercased().hasPrefix("en") {
            return "\(full), \(count) \(count == 1 ? "record" : "records")"
        }
        return "\(full), 기록 \(count)건"
    }

    public static func recallWindowLabel(_ window: RecallWindow, locale: String) -> String {
        let isEn = locale.lowercased().hasPrefix("en")
        switch window {
        case .year:
            return isEn ? "Around a year ago" : "1년 전 이맘때"
        case .sixMonths:
            return isEn ? "Around six months ago" : "반년 전 이맘때"
        case .month:
            return isEn ? "Around a month ago" : "한 달 전 이맘때"
        }
    }

    public static func matchesCalendarFilter(_ log: WatchLog, media: CalendarMedia, includeWishlist: Bool) -> Bool {
        if let deletedAt = log.deletedAt, !deletedAt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return false
        }
        if log.title.id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return false
        }
        let statusAllowed: Bool
        switch log.status {
        case .done, .inProgress:
            statusAllowed = true
        case .wishlist:
            statusAllowed = includeWishlist
        }
        guard statusAllowed else { return false }
        switch media {
        case .all: return true
        case .book: return log.title.type == .book
        case .video: return log.title.type != .book
        }
    }

    /// Groups records into local calendar dates (`YYYY-MM-DD`) within `month`, deduplicating by `log.id`
    /// and sorting each day's entries by `watchedAt` instant descending, then `id` ascending.
    public static func groupRecordsByLocalDay(
        _ logs: [WatchLog],
        month: String,
        timeZone: TimeZone = .current
    ) -> [String: [WatchLog]] {
        var byDay: [String: [WatchLog]] = [:]
        var seen = Set<String>()
        for log in logs {
            guard seen.insert(log.id).inserted else { continue }
            guard let day = localDateString(fromIso: log.watchedAt, timeZone: timeZone),
                  day.hasPrefix("\(month)-") else {
                continue
            }
            byDay[day, default: []].append(log)
        }
        for (day, group) in byDay {
            byDay[day] = group.sorted { a, b in
                let msA = parseInstantMillis(a.watchedAt)
                let msB = parseInstantMillis(b.watchedAt)
                if msA != msB { return msA > msB }
                return a.id < b.id
            }
        }
        return byDay
    }

    public static func resolvedPosterUrl(_ log: WatchLog) -> String? {
        for candidate in [log.seasonPosterUrl, log.title.posterUrl] {
            if let raw = candidate?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty {
                return raw
            }
        }
        return nil
    }

    public static func representativeCoverRecord(for dayLogs: [WatchLog]) -> WatchLog? {
        dayLogs.first(where: { $0.status == .done && resolvedPosterUrl($0) != nil })
            ?? dayLogs.first(where: { resolvedPosterUrl($0) != nil })
            ?? dayLogs.first
    }

    public static func isCanonicalLowercaseUUID(_ value: String?) -> Bool {
        guard let value, value.count == 36, let parsed = UUID(uuidString: value) else {
            return false
        }
        return parsed.uuidString.lowercased() == value
    }

    public static func navigateDay(
        from currentDay: String?,
        inMonth month: String,
        offsetDays: Int
    ) -> (month: String, day: String) {
        let baseDay: String = {
            if let currentDay, isValidCalendarDay(currentDay) {
                return currentDay
            }
            return firstDayOfMonth(month)
        }()
        let nextDay = shiftDay(baseDay, by: offsetDays)
        let nextMonth = String(nextDay.prefix(7))
        return (month: isValidMonthKey(nextMonth) ? nextMonth : month, day: nextDay)
    }

    public static let dayPanelAnchorId = "calendar-day-panel"
    private static let recordRowAnchorPrefix = "calendar-record-"

    public static func recordRowAnchorId(logId: String) -> String {
        "\(recordRowAnchorPrefix)\(logId)"
    }

    public static func resolveReturnScrollAnchor(
        savedAnchorId: String?,
        selectedDay: String?,
        selectedDayRecords: [WatchLog]
    ) -> String? {
        guard let selectedDay, !selectedDay.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return nil
        }
        if let savedAnchorId, savedAnchorId.hasPrefix(recordRowAnchorPrefix) {
            let logId = String(savedAnchorId.dropFirst(recordRowAnchorPrefix.count))
            if !logId.isEmpty && selectedDayRecords.contains(where: { $0.id == logId }) {
                return savedAnchorId
            }
        }
        return dayPanelAnchorId
    }

    public static func isCardVisibleInViewport(
        cardMinY: Double,
        cardMaxY: Double,
        viewportHeight: Double,
        minVisibleRatio: Double = 0.2
    ) -> Bool {
        guard cardMaxY > cardMinY, viewportHeight > 0 else { return false }
        let visibleHeight = max(0, min(viewportHeight, cardMaxY) - max(0, cardMinY))
        return (visibleHeight / (cardMaxY - cardMinY)) >= minVisibleRatio
    }
}
