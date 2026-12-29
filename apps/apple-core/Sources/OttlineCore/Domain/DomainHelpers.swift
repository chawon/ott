import Foundation

// MARK: - 1. RecordFeelings & PlatformCatalog

public struct FeelingOption: Equatable, Sendable {
    public let value: Int // 3 (good), 2 (okay), 1 (bad)
    public let score: Double // 5.0, 3.0, 1.0
    public let label: String
    public let shortLabel: String
}

public enum RecordFeelings {
    public static func options(isBook: Bool, locale: String) -> [FeelingOption] {
        let isEn = locale == "en"
        if isBook {
            let goodLabel = isEn ? "Life-changing" : "인생책"
            let okayLabel = isEn ? "Not bad" : "무난해요"
            let badLabel = isEn ? "Disappointing" : "아쉬워요"
            return [
                FeelingOption(value: 3, score: 5.0, label: goodLabel, shortLabel: goodLabel),
                FeelingOption(value: 2, score: 3.0, label: okayLabel, shortLabel: okayLabel),
                FeelingOption(value: 1, score: 1.0, label: badLabel, shortLabel: badLabel)
            ]
        } else {
            let goodLabel = isEn ? "Excellent" : "최고예요"
            let okayLabel = isEn ? "Worth watching" : "볼만해요"
            let badLabel = isEn ? "Disappointing" : "아쉬워요"
            return [
                FeelingOption(value: 3, score: 5.0, label: goodLabel, shortLabel: goodLabel),
                FeelingOption(value: 2, score: 3.0, label: okayLabel, shortLabel: okayLabel),
                FeelingOption(value: 1, score: 1.0, label: badLabel, shortLabel: badLabel)
            ]
        }
    }

    public static func isValidRating(_ rating: Double?) -> Bool {
        guard let r = rating else { return false }
        return r.isFinite && r > 0.0 && r <= 5.0
    }

    /// Unified read display bucket (#263): `4.5 <= r <= 5.0` -> 3, `3.0 <= r < 4.5` -> 2, `0.0 < r < 3.0` -> 1.
    public static func ratingToFeelingValue(_ rating: Double?) -> Int? {
        guard let r = rating, r.isFinite, r > 0.0, r <= 5.0 else { return nil }
        if r >= 4.5 { return 3 }
        if r >= 3.0 { return 2 }
        return 1
    }

    public static func feelingValueToRating(_ value: Int?) -> Double? {
        switch value {
        case 3: return 5.0
        case 2: return 3.0
        case 1: return 1.0
        default: return nil
        }
    }

    public static func resolveFeeling(rating: Double?, isBook: Bool, locale: String) -> FeelingOption? {
        guard let value = ratingToFeelingValue(rating) else { return nil }
        return options(isBook: isBook, locale: locale).first { $0.value == value }
    }
}

public struct PlatformGroup: Equatable, Identifiable, Sendable {
    public let label: String
    public let items: [String]
    public var id: String { label }
}

public enum PlatformCatalog {
    public static func groups(isBook: Bool, locale: String) -> [PlatformGroup] {
        let isEn = locale == "en"
        if isBook {
            if isEn {
                return [
                    PlatformGroup(label: "Bookstore", items: ["Amazon", "Bookshop.org", "Local bookstore"]),
                    PlatformGroup(label: "E-book", items: ["Kindle", "Apple Books", "Google Play Books", "Kobo"]),
                    PlatformGroup(label: "Audiobook", items: ["Audible"]),
                    PlatformGroup(label: "Library", items: ["Libby", "Public Library", "University Library", "School Library"])
                ]
            } else {
                return [
                    PlatformGroup(label: "서점", items: ["교보문고", "영풍문고", "예스24", "알라딘"]),
                    PlatformGroup(label: "전자책·오디오북", items: ["리디", "밀리의서재", "윌라", "플레이북"]),
                    PlatformGroup(label: "도서관", items: ["공공도서관", "대학도서관", "학교도서관"])
                ]
            }
        } else {
            if isEn {
                return [
                    PlatformGroup(label: "Streaming", items: ["Netflix", "Disney+", "Apple TV+", "Prime Video", "Max", "Hulu"]),
                    PlatformGroup(label: "TV / Physical", items: ["Channel", "VOD", "DVD", "Blu-ray"]),
                    PlatformGroup(label: "Theater", items: ["Theater", "IMAX"])
                ]
            } else {
                return [
                    PlatformGroup(label: "OTT", items: ["넷플릭스", "디즈니플러스", "티빙", "웨이브", "쿠팡플레이", "애플티비", "프라임비디오", "왓챠"]),
                    PlatformGroup(label: "TV/기타", items: ["채널", "VOD", "DVD", "블루레이"]),
                    PlatformGroup(label: "극장", items: ["CGV", "롯데시네마", "메가박스", "씨네Q"])
                ]
            }
        }
    }

    public static func allDefaultLabels(isBook: Bool, locale: String) -> [String] {
        groups(isBook: isBook, locale: locale).flatMap(\.items)
    }
}

// MARK: - 2. RecordDate (KST Date & Time Formatting)

public enum RecordDate {
    public static let kstTimeZone = TimeZone(identifier: "Asia/Seoul") ?? .current

    private final class FormatterCache: @unchecked Sendable {
        static let shared = FormatterCache()

        private let lock = NSLock()
        private let kstCalendar: Calendar
        private let isoFrac: ISO8601DateFormatter
        private let isoStd: ISO8601DateFormatter
        private let ymd: DateFormatter
        private let displayKo: DateFormatter
        private let displayEn: DateFormatter
        private let dot: DateFormatter
        private let commentKo: DateFormatter
        private let commentEn: DateFormatter
        private let homeTodayKo: DateFormatter
        private let homeTodayEn: DateFormatter
        private let featuredKo: DateFormatter
        private let featuredEn: DateFormatter
        private let shortKo: DateFormatter
        private let shortEn: DateFormatter
        private let timelineMonthKo: DateFormatter
        private let timelineMonthEn: DateFormatter
        private let timelineDay: DateFormatter
        private let monthKeyFormatter: DateFormatter
        private let monthLabelEn: DateFormatter

        private var parsedDateCache: [String: Date] = [:]
        private var monthKeyCache: [String: String] = [:]

        private init() {
            var cal = Calendar(identifier: .gregorian)
            cal.timeZone = RecordDate.kstTimeZone
            self.kstCalendar = cal

            let isoFrac = ISO8601DateFormatter()
            isoFrac.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            self.isoFrac = isoFrac

            let isoStd = ISO8601DateFormatter()
            isoStd.formatOptions = [.withInternetDateTime]
            self.isoStd = isoStd

            func make(_ format: String, localeId: String) -> DateFormatter {
                let df = DateFormatter()
                df.calendar = cal
                df.timeZone = RecordDate.kstTimeZone
                df.locale = Locale(identifier: localeId)
                df.dateFormat = format
                return df
            }

            self.ymd = make("yyyy-MM-dd", localeId: "en_US_POSIX")
            self.displayKo = make("yyyy년 M월 d일", localeId: "ko_KR")
            self.displayEn = make("MMM d, yyyy", localeId: "en_US")
            self.dot = make("yyyy.MM.dd", localeId: "en_US_POSIX")
            self.commentKo = make("M월 d일 a hh:mm", localeId: "ko_KR")
            self.commentEn = make("MMM d, hh:mm a", localeId: "en_US")
            self.homeTodayKo = make("M월 d일 EEEE", localeId: "ko_KR")
            self.homeTodayEn = make("EEEE, MMMM d", localeId: "en_US")
            self.featuredKo = make("M월 d일 (E)", localeId: "ko_KR")
            self.featuredEn = make("MMM d (EEE)", localeId: "en_US")
            self.shortKo = make("M월 d일", localeId: "ko_KR")
            self.shortEn = make("MMM d", localeId: "en_US")
            self.timelineMonthKo = make("M월", localeId: "ko_KR")
            self.timelineMonthEn = make("MMM", localeId: "en_US")
            self.timelineDay = make("d", localeId: "en_US_POSIX")
            self.monthKeyFormatter = make("yyyy-MM", localeId: "en_US_POSIX")
            self.monthLabelEn = make("MMM yyyy", localeId: "en_US")
        }

        private func parseDateLocked(_ isoOrDate: String?) -> Date? {
            guard let raw = isoOrDate?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
                return nil
            }
            if let cached = parsedDateCache[raw] {
                return cached
            }
            let parsed: Date? = isoFrac.date(from: raw)
                ?? isoStd.date(from: raw)
                ?? ymd.date(from: String(raw.prefix(10)))
            if let parsed {
                if parsedDateCache.count > 2048 {
                    parsedDateCache.removeAll(keepingCapacity: true)
                }
                parsedDateCache[raw] = parsed
            }
            return parsed
        }

        func nowIso() -> String {
            lock.lock()
            defer { lock.unlock() }
            return isoFrac.string(from: Date())
        }

        func isoFromEpochMillis(_ ms: Int64) -> String {
            lock.lock()
            defer { lock.unlock() }
            return isoFrac.string(from: Date(timeIntervalSince1970: (Double(ms) + 0.1) / 1000.0))
        }

        func todayDateString() -> String {
            lock.lock()
            defer { lock.unlock() }
            return ymd.string(from: Date())
        }

        func parseDate(_ isoOrDate: String?) -> Date? {
            lock.lock()
            defer { lock.unlock() }
            return parseDateLocked(isoOrDate)
        }

        func recordDateInput(_ iso: String?) -> String {
            lock.lock()
            defer { lock.unlock() }
            guard let d = parseDateLocked(iso) else { return ymd.string(from: Date()) }
            return ymd.string(from: d)
        }

        func resolveWatchedAt(_ trimmed: String, existingIso: String?) -> String {
            lock.lock()
            defer { lock.unlock() }
            if let existing = existingIso,
               let existingDate = parseDateLocked(existing),
               ymd.string(from: existingDate) == trimmed {
                return existing
            }
            if let parsed = ymd.date(from: trimmed) {
                // Noon KST so date never shifts across timezones
                let noon = parsed.addingTimeInterval(12 * 3600)
                return isoStd.string(from: noon)
            }
            return isoFrac.string(from: Date())
        }

        func formatDisplayDate(_ iso: String?, locale: String) -> String {
            lock.lock()
            defer { lock.unlock() }
            guard let d = parseDateLocked(iso) else { return ymd.string(from: Date()) }
            return (locale == "en" ? displayEn : displayKo).string(from: d)
        }

        func formatDotDate(_ iso: String?) -> String {
            lock.lock()
            defer { lock.unlock() }
            guard let d = parseDateLocked(iso) else {
                return ymd.string(from: Date()).replacingOccurrences(of: "-", with: ".")
            }
            return dot.string(from: d)
        }

        func formatCommentDateTime(_ iso: String?, locale: String) -> String {
            lock.lock()
            defer { lock.unlock() }
            guard let d = parseDateLocked(iso) else { return "" }
            return (locale == "en" ? commentEn : commentKo).string(from: d)
        }

        func formatHomeToday(_ locale: String) -> String {
            lock.lock()
            defer { lock.unlock() }
            return (locale == "en" ? homeTodayEn : homeTodayKo).string(from: Date())
        }

        func formatFeaturedDate(_ iso: String?, locale: String) -> String {
            lock.lock()
            defer { lock.unlock() }
            let d = parseDateLocked(iso) ?? Date()
            return (locale == "en" ? featuredEn : featuredKo).string(from: d)
        }

        func formatShortMonthDay(_ iso: String?, locale: String) -> String {
            lock.lock()
            defer { lock.unlock() }
            let d = parseDateLocked(iso) ?? Date()
            return (locale == "en" ? shortEn : shortKo).string(from: d)
        }

        func formatTimelineMonth(_ iso: String?, locale: String) -> String {
            lock.lock()
            defer { lock.unlock() }
            let d = parseDateLocked(iso) ?? Date()
            return (locale == "en" ? timelineMonthEn : timelineMonthKo).string(from: d)
        }

        func formatTimelineDay(_ iso: String?) -> String {
            lock.lock()
            defer { lock.unlock() }
            let d = parseDateLocked(iso) ?? Date()
            return timelineDay.string(from: d)
        }

        func monthKey(_ iso: String?) -> String {
            lock.lock()
            defer { lock.unlock() }
            if let raw = iso?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty {
                if let cached = monthKeyCache[raw] {
                    return cached
                }
                if let d = parseDateLocked(raw) {
                    let result = monthKeyFormatter.string(from: d)
                    if monthKeyCache.count > 2048 {
                        monthKeyCache.removeAll(keepingCapacity: true)
                    }
                    monthKeyCache[raw] = result
                    return result
                }
            }
            return monthKeyFormatter.string(from: Date())
        }

        func formatEnglishMonthLabel(year: Int, month: Int) -> String {
            lock.lock()
            defer { lock.unlock() }
            var comps = DateComponents()
            comps.year = year
            comps.month = month
            comps.day = 1
            if let date = kstCalendar.date(from: comps) {
                return monthLabelEn.string(from: date)
            }
            return "\(year)-\(month)"
        }
    }

    public static func nowIso() -> String {
        FormatterCache.shared.nowIso()
    }

    public static func isoFromEpochMillis(_ ms: Int64) -> String {
        FormatterCache.shared.isoFromEpochMillis(ms)
    }

    public static func todayIsoDateTime() -> String {
        nowIso()
    }

    public static func todayDateString() -> String {
        FormatterCache.shared.todayDateString()
    }

    public static func parseDate(_ isoOrDate: String?) -> Date? {
        FormatterCache.shared.parseDate(isoOrDate)
    }

    public static func parseInstantMillis(_ iso: String?) -> Int64 {
        guard let d = parseDate(iso) else { return 0 }
        return Int64((d.timeIntervalSince1970 * 1000.0).rounded())
    }

    /// Strict check for sync cursors (`serverTime`): ISO-8601 date-time with an explicit timezone and a real
    /// calendar date. Accepts Java's 1–9 fractional digits. Rejects date-only, free text, and impossible dates.
    public static func isValidServerTimestamp(_ raw: String?) -> Bool {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else {
            return false
        }
        let pattern = #"^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(\.\d{1,9})?(Z|[+-]\d{2}:?\d{2})$"#
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: trimmed, range: NSRange(trimmed.startIndex..., in: trimmed)) else {
            return false
        }
        func intGroup(_ i: Int) -> Int? {
            guard let r = Range(match.range(at: i), in: trimmed) else { return nil }
            return Int(trimmed[r])
        }
        guard let year = intGroup(1), let month = intGroup(2), let day = intGroup(3),
              let hour = intGroup(4), let minute = intGroup(5), let second = intGroup(6),
              (1...12).contains(month), (0...23).contains(hour), (0...59).contains(minute), (0...59).contains(second) else {
            return false
        }
        var comps = DateComponents()
        comps.calendar = Calendar(identifier: .gregorian)
        comps.timeZone = TimeZone(secondsFromGMT: 0)
        comps.year = year
        comps.month = month
        comps.day = day
        guard comps.isValidDate else { return false }

        if let tzRange = Range(match.range(at: 8), in: trimmed) {
            let tz = String(trimmed[tzRange])
            if tz != "Z" {
                let digits = tz.dropFirst().replacingOccurrences(of: ":", with: "")
                guard digits.count == 4,
                      let tzHour = Int(digits.prefix(2)), let tzMinute = Int(digits.suffix(2)),
                      (0...18).contains(tzHour), (0...59).contains(tzMinute) else {
                    return false
                }
            }
        }
        return true
    }

    public static func recordDateInput(_ iso: String?) -> String {
        FormatterCache.shared.recordDateInput(iso)
    }

    public static func resolveWatchedAt(_ dateStr: String, existingIso: String?) -> String {
        let trimmed = dateStr.trimmingCharacters(in: .whitespacesAndNewlines)
        return FormatterCache.shared.resolveWatchedAt(trimmed, existingIso: existingIso)
    }

    public static func formatDisplayDate(_ iso: String?, locale: String) -> String {
        FormatterCache.shared.formatDisplayDate(iso, locale: locale)
    }

    public static func formatDotDate(_ iso: String?) -> String {
        FormatterCache.shared.formatDotDate(iso)
    }

    public static func formatCommentDateTime(_ iso: String?, locale: String) -> String {
        FormatterCache.shared.formatCommentDateTime(iso, locale: locale)
    }

    public static func formatHomeToday(_ locale: String) -> String {
        FormatterCache.shared.formatHomeToday(locale)
    }

    public static func formatFeaturedDate(_ iso: String?, locale: String) -> String {
        FormatterCache.shared.formatFeaturedDate(iso, locale: locale)
    }

    public static func formatShortMonthDay(_ iso: String?, locale: String) -> String {
        FormatterCache.shared.formatShortMonthDay(iso, locale: locale)
    }

    public static func formatTimelineMonth(_ iso: String?, locale: String) -> String {
        FormatterCache.shared.formatTimelineMonth(iso, locale: locale)
    }

    public static func formatTimelineDay(_ iso: String?) -> String {
        FormatterCache.shared.formatTimelineDay(iso)
    }

    public static func monthKey(_ iso: String?) -> String {
        FormatterCache.shared.monthKey(iso)
    }

    public static func formatMonthLabel(_ monthKey: String, locale: String) -> String {
        let parts = monthKey.split(separator: "-")
        guard parts.count == 2,
              let year = Int(parts[0]),
              let month = Int(parts[1]),
              (1...12).contains(month) else {
            return monthKey
        }
        if locale == "en" {
            return FormatterCache.shared.formatEnglishMonthLabel(year: year, month: month)
        } else {
            return "\(year)년 \(month)월"
        }
    }

    public static func formatMonthYearPart(_ monthKey: String) -> String {
        let parts = monthKey.split(separator: "-")
        guard parts.count == 2 else { return "" }
        return String(parts[0])
    }

    public static func formatMonthShortPart(_ monthKey: String, locale: String) -> String {
        let parts = monthKey.split(separator: "-")
        guard parts.count == 2, let month = Int(parts[1]), (1...12).contains(month) else {
            return monthKey
        }
        if locale == "en" {
            let names = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
            return names[month - 1]
        } else {
            return "\(month)월"
        }
    }
}

// MARK: - 3. TimelineMoments (Grouping & Frequent Moments)

public struct MonthLogGroup: Equatable, Identifiable, Sendable {
    public let monthKey: String
    public let logs: [WatchLog]
    public var id: String { monthKey }
}

public enum TimelineMoments {
    public static func timelineSortKey(_ log: WatchLog) -> String {
        if let updated = log.updatedAt, !updated.isEmpty {
            return updated
        }
        return log.watchedAt.isEmpty ? log.createdAt : log.watchedAt
    }

    public static func groupLogsByMonth(_ logs: [WatchLog]) -> [MonthLogGroup] {
        let keyed = logs.map { log -> (log: WatchLog, sortKey: String, millis: Int64) in
            let key = timelineSortKey(log)
            return (log, key, RecordDate.parseInstantMillis(key))
        }
        let sorted = keyed.sorted { $0.millis > $1.millis }
        var order: [String] = []
        var map: [String: [WatchLog]] = [:]
        for item in sorted {
            let mk = RecordDate.monthKey(item.sortKey)
            if map[mk] == nil {
                order.append(mk)
                map[mk] = []
            }
            map[mk]?.append(item.log)
        }
        return order.map { MonthLogGroup(monthKey: $0, logs: map[$0] ?? []) }
    }

    public static func groupCompletedLogsByWatchedMonth(_ logs: [WatchLog]) -> [MonthLogGroup] {
        let keyed = logs
            .filter { $0.status == .done }
            .map { log -> (log: WatchLog, dateKey: String, millis: Int64) in
                let key = log.watchedAt.isEmpty ? log.createdAt : log.watchedAt
                return (log, key, RecordDate.parseInstantMillis(key))
            }
        let sorted = keyed.sorted { $0.millis > $1.millis }
        var order: [String] = []
        var map: [String: [WatchLog]] = [:]
        for item in sorted {
            let mk = RecordDate.monthKey(item.dateKey)
            if map[mk] == nil {
                order.append(mk)
                map[mk] = []
            }
            map[mk]?.append(item.log)
        }
        return order.map { MonthLogGroup(monthKey: $0, logs: map[$0] ?? []) }
    }

    public static func availableMonths(_ logs: [WatchLog]) -> [String] {
        groupCompletedLogsByWatchedMonth(logs).map(\.monthKey)
    }

    public static func revisitCandidateLogs(_ logs: [WatchLog]) -> [WatchLog] {
        logs.filter { $0.status != .wishlist }
    }

    public static func frequentPlaces(_ logs: [WatchLog], limit: Int = 3) -> [(Place, Int)] {
        let eligible = revisitCandidateLogs(logs)
        var counts: [Place: Int] = [:]
        for log in eligible {
            if let p = log.place {
                counts[p, default: 0] += 1
            }
        }
        return counts.sorted { $0.value > $1.value }.prefix(limit).map { ($0.key, $0.value) }
    }

    public static func frequentOccasions(_ logs: [WatchLog], limit: Int = 3) -> [(Occasion, Int)] {
        let eligible = revisitCandidateLogs(logs)
        var counts: [Occasion: Int] = [:]
        for log in eligible {
            if let o = log.occasion {
                counts[o, default: 0] += 1
            }
        }
        return counts.sorted { $0.value > $1.value }.prefix(limit).map { ($0.key, $0.value) }
    }
}

// MARK: - 4. KDC Bookshelf Builder (000~900)

public struct BookshelfBookItem: Equatable, Identifiable, Sendable {
    public let key: String
    public let isbn13: String?
    public let representativeLog: WatchLog
    public let logCount: Int
    public let kdcMajor: Int?
    public let kdcCode: String?
    public let classificationStatus: String

    public var id: String { key }
}

public struct BookshelfSection: Equatable, Identifiable, Sendable {
    public let major: Int? // 0..9 or nil for unclassified/pending
    public let codeLabel: String
    public let titleKo: String
    public let titleEn: String
    public let books: [BookshelfBookItem]

    public var id: String { codeLabel }
}

public enum BookshelfBuilder {
    public static let kdcLabels: [(major: Int, code: String, nameKo: String, nameEn: String)] = [
        (0, "000", "총류", "Generalities"),
        (1, "100", "철학", "Philosophy"),
        (2, "200", "종교", "Religion"),
        (3, "300", "사회과학", "Social Sciences"),
        (4, "400", "자연과학", "Natural Sciences"),
        (5, "500", "기술과학", "Technology"),
        (6, "600", "예술", "Arts"),
        (7, "700", "언어", "Language"),
        (8, "800", "문학", "Literature"),
        (9, "900", "역사", "History")
    ]

    private static func isbn13CheckDigit(firstTwelveDigits: String) -> String {
        var sum = 0
        for (index, ch) in firstTwelveDigits.enumerated() {
            let digit = ch.wholeNumberValue ?? 0
            sum += digit * (index % 2 == 0 ? 1 : 3)
        }
        return String((10 - (sum % 10)) % 10)
    }

    public static func isValidIsbn13(_ value: String) -> Bool {
        guard value.count == 13, value.allSatisfy({ $0.isNumber }) else { return false }
        let prefix12 = String(value.prefix(12))
        return isbn13CheckDigit(firstTwelveDigits: prefix12) == String(value.suffix(1))
    }

    public static func isValidIsbn10(_ value: String) -> Bool {
        let upper = value.uppercased()
        guard upper.count == 10 else { return false }
        let chars = Array(upper)
        var sum = 0
        for index in 0..<10 {
            let ch = chars[index]
            let digit: Int
            if index == 9 && ch == "X" {
                digit = 10
            } else if let d = ch.wholeNumberValue {
                digit = d
            } else {
                return false
            }
            sum += digit * (10 - index)
        }
        return sum % 11 == 0
    }

    public static func isbn10ToIsbn13(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let tokens = raw.split { $0 == " " || $0 == "," || $0 == ";" || $0 == "/" }
        for token in tokens {
            let cleaned = token.uppercased().filter { $0.isNumber || $0 == "X" }
            if isValidIsbn10(cleaned) {
                let prefix12 = "978" + String(cleaned.prefix(9))
                return prefix12 + isbn13CheckDigit(firstTwelveDigits: prefix12)
            }
        }
        let allCleaned = raw.uppercased().filter { $0.isNumber || $0 == "X" }
        if isValidIsbn10(allCleaned) {
            let prefix12 = "978" + String(allCleaned.prefix(9))
            return prefix12 + isbn13CheckDigit(firstTwelveDigits: prefix12)
        }
        return nil
    }

    public static func normalizeIsbn13(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let tokens = raw.split { $0 == " " || $0 == "," || $0 == ";" || $0 == "/" }
        for token in tokens {
            let digits = String(token.filter { $0.isNumber })
            if digits.count == 13 && (digits.hasPrefix("978") || digits.hasPrefix("979")) && isValidIsbn13(digits) {
                return digits
            }
        }
        let allDigits = String(raw.filter { $0.isNumber })
        if allDigits.count == 13 && (allDigits.hasPrefix("978") || allDigits.hasPrefix("979")) && isValidIsbn13(allDigits) {
            return allDigits
        }
        return nil
    }

    public static func normalizeBookIsbn13(_ title: Title) -> String? {
        normalizeIsbn13(title.isbn13)
            ?? normalizeIsbn13(title.providerId)
            ?? isbn10ToIsbn13(title.isbn10)
            ?? isbn10ToIsbn13(title.providerId)
    }

    /// Deterministic `.task(id:)` key for KDC classification prefetching.
    /// Distinguishes actual normalized ISBN-13 set changes (e.g. 1-book A -> 1-book B or ISBN correction)
    /// while staying invariant to log/title ordering and duplicate ISBNs.
    public static func classificationPrefetchKey(locale: String, titles: [Title]) -> String {
        let sortedUniqueIsbns = Set(
            titles
                .filter { $0.type == .book }
                .compactMap { normalizeBookIsbn13($0) }
        ).sorted()
        return "\(locale)|\(sortedUniqueIsbns.joined(separator: ","))"
    }

    public static func kdcCategoryName(major: Int, locale: String) -> String {
        guard let found = kdcLabels.first(where: { $0.major == major }) else {
            return locale == "en" ? "Unclassified" : "미분류"
        }
        return locale == "en" ? found.nameEn : found.nameKo
    }

    public static func shelfTitle(major: Int, locale: String) -> String {
        guard let found = kdcLabels.first(where: { $0.major == major }) else {
            return locale == "en" ? "Sorting shelf" : "정리 중인 책칸"
        }
        let cat = locale == "en" ? found.nameEn : found.nameKo
        return locale == "en" ? "\(found.code) · \(cat) shelf" : "\(found.code) · \(cat) 서가"
    }

    public static func waitingCopy(locale: String) -> String {
        locale == "en" ? "Finding the right shelf spot." : "서가에서는 알맞은 자리를 찾고 있어요."
    }

    public static func cardBadgeCopy(major: Int, locale: String) -> String {
        let cat = kdcCategoryName(major: major, locale: locale)
        return locale == "en" ? "Also shelved in \(cat)." : "\(cat) 서가에도 함께 꽂혔어요."
    }

    public static func kdcSectionName(major: Int?, locale: String) -> String {
        guard let major else {
            return locale == "en" ? "Sorting shelf" : "정리 중인 책칸"
        }
        return shelfTitle(major: major, locale: locale)
    }

    public static func buildBookItems(
        logs: [WatchLog],
        classificationsByIsbn: [String: BookClassificationItemDto]
    ) -> [BookshelfBookItem] {
        let bookLogs = logs
            .filter { $0.title.type == .book }
            .sorted {
                let a = $0.watchedAt.isEmpty ? $0.createdAt : $0.watchedAt
                let b = $1.watchedAt.isEmpty ? $1.createdAt : $1.watchedAt
                return RecordDate.parseInstantMillis(a) > RecordDate.parseInstantMillis(b)
            }

        var groupedOrder: [String] = []
        var groupedLogs: [String: [WatchLog]] = [:]
        for log in bookLogs {
            let isbn = normalizeBookIsbn13(log.title)
            let key = isbn.map { "isbn:\($0)" } ?? "title:\(log.title.id)"
            if groupedLogs[key] == nil {
                groupedOrder.append(key)
                groupedLogs[key] = []
            }
            groupedLogs[key]?.append(log)
        }

        return groupedOrder.compactMap { key in
            guard let list = groupedLogs[key], let rep = list.first else { return nil }
            let isbn = normalizeBookIsbn13(rep.title)
            let cls = isbn.flatMap { classificationsByIsbn[$0] }
            let validMajor: Int? = {
                if cls?.isResolved == true, let m = cls?.kdcMajor, (0...9).contains(m) {
                    return m
                }
                return nil
            }()
            return BookshelfBookItem(
                key: key,
                isbn13: isbn,
                representativeLog: rep,
                logCount: list.count,
                kdcMajor: validMajor,
                kdcCode: cls?.kdcCode,
                classificationStatus: cls?.status ?? (isbn == nil ? "NO_ISBN" : "PENDING")
            )
        }
    }

    public static func buildShelfGrid(
        logs: [WatchLog],
        classificationsByIsbn: [String: BookClassificationItemDto]
    ) -> (shelves: [BookshelfSection], unclassified: [BookshelfBookItem]) {
        let items = buildBookItems(logs: logs, classificationsByIsbn: classificationsByIsbn)
        let shelves = kdcLabels.map { info in
            BookshelfSection(
                major: info.major,
                codeLabel: info.code,
                titleKo: info.nameKo,
                titleEn: info.nameEn,
                books: items.filter { $0.kdcMajor == info.major }
            )
        }
        let unclassified = items.filter { $0.kdcMajor == nil }
        return (shelves, unclassified)
    }

    public static func buildBookshelf(
        logs: [WatchLog],
        classificationsByIsbn: [String: BookClassificationItemDto]
    ) -> [BookshelfSection] {
        let (shelves, unclassified) = buildShelfGrid(logs: logs, classificationsByIsbn: classificationsByIsbn)
        var sections = shelves.filter { !$0.books.isEmpty }
        if !unclassified.isEmpty {
            sections.append(
                BookshelfSection(
                    major: nil,
                    codeLabel: "...",
                    titleKo: "정리 중인 책칸",
                    titleEn: "Unclassified / Pending",
                    books: unclassified
                )
            )
        }
        return sections
    }
}

// MARK: - 5. PersonalReportBuilder (Local Fallback Computation)

public enum PersonalReportBuilder {
    public static func isH1RecapVisible(now: Date = Date()) -> Bool {
        // KST 2026-08-01 00:00:00 ends 2026-H1 recap campaign
        var comps = DateComponents()
        comps.timeZone = RecordDate.kstTimeZone
        comps.year = 2026
        comps.month = 8
        comps.day = 1
        comps.hour = 0
        comps.minute = 0
        comps.second = 0
        let cutoff = Calendar(identifier: .gregorian).date(from: comps) ?? Date.distantPast
        return now < cutoff
    }

    public static func buildFromLocalLogs(_ logs: [WatchLog]) -> PersonalReport {
        if logs.isEmpty {
            return PersonalReport()
        }

        let sortedLogs = logs.sorted {
            let a = $0.watchedAt.isEmpty ? $0.createdAt : $0.watchedAt
            let b = $1.watchedAt.isEmpty ? $1.createdAt : $1.watchedAt
            return RecordDate.parseInstantMillis(a) > RecordDate.parseInstantMillis(b)
        }

        let nowMonth = RecordDate.monthKey(nil)
        let thisMonthLogs = sortedLogs.filter {
            RecordDate.monthKey($0.watchedAt.isEmpty ? $0.createdAt : $0.watchedAt) == nowMonth
        }

        let doneCount = sortedLogs.filter { $0.status == .done }.count
        let doneRatePct = Double(doneCount) * 100.0 / Double(sortedLogs.count)

        let rated = sortedLogs.compactMap(\.rating).filter { $0 > 0 }
        let ratingFillPct = Double(rated.count) * 100.0 / Double(sortedLogs.count)
        let avgRating: Double? = rated.isEmpty ? nil : ((rated.reduce(0, +) / Double(rated.count)) * 10).rounded() / 10.0

        let withNotes = sortedLogs.filter { !($0.note?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true) }.count
        let noteFillPct = Double(withNotes) * 100.0 / Double(sortedLogs.count)

        // Previous week logs & posters (last 14 days fallback)
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let twoWeeksMs: Int64 = 14 * 24 * 3600 * 1000
        let recentLogs = sortedLogs.filter {
            let ts = RecordDate.parseInstantMillis($0.watchedAt.isEmpty ? $0.createdAt : $0.watchedAt)
            return (nowMs - ts) <= twoWeeksMs
        }
        var seenTitles = Set<String>()
        var recentPosters: [SeasonalRecapPoster] = []
        for log in (recentLogs.isEmpty ? Array(sortedLogs.prefix(6)) : recentLogs) {
            if seenTitles.insert(log.title.id).inserted {
                recentPosters.append(
                    SeasonalRecapPoster(
                        titleId: log.title.id,
                        title: log.title.name,
                        titleType: log.title.type.rawValue,
                        posterUrl: log.seasonPosterUrl ?? log.title.posterUrl,
                        count: 1,
                        lastLoggedAt: log.watchedAt.isEmpty ? log.createdAt : log.watchedAt
                    )
                )
                if recentPosters.count >= 6 { break }
            }
        }

        func topKey<T: Hashable>(_ items: [T]) -> T? {
            var counts: [T: Int] = [:]
            for item in items { counts[item, default: 0] += 1 }
            return counts.max(by: { $0.value < $1.value })?.key
        }

        let topType = topKey(sortedLogs.map { $0.title.type.rawValue })
        let topOtt = topKey(sortedLogs.compactMap { $0.ott?.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }) ?? "-"
        let topPlace = topKey(sortedLogs.compactMap { $0.place?.rawValue })
        let topOccasion = topKey(sortedLogs.compactMap { $0.occasion?.rawValue })

        var monthGenres: [String: Int] = [:]
        for log in thisMonthLogs {
            for g in (log.title.genres ?? []) where !g.isEmpty {
                monthGenres[g, default: 0] += 1
            }
        }
        let topMonthGenreEntry = monthGenres.max(by: { $0.value < $1.value })

        let latestIso = sortedLogs.first.map { $0.watchedAt.isEmpty ? $0.createdAt : $0.watchedAt }
        let daysSinceLastLog: Int? = latestIso.flatMap { RecordDate.parseDate($0) }.map {
            max(0, Int(Date().timeIntervalSince($0) / 86400))
        }
        var seenSeriesTitleIds = Set<String>()
        var continueSeries: WatchLog?
        for log in sortedLogs where log.title.type == .series {
            if seenSeriesTitleIds.insert(log.title.id).inserted {
                if log.status == .inProgress {
                    continueSeries = log
                    break
                }
            }
        }

        var statusCounts: [String: Int] = [:]
        var typeCounts: [String: Int] = [:]
        var ottCounts: [String: Int] = [:]
        var genreCounts: [String: Int] = [:]
        for log in sortedLogs {
            statusCounts[log.status.rawValue, default: 0] += 1
            typeCounts[log.title.type.rawValue, default: 0] += 1
            if let o = log.ott?.trimmingCharacters(in: .whitespacesAndNewlines), !o.isEmpty {
                ottCounts[o, default: 0] += 1
            }
            for g in (log.title.genres ?? []) where !g.isEmpty {
                genreCounts[g, default: 0] += 1
            }
        }

        let trend = TimelineMoments.groupLogsByMonth(sortedLogs)
            .prefix(6)
            .reversed()
            .map { MonthlyTrendPoint(month: $0.monthKey, count: $0.logs.count) }

        return PersonalReport(
            totalLogs: sortedLogs.count,
            thisMonthLogs: thisMonthLogs.count,
            doneRatePct: doneRatePct,
            ratingFillPct: ratingFillPct,
            noteFillPct: noteFillPct,
            topType: topType,
            topPlace: topPlace,
            topOccasion: topOccasion,
            streakDays: 1,
            longestStreakDays: 1,
            lastLoggedAt: latestIso,
            previousWeekLogs: recentLogs.count,
            previousWeekPosters: recentPosters,
            monthlyTopGenre: topMonthGenreEntry?.key,
            monthlyTopGenreCount: topMonthGenreEntry?.value ?? 0,
            daysSinceLastLog: daysSinceLastLog,
            continueSeriesTitleId: continueSeries?.title.id,
            continueSeriesTitle: continueSeries?.title.name,
            continueSeriesSeasonNumber: continueSeries?.seasonNumber,
            continueSeriesEpisodeNumber: continueSeries?.episodeNumber,
            seasonalRecap: nil,
            avgRating: avgRating,
            ratedLogs: rated.count,
            topOtt: topOtt,
            byStatus: statusCounts.map { StatusCountMetric(status: $0.key, count: $0.value) },
            byType: typeCounts.map { TypeCountMetric(type: $0.key, count: $0.value) },
            topOtts: ottCounts.sorted { $0.value > $1.value }.prefix(5).map { NameCountMetric(name: $0.key, count: $0.value) },
            monthlyTrend: trend,
            topGenres: genreCounts.sorted { $0.value > $1.value }.prefix(5).map { NameCountMetric(name: $0.key, count: $0.value) }
        )
    }

    public static func merging(remote: PersonalReport, localLogs: [WatchLog], now: Date = Date()) -> PersonalReport {
        let local = buildFromLocalLogs(localLogs)
        var merged = remote
        if merged.avgRating == nil { merged.avgRating = local.avgRating }
        if merged.ratedLogs == 0 { merged.ratedLogs = local.ratedLogs }
        if merged.topOtt == "-" { merged.topOtt = local.topOtt }
        if merged.byStatus.isEmpty { merged.byStatus = local.byStatus }
        if merged.byType.isEmpty { merged.byType = local.byType }
        if merged.topOtts.isEmpty { merged.topOtts = local.topOtts }
        if merged.monthlyTrend.isEmpty { merged.monthlyTrend = local.monthlyTrend }
        if merged.topGenres.isEmpty { merged.topGenres = local.topGenres }
        if let seasonal = merged.seasonalRecap {
            let keepYearEnd = seasonal.key == YearEndRecapBuilder.recapKey && YearEndRecapBuilder.period(now: now) != nil
            let keepH1 = seasonal.key == "2026-H1" && isH1RecapVisible(now: now)
            if !keepYearEnd && !keepH1 {
                merged.seasonalRecap = nil
            }
        }
        return merged
    }
}

// MARK: - 5b. YearEndRecapBuilder (`2026-YEAR`, KST Boundaries & Stateless B/C Share Card)

public struct YearEndRecapPeriod: Equatable, Sendable {
    public let startDate: String
    public let endDate: String
    public let isJanuary: Bool

    public init(startDate: String, endDate: String, isJanuary: Bool) {
        self.startDate = startDate
        self.endDate = endDate
        self.isJanuary = isJanuary
    }
}

public enum YearEndRecordIssue: String, Equatable, Sendable {
    case wishlist
    case newYear
    case outsideYear
}

public enum YearEndRecapSource: String, Equatable, Sendable {
    case server
    case local
}

public enum YearEndCardTheme: String, CaseIterable, Codable, Sendable {
    case film = "film"
    case postcard = "postcard"
}

public struct YearEndSummaryResult: Equatable, Sendable {
    public let recap: SeasonalRecap?
    public let hasWishlist: Bool

    public init(recap: SeasonalRecap?, hasWishlist: Bool) {
        self.recap = recap
        self.hasWishlist = hasWishlist
    }
}

public struct ResolvedYearEndRecap: Equatable, Sendable {
    public let recap: SeasonalRecap?
    public let source: YearEndRecapSource
    public let hasWishlist: Bool

    public init(recap: SeasonalRecap?, source: YearEndRecapSource, hasWishlist: Bool) {
        self.recap = recap
        self.source = source
        self.hasWishlist = hasWishlist
    }
}

public struct YearEndShareMoment: Codable, Equatable, Sendable {
    public let place: String?
    public let occasion: String?

    public init(place: String? = nil, occasion: String? = nil) {
        self.place = place
        self.occasion = occasion
    }
}

public struct YearEndSharePosterItem: Codable, Equatable, Sendable {
    public let title: String
    public let titleType: String
    public let posterUrl: String?

    public init(title: String, titleType: String, posterUrl: String?) {
        self.title = title
        self.titleType = titleType
        self.posterUrl = posterUrl
    }
}

public struct YearEndShareCardPayload: Codable, Equatable, Sendable {
    public let cardType: String
    public let recapKind: String
    public let recapKey: String
    public let theme: String
    public let format: String
    public let totalLogs: Int
    public let typeCounts: [String: Int]
    public let posterItems: [YearEndSharePosterItem]
    public let moment: YearEndShareMoment?

    public init(
        cardType: String = "recap",
        recapKind: String = "year-end",
        recapKey: String = YearEndRecapBuilder.recapKey,
        theme: String,
        format: String = "story",
        totalLogs: Int,
        typeCounts: [String: Int],
        posterItems: [YearEndSharePosterItem],
        moment: YearEndShareMoment? = nil
    ) {
        self.cardType = cardType
        self.recapKind = recapKind
        self.recapKey = recapKey
        self.theme = theme
        self.format = format
        self.totalLogs = totalLogs
        self.typeCounts = typeCounts
        self.posterItems = posterItems
        self.moment = moment
    }
}

public enum YearEndRecapBuilder {
    public static let recapKey = "2026-YEAR"
    public static let firstDay = "2026-01-01"
    public static let lastDay = "2026-12-31"
    public static let mediaOrder: [TitleType] = [.movie, .series, .book]

    private static func kstDate(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0, second: Int = 0) -> Date {
        var comps = DateComponents()
        comps.calendar = Calendar(identifier: .gregorian)
        comps.timeZone = RecordDate.kstTimeZone
        comps.year = year
        comps.month = month
        comps.day = day
        comps.hour = hour
        comps.minute = minute
        comps.second = second
        return Calendar(identifier: .gregorian).date(from: comps) ?? Date.distantPast
    }

    public static let visibleFrom: Date = kstDate(year: 2026, month: 12, day: 1, hour: 0, minute: 0, second: 0)
    public static let visibleUntil: Date = kstDate(year: 2027, month: 1, day: 11, hour: 0, minute: 0, second: 0)

    public static func kstDayString(from date: Date) -> String {
        let df = DateFormatter()
        df.calendar = Calendar(identifier: .gregorian)
        df.timeZone = RecordDate.kstTimeZone
        df.locale = Locale(identifier: "en_US_POSIX")
        df.dateFormat = "yyyy-MM-dd"
        return df.string(from: date)
    }

    public static func period(now: Date = Date()) -> YearEndRecapPeriod? {
        guard now >= visibleFrom && now < visibleUntil else { return nil }
        let today = kstDayString(from: now)
        let isJanuary = today > lastDay
        return YearEndRecapPeriod(
            startDate: firstDay,
            endDate: isJanuary ? lastDay : today,
            isJanuary: isJanuary
        )
    }

    public static func recordIssue(for log: WatchLog, period: YearEndRecapPeriod) -> YearEndRecordIssue? {
        if log.status == .wishlist { return .wishlist }
        let rawIso = log.watchedAt.isEmpty ? log.createdAt : log.watchedAt
        let day = RecordDate.recordDateInput(rawIso)
        if period.isJanuary && day > lastDay { return .newYear }
        if day < period.startDate || day > period.endDate { return .outsideYear }
        return nil
    }

    private static func isPreferred(_ lhs: WatchLog, over rhs: WatchLog, tieByLogId: Bool) -> Bool {
        let lhsDone = lhs.status == .done ? 1 : 0
        let rhsDone = rhs.status == .done ? 1 : 0
        if lhsDone != rhsDone { return lhsDone > rhsDone }

        let lhsRating = (lhs.rating ?? 0) >= 3 ? (lhs.rating ?? 0) : 0
        let rhsRating = (rhs.rating ?? 0) >= 3 ? (rhs.rating ?? 0) : 0
        if lhsRating != rhsRating { return lhsRating > rhsRating }

        let lhsMs = RecordDate.parseInstantMillis(lhs.watchedAt.isEmpty ? lhs.createdAt : lhs.watchedAt)
        let rhsMs = RecordDate.parseInstantMillis(rhs.watchedAt.isEmpty ? rhs.createdAt : rhs.watchedAt)
        if lhsMs != rhsMs { return lhsMs > rhsMs }

        if tieByLogId {
            return lhs.id.lowercased() < rhs.id.lowercased()
        } else {
            return lhs.title.id.lowercased() < rhs.title.id.lowercased()
        }
    }

    private static func topCode(from counts: [String: Int]) -> String {
        counts.sorted { lhs, rhs in
            if lhs.value != rhs.value { return lhs.value > rhs.value }
            return lhs.key < rhs.key
        }.first?.key ?? "-"
    }

    private static func posterUrl(for log: WatchLog) -> String? {
        if let season = log.seasonPosterUrl?.trimmingCharacters(in: .whitespacesAndNewlines), !season.isEmpty {
            return season
        }
        if let base = log.title.posterUrl?.trimmingCharacters(in: .whitespacesAndNewlines), !base.isEmpty {
            return base
        }
        return nil
    }

    public static func summarizeLogs(_ logs: [WatchLog], period: YearEndRecapPeriod) -> YearEndSummaryResult {
        var titles: [String: [WatchLog]] = [:]
        var types: [String: Int] = [:]
        var places: [String: Int] = [:]
        var occasions: [String: Int] = [:]
        var totalLogs = 0
        var doneCount = 0
        var noteCount = 0
        var hasWishlist = false

        for log in logs {
            let rawIso = log.watchedAt.isEmpty ? log.createdAt : log.watchedAt
            let day = RecordDate.recordDateInput(rawIso)
            if day < period.startDate || day > period.endDate { continue }
            if log.status == .wishlist {
                hasWishlist = true
                continue
            }
            guard log.status == .done || log.status == .inProgress else { continue }

            totalLogs += 1
            if log.status == .done { doneCount += 1 }
            if let note = log.note?.trimmingCharacters(in: .whitespacesAndNewlines), !note.isEmpty {
                noteCount += 1
            }
            types[log.title.type.rawValue, default: 0] += 1
            if let place = log.place { places[place.rawValue, default: 0] += 1 }
            if let occasion = log.occasion { occasions[occasion.rawValue, default: 0] += 1 }
            titles[log.title.id, default: []].append(log)
        }

        guard totalLogs > 0 else {
            return YearEndSummaryResult(recap: nil, hasWishlist: hasWishlist)
        }

        let rankedGroups: [[WatchLog]] = titles.values.map { group in
            group.sorted { isPreferred($0, over: $1, tieByLogId: true) }
        }.sorted { lhs, rhs in
            guard let a = lhs.first, let b = rhs.first else { return false }
            return isPreferred(a, over: b, tieByLogId: false)
        }

        let posters: [SeasonalRecapPoster] = rankedGroups.prefix(6).compactMap { records in
            guard let best = records.first else { return nil }
            let chosenPoster = records.compactMap(posterUrl(for:)).first
            let latestWatched = records.reduce(best.watchedAt.isEmpty ? best.createdAt : best.watchedAt) { latest, item in
                let candidate = item.watchedAt.isEmpty ? item.createdAt : item.watchedAt
                return RecordDate.parseInstantMillis(candidate) > RecordDate.parseInstantMillis(latest) ? candidate : latest
            }
            return SeasonalRecapPoster(
                titleId: best.title.id,
                title: best.title.name,
                titleType: best.title.type.rawValue,
                posterUrl: chosenPoster,
                count: records.count,
                lastLoggedAt: latestWatched
            )
        }

        let normalizedTypeCounts: [String: Int] = [
            TitleType.movie.rawValue: types[TitleType.movie.rawValue] ?? 0,
            TitleType.series.rawValue: types[TitleType.series.rawValue] ?? 0,
            TitleType.book.rawValue: types[TitleType.book.rawValue] ?? 0
        ]

        let recap = SeasonalRecap(
            key: recapKey,
            startDate: period.startDate,
            endDate: period.endDate,
            totalLogs: totalLogs,
            topType: topCode(from: types),
            topPlace: topCode(from: places),
            topOccasion: topCode(from: occasions),
            doneRatePct: ((Double(doneCount) / Double(totalLogs)) * 1000.0).rounded() / 10.0,
            noteFillPct: ((Double(noteCount) / Double(totalLogs)) * 1000.0).rounded() / 10.0,
            posters: posters,
            typeCounts: normalizedTypeCounts
        )
        return YearEndSummaryResult(recap: recap, hasWishlist: hasWishlist)
    }

    public static func resolveRecap(
        period: YearEndRecapPeriod,
        localLogs: [WatchLog],
        hasPendingSync: Bool,
        serverReport: PersonalReport?
    ) -> ResolvedYearEndRecap {
        let localSummary = summarizeLogs(localLogs, period: period)
        let serverRecap: SeasonalRecap? = {
            guard let candidate = serverReport?.seasonalRecap,
                  candidate.key == recapKey,
                  candidate.startDate == period.startDate,
                  candidate.endDate == period.endDate,
                  candidate.totalLogs > 0,
                  !candidate.posters.isEmpty else {
                return nil
            }
            return candidate
        }()

        if hasPendingSync || (serverRecap == nil && localSummary.recap != nil) {
            return ResolvedYearEndRecap(
                recap: localSummary.recap,
                source: .local,
                hasWishlist: localSummary.hasWishlist
            )
        }
        if let serverRecap {
            return ResolvedYearEndRecap(
                recap: serverRecap,
                source: .server,
                hasWishlist: localSummary.hasWishlist
            )
        }
        return ResolvedYearEndRecap(
            recap: nil,
            source: serverReport != nil ? .server : .local,
            hasWishlist: localSummary.hasWishlist
        )
    }

    public static func moment(from recap: SeasonalRecap) -> YearEndShareMoment? {
        let validPlace: String? = {
            guard let raw = recap.topPlace?.trimmingCharacters(in: .whitespacesAndNewlines),
                  raw != "-",
                  Place(rawValue: raw) != nil else {
                return nil
            }
            return raw
        }()
        let validOccasion: String? = {
            guard let raw = recap.topOccasion?.trimmingCharacters(in: .whitespacesAndNewlines),
                  raw != "-",
                  Occasion(rawValue: raw) != nil else {
                return nil
            }
            return raw
        }()
        guard validPlace != nil || validOccasion != nil else { return nil }
        return YearEndShareMoment(place: validPlace, occasion: validOccasion)
    }

    public static func normalizedTypeCounts(for recap: SeasonalRecap) -> [String: Int] {
        if let counts = recap.typeCounts {
            let m = max(0, counts["movie"] ?? 0)
            let s = max(0, counts["series"] ?? 0)
            let b = max(0, counts["book"] ?? 0)
            if m + s + b == recap.totalLogs {
                return ["movie": m, "series": s, "book": b]
            }
        }
        var m = 0
        var s = 0
        var b = 0
        for p in recap.posters {
            let c = max(1, p.count)
            switch (p.titleType ?? "movie").lowercased() {
            case "series": s += c
            case "book": b += c
            default: m += c
            }
        }
        let sum = m + s + b
        let diff = recap.totalLogs - sum
        if diff != 0 {
            switch (recap.topType ?? "movie").lowercased() {
            case "series": s = max(0, s + diff)
            case "book": b = max(0, b + diff)
            default: m = max(0, m + diff)
            }
        }
        return ["movie": m, "series": s, "book": b]
    }

    /// Unwraps Kakao proxy book thumbs and whitelists portable catalog cover URLs matching Web `yearEndCoverUrl`.
    public static func canonicalCoverUrl(_ source: String?) -> String? {
        guard let raw = source?.trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty,
              raw.count <= 2048 else {
            return nil
        }
        var candidate = raw
        if let comps = URLComponents(string: raw),
           comps.host?.lowercased() == "search1.kakaocdn.net",
           let fname = comps.queryItems?.first(where: { $0.name == "fname" })?.value,
           !fname.isEmpty {
            candidate = fname.removingPercentEncoding ?? fname
        }

        guard var comps = URLComponents(string: candidate),
              let scheme = comps.scheme?.lowercased(),
              (scheme == "https" || scheme == "http"),
              comps.user == nil,
              comps.password == nil,
              comps.port == nil,
              let host = comps.host?.lowercased() else {
            return nil
        }
        comps.scheme = "https"
        comps.fragment = nil
        let path = comps.path

        if host == "image.tmdb.org" {
            let pattern = #"^/t/p/(?:w\d+|original)/[A-Za-z0-9._-]+$"#
            if path.range(of: pattern, options: .regularExpression) != nil {
                let normalizedPath = path.replacingOccurrences(
                    of: #"/p/[^/]+/"#,
                    with: "/p/w780/",
                    options: .regularExpression
                )
                return "https://image.tmdb.org\(normalizedPath)"
            }
            return nil
        }

        if host == "t1.daumcdn.net" {
            if path.range(of: #"^/lbook/image/\d+$"#, options: .regularExpression) != nil {
                if let ts = comps.queryItems?.first(where: { $0.name == "timestamp" })?.value,
                   ts.range(of: #"^\d+$"#, options: .regularExpression) != nil {
                    return "https://t1.daumcdn.net\(path)?timestamp=\(ts)"
                }
                return "https://t1.daumcdn.net\(path)"
            }
            return nil
        }

        if host == "books.google.com" && path == "/books/content" {
            if let id = comps.queryItems?.first(where: { $0.name == "id" })?.value,
               id.range(of: #"^[A-Za-z0-9_-]+$"#, options: .regularExpression) != nil {
                return "https://books.google.com/books/content?id=\(id)&printsec=frontcover&img=1&zoom=1"
            }
            return nil
        }

        if host == "bookthumb-phinf.pstatic.net" || host == "shopping-phinf.pstatic.net" {
            if path.range(of: #"^/(?:cover/|main_)[A-Za-z0-9._/-]+$"#, options: .regularExpression) != nil {
                return "https://\(host)\(path)"
            }
            return nil
        }

        return nil
    }

    public static func buildSharePayload(
        recap: SeasonalRecap,
        theme: YearEndCardTheme,
        includeMoment: Bool
    ) -> YearEndShareCardPayload? {
        guard recap.totalLogs > 0 else { return nil }
        let items: [YearEndSharePosterItem] = recap.posters.prefix(6).compactMap { poster in
            let trimmedTitle = String(poster.title.trimmingCharacters(in: .whitespacesAndNewlines).prefix(240))
            guard !trimmedTitle.isEmpty else { return nil }
            let rawType = (poster.titleType ?? "movie").lowercased()
            let validType = (rawType == "series" || rawType == "book") ? rawType : "movie"
            return YearEndSharePosterItem(
                title: trimmedTitle,
                titleType: validType,
                posterUrl: canonicalCoverUrl(poster.posterUrl)
            )
        }
        guard !items.isEmpty, items.count <= recap.totalLogs else { return nil }

        let counts = normalizedTypeCounts(for: recap)
        let selectedMoment = includeMoment ? moment(from: recap) : nil
        return YearEndShareCardPayload(
            theme: theme.rawValue,
            format: "story",
            totalLogs: recap.totalLogs,
            typeCounts: counts,
            posterItems: items,
            moment: selectedMoment
        )
    }
}

// MARK: - 6. ShareIntentParser & TitleFallback & CsvExporter

public struct ParsedSharedContent: Equatable, Sendable {
    public let query: String
    public let suggestedPlatform: String?
    public let suggestedTypeTab: String

    public init(query: String, suggestedPlatform: String? = nil, suggestedTypeTab: String = "all") {
        self.query = query
        self.suggestedPlatform = suggestedPlatform
        self.suggestedTypeTab = suggestedTypeTab
    }
}

public enum ShareIntentParser {
    private static let hostToPlatform: [(String, String, String)] = [
        ("netflix.com", "Netflix", "all"),
        ("tving.com", "TVING", "all"),
        ("wavve.com", "Wavve", "all"),
        ("coupangplay.com", "Coupang Play", "all"),
        ("disneyplus.com", "Disney+", "all"),
        ("watcha.com", "Watcha", "all"),
        ("primevideo.com", "Prime Video", "all"),
        ("tv.apple.com", "Apple TV+", "all"),
        ("laftel.net", "Laftel", "series"),
        ("youtube.com", "YouTube", "all"),
        ("youtu.be", "YouTube", "all"),
        ("books.apple.com", "Apple Books", "book"),
        ("play.google.com/store/books", "플레이북", "book"),
        ("amazon.com", "Amazon", "book"),
        ("ridibooks.com", "리디", "book"),
        ("millie.co.kr", "밀리의서재", "book"),
        ("yes24.com", "예스24", "book"),
        ("kyobobook.co.kr", "교보문고", "book"),
        ("aladin.co.kr", "알라딘", "book")
    ]

    private static let trailingSiteSuffixes = [
        " - Netflix",
        " | Netflix",
        " | 넷플릭스",
        " - 넷플릭스",
        " - YouTube",
        " | YouTube",
        " | 교보문고",
        " - 교보문고",
        " - 알라딘",
        " | 알라딘",
        " - 예스24",
        " | 예스24",
        " - 리디",
        " | 리디",
        " - 리디북스",
        " | 리디북스",
        " | TVING",
        " - TVING",
        " | 티빙",
        " - 티빙",
        " | 쿠팡플레이",
        " - 쿠팡플레이",
        " | 웨이브",
        " - 웨이브",
        " | Disney+",
        " - Disney+",
        " - Apple Books",
        " - Apple TV",
        " - Amazon",
        " - 밀리의서재",
        " | 밀리의서재",
        " - Watcha",
        " | Watcha"
    ]

    public static func parse(sharedText: String?, subject: String? = nil) -> ParsedSharedContent {
        let rawText = (sharedText ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let rawSubject = (subject ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let combined = "\(rawSubject)\n\(rawText)".trimmingCharacters(in: .whitespacesAndNewlines)

        var platform: String?
        var typeTab = "all"

        let lowered = combined.lowercased()
        for (domain, label, tab) in hostToPlatform {
            if lowered.contains(domain) {
                platform = label
                typeTab = tab
                break
            }
        }

        // Remove URLs
        let withoutUrls = combined.replacingOccurrences(
            of: #"https?://\S+"#,
            with: " ",
            options: .regularExpression
        )

        // Check quoted title first: 「...」, 『...』, "...", '...'
        let quotePatterns = [
            #"「([^」]{1,60})」"#,
            #"『([^』]{1,60})』"#,
            #""([^"]{1,60})""#,
            #"“([^”]{1,60})”"#
        ]
        for pattern in quotePatterns {
            if let regex = try? NSRegularExpression(pattern: pattern),
               let match = regex.firstMatch(in: withoutUrls, range: NSRange(withoutUrls.startIndex..., in: withoutUrls)),
               let range = Range(match.range(at: 1), in: withoutUrls) {
                let extracted = String(withoutUrls[range]).trimmingCharacters(in: .whitespacesAndNewlines)
                if !extracted.isEmpty {
                    return ParsedSharedContent(query: extracted, suggestedPlatform: platform, suggestedTypeTab: typeTab)
                }
            }
        }

        var cleaned = withoutUrls
            .replacingOccurrences(of: "\n", with: " ")
            .replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)

        for suffix in trailingSiteSuffixes {
            if cleaned.lowercased().hasSuffix(suffix.lowercased()), cleaned.count > suffix.count {
                cleaned = String(cleaned.dropLast(suffix.count)).trimmingCharacters(in: .whitespacesAndNewlines)
                break
            }
        }

        return ParsedSharedContent(
            query: String(cleaned.prefix(60)),
            suggestedPlatform: platform,
            suggestedTypeTab: typeTab
        )
    }
}

public enum TitleFallback {
    public static func selectPopularTitleFillers(
        discussions: [DiscussionListItem],
        popularTitles: [TitleSearchItem],
        missingCount: Int
    ) -> [TitleSearchItem] {
        guard missingCount > 0 else { return [] }
        let existingKeys = Set(discussions.flatMap { d -> [String] in
            var keys = [d.titleName.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()]
            if let p = d.titleProvider, let pid = d.titleProviderId {
                keys.append("\(p.rawValue):\(d.titleType.rawValue):\(pid)")
            }
            return keys
        })
        var results: [TitleSearchItem] = []
        for item in popularTitles {
            let key1 = item.name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            let key2 = "\(item.provider.rawValue):\(item.type.rawValue):\(item.providerId)"
            if !existingKeys.contains(key1) && !existingKeys.contains(key2) {
                results.append(item)
                if results.count >= missingCount { break }
            }
        }
        return results
    }
}

public enum CsvExporter {
    private static let formulaLeadScalars: Set<Unicode.Scalar> = ["=", "+", "-", "@", "\t", "\r"]
    private static let quoteTriggerScalars: Set<Unicode.Scalar> = [",", "\"", "\t", "\n", "\r"]

    private static let numericRatingFormatter: NumberFormatter = {
        let nf = NumberFormatter()
        nf.locale = Locale(identifier: "en_US_POSIX")
        nf.numberStyle = .decimal
        nf.usesGroupingSeparator = false
        nf.minimumFractionDigits = 0
        nf.maximumFractionDigits = 6
        return nf
    }()

    public static func buildCsv(_ logs: [WatchLog], locale: String = "ko") -> String {
        let isEn = locale == "en"
        var rows: [String] = []
        // Preserve existing A..I positions, normalize E (numeric rating) & KO F (플랫폼), append J (Date) & K (Feeling) (#263).
        let header = isEn
            ? "Title,Type,Year,Status,Rating,Platform,Place,Occasion,Note,Date,Feeling"
            : "제목,유형,연도,상태,평점,플랫폼,장소,상황,메모,기록일,느낌"
        rows.append("\u{FEFF}\(header)")
        for log in logs {
            let typeLabel: String = {
                switch log.title.type {
                case .movie: return isEn ? "Movie" : "영화"
                case .series: return isEn ? "Series" : "시리즈"
                case .book: return isEn ? "Book" : "책"
                }
            }()
            let statusLabel = OttlineStrings.statusLabel(log.status, type: log.title.type, locale: locale)
            let numericRating = formatNumericRating(log.rating)
            let feelingText = RecordFeelings.resolveFeeling(rating: log.rating, isBook: log.title.type == .book, locale: locale)?.label ?? ""
            let placeText = log.place.map { OttlineStrings.placeLabel($0, locale: locale) } ?? ""
            let occasionText = log.occasion.map { OttlineStrings.occasionLabel($0, locale: locale) } ?? ""
            let rawIso = log.watchedAt.isEmpty ? log.createdAt : log.watchedAt
            let dateText = RecordDate.parseDate(rawIso) != nil ? RecordDate.recordDateInput(rawIso) : ""
            let row = [
                escapeCsvStringField(log.title.name),
                escapeCsvStringField(typeLabel),
                log.title.year.map(String.init) ?? "",
                escapeCsvStringField(statusLabel),
                numericRating,
                escapeCsvStringField(log.ott ?? ""),
                escapeCsvStringField(placeText),
                escapeCsvStringField(occasionText),
                escapeCsvStringField(log.note ?? ""),
                escapeCsvStringField(dateText),
                escapeCsvStringField(feelingText)
            ].joined(separator: ",")
            rows.append(row)
        }
        return rows.joined(separator: "\r\n")
    }

    public static func writeTemporaryCsvFile(logs: [WatchLog], locale: String = "ko") -> URL? {
        let csv = buildCsv(logs, locale: locale)
        guard let data = csv.data(using: .utf8) else { return nil }
        let fileName = "ottline-logs-\(RecordDate.todayDateString()).csv"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(fileName)
        do {
            try data.write(to: url, options: .atomic)
            return url
        } catch {
            return nil
        }
    }

    private static func formatNumericRating(_ rating: Double?) -> String {
        guard let r = rating, RecordFeelings.isValidRating(r) else { return "" }
        return numericRatingFormatter.string(from: NSNumber(value: r)) ?? ""
    }

    private static func escapeCsvStringField(_ value: String) -> String {
        let guarded: String = {
            guard let first = value.unicodeScalars.first, formulaLeadScalars.contains(first) else {
                return value
            }
            return "'\(value)"
        }()
        if guarded.unicodeScalars.contains(where: { quoteTriggerScalars.contains($0) }) {
            let escaped = guarded.replacingOccurrences(of: "\"", with: "\"\"")
            return "\"\(escaped)\""
        }
        return guarded
    }
}

// MARK: - 7. Shared `ottline://` Quick Record & Browser Handoff Deep Link Parser

public struct ParsedQuickRecordLink: Equatable, Sendable {
    public var query: String
    public var typeTab: String // "all" | "video" | "movie" | "series" | "book"
    public var platform: String?
    public var titleId: String?

    public init(query: String = "", typeTab: String = "all", platform: String? = nil, titleId: String? = nil) {
        self.query = query
        self.typeTab = typeTab
        self.platform = platform
        self.titleId = titleId
    }
}

public struct ParsedBrowserHandoff: Equatable, Sendable {
    public var status: String?
    public var userId: String?
    public var deviceId: String?
    public var pairingCode: String?
    public var nickname: String?
    public var personaKey: PersonaKey?

    public init(
        status: String? = nil,
        userId: String? = nil,
        deviceId: String? = nil,
        pairingCode: String? = nil,
        nickname: String? = nil,
        personaKey: PersonaKey? = nil
    ) {
        self.status = status
        self.userId = userId
        self.deviceId = deviceId
        self.pairingCode = pairingCode
        self.nickname = nickname
        self.personaKey = personaKey
    }
}

public enum OttlineIncomingLink: Equatable, Sendable {
    case browserHandoff(ParsedBrowserHandoff)
    case quickRecord(ParsedQuickRecordLink)
    case tab(TopLevelTab)
    case overlay(ActiveOverlayScreen)
    case unknown
}

public enum OttlineDeepLinkParser {
    public static func parse(_ url: URL) -> OttlineIncomingLink {
        let components = URLComponents(url: url, resolvingAgainstBaseURL: false)
        let queryItems = components?.queryItems ?? []

        func firstNonEmpty(_ names: String...) -> String? {
            for name in names {
                if let raw = queryItems.first(where: { $0.name.caseInsensitiveCompare(name) == .orderedSame })?.value {
                    let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !trimmed.isEmpty {
                        return trimmed
                    }
                }
            }
            return nil
        }

        let rawPath = url.path
        let path = rawPath.lowercased()
        let host = (url.host ?? "").lowercased()

        let handoffVal = firstNonEmpty("handoff")?.lowercased()
        let status = firstNonEmpty("status")?.lowercased()
        let uid = firstNonEmpty("user_id", "userId")
        let did = firstNonEmpty("device_id", "deviceId")
        let code = firstNonEmpty("pairing_code", "code")?.uppercased()

        if host == "handoff"
            || handoffVal == "1"
            || handoffVal == "true"
            || (host == "open" && (status != nil || code != nil || (uid != nil && did != nil))) {
            return .browserHandoff(ParsedBrowserHandoff(
                status: status,
                userId: uid,
                deviceId: did,
                pairingCode: code,
                nickname: firstNonEmpty("nickname"),
                personaKey: PersonaKey.fromWire(firstNonEmpty("persona_key", "personaKey"))
            ))
        }

        let quickVal = firstNonEmpty("quick")?.lowercased()
        if host == "quick" || host == "quick-record" || quickVal == "1" || quickVal == "true" {
            let query = firstNonEmpty("q", "title", "query", "capture_title") ?? ""
            let platform = firstNonEmpty("platform", "capture_platform")
            let rawType = firstNonEmpty("type", "capture_type")?.lowercased() ?? "all"
            let allowedTypes: Set<String> = ["all", "video", "movie", "series", "book"]
            let typeTab = allowedTypes.contains(rawType) ? rawType : "all"
            let titleId = firstNonEmpty("title_id", "id")
            return .quickRecord(ParsedQuickRecordLink(
                query: query,
                typeTab: typeTab,
                platform: platform,
                titleId: titleId
            ))
        }

        if host == "timeline" || path.contains("/timeline") {
            return .tab(.timeline)
        }
        if host == "public" {
            if let discussionId = rawPath.split(separator: "/").last.map(String.init), !discussionId.isEmpty {
                return .overlay(.publicDiscussion(discussionId))
            }
            return .tab(.together)
        }
        if host == "together" || path == "/public" || path.hasSuffix("/public") {
            return .tab(.together)
        }
        if path.contains("/public/") {
            if let discussionId = rawPath.split(separator: "/").last.map(String.init), !discussionId.isEmpty {
                return .overlay(.publicDiscussion(discussionId))
            }
        }
        if host == "account" || path.contains("/account") || path.contains("/myspace") {
            return .tab(.mySpace)
        }
        if host == "report" || path.contains("/report") {
            return .overlay(.report)
        }
        if host == "bookshelf" || path.contains("/bookshelf") {
            return .overlay(.bookshelf(firstNonEmpty("kdc").flatMap(Int.init)))
        }
        if host == "title" || host == "titles" || path.contains("/titles/") || path.contains("/title/") {
            if let titleId = rawPath.split(separator: "/").last.map(String.init), !titleId.isEmpty {
                return .overlay(.titleDetail(titleId))
            }
        }
        if path.contains("/guide/") {
            let slug = rawPath.split(separator: "/").last.map(String.init)
            return .overlay(.guides(slug))
        }
        if path.hasSuffix("/guide") {
            return .overlay(.guides(nil))
        }
        if path.contains("/about") {
            return .overlay(.about)
        }
        if path.contains("/faq") {
            return .overlay(.faq)
        }
        if path.contains("/privacy") {
            return .overlay(.privacy)
        }
        if path.contains("/feedback") {
            return .overlay(.feedback(nil))
        }

        return .unknown
    }
}
