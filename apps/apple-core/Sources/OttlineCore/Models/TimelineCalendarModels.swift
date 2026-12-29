import Foundation

public enum TimelineViewMode: String, Codable, CaseIterable, Equatable, Sendable {
    case list
    case calendar
}

public enum CalendarMedia: String, Codable, CaseIterable, Equatable, Sendable {
    case all = "ALL"
    case video = "video"
    case book = "book"

    public var queryParam: String {
        switch self {
        case .all: return "all"
        case .video: return "video"
        case .book: return "book"
        }
    }

    public var typeFilterKey: String {
        switch self {
        case .all: return "all"
        case .video: return "video"
        case .book: return "book"
        }
    }

    public static func fromTypeFilter(_ raw: String?) -> CalendarMedia {
        switch raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "book": return .book
        case "video", "movie", "series", "tv": return .video
        default: return .all
        }
    }
}

public enum CalendarLoadState: String, Equatable, Sendable {
    case loading
    case complete
    case offline
    case partial
    case error
    case unconnected
}

public enum RecallWindow: String, Codable, Equatable, Sendable {
    case year = "year"
    case sixMonths = "six_months"
    case month = "month"
}

public struct CalendarMonthPageResponse: Codable, Equatable, Sendable {
    public var items: [WatchLog]
    public var from: String
    public var to: String
    public var asOf: String
    public var nextCursor: String?
    public var complete: Bool

    public init(
        items: [WatchLog] = [],
        from: String,
        to: String,
        asOf: String,
        nextCursor: String? = nil,
        complete: Bool
    ) {
        self.items = items
        self.from = from
        self.to = to
        self.asOf = asOf
        self.nextCursor = nextCursor
        self.complete = complete
    }
}

public struct RecallCandidateDto: Codable, Equatable, Sendable {
    public var window: String
    public var record: WatchLog

    public init(window: String, record: WatchLog) {
        self.window = window
        self.record = record
    }
}

public struct RecallEvaluationResponse: Codable, Equatable, Sendable {
    public var eligibility: String
    public var evaluationId: String
    public var policyVersion: String
    public var evaluatedAt: String
    public var localDate: String
    public var weekStart: String
    public var candidate: RecallCandidateDto?

    public init(
        eligibility: String,
        evaluationId: String,
        policyVersion: String,
        evaluatedAt: String,
        localDate: String,
        weekStart: String,
        candidate: RecallCandidateDto? = nil
    ) {
        self.eligibility = eligibility
        self.evaluationId = evaluationId
        self.policyVersion = policyVersion
        self.evaluatedAt = evaluatedAt
        self.localDate = localDate
        self.weekStart = weekStart
        self.candidate = candidate
    }
}

public struct CalendarMonthResult: Equatable, Sendable {
    public var state: CalendarLoadState
    public var records: [WatchLog]
    public var asOf: String?

    public init(state: CalendarLoadState = .loading, records: [WatchLog] = [], asOf: String? = nil) {
        self.state = state
        self.records = records
        self.asOf = asOf
    }
}

public struct RecallUiModel: Equatable, Identifiable, Sendable {
    public var evaluationId: String
    public var policyVersion: String
    public var weekStart: String
    public var window: RecallWindow
    public var record: WatchLog

    public var id: String { "\(evaluationId):\(record.id)" }

    public init(
        evaluationId: String,
        policyVersion: String,
        weekStart: String,
        window: RecallWindow,
        record: WatchLog
    ) {
        self.evaluationId = evaluationId
        self.policyVersion = policyVersion
        self.weekStart = weekStart
        self.window = window
        self.record = record
    }
}

/// Typed analytics property value so `complete` is encoded as a real JSON boolean (`true`/`false`),
/// never as a string `"true"`/`"false"` (#344).
public enum CalendarAnalyticsValue: Codable, Equatable, Sendable {
    case string(String)
    case bool(Bool)

    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if let boolValue = try? container.decode(Bool.self) {
            self = .bool(boolValue)
            return
        }
        if let stringValue = try? container.decode(String.self) {
            self = .string(stringValue)
            return
        }
        throw DecodingError.typeMismatch(
            CalendarAnalyticsValue.self,
            DecodingError.Context(codingPath: decoder.codingPath, debugDescription: "Expected Bool or String")
        )
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .bool(let value):
            try container.encode(value)
        case .string(let value):
            try container.encode(value)
        }
    }
}

public struct CalendarAnalyticsEventRequest: Codable, Equatable, Sendable {
    public var eventId: String
    public var eventName: String
    public var platform: String
    public var sessionId: String
    public var clientVersion: String
    public var occurredAt: String
    public var properties: [String: CalendarAnalyticsValue]

    public init(
        eventId: String,
        eventName: String,
        platform: String,
        sessionId: String,
        clientVersion: String,
        occurredAt: String,
        properties: [String: CalendarAnalyticsValue] = [:]
    ) {
        self.eventId = eventId
        self.eventName = eventName
        self.platform = platform
        self.sessionId = sessionId
        self.clientVersion = clientVersion
        self.occurredAt = occurredAt
        self.properties = properties
    }
}

public enum CalendarEventSendOutcome: Equatable, Sendable {
    case sent
    case dropBadRequest
    case retryableFailure
}

public enum CalendarFocusRestoreTarget: Equatable, Hashable, Sendable {
    case day(String)
    case record(day: String, logId: String)
    case recallCard
    case viewToggle
}

public enum TimelineCalendarCoordinateSpace {
    public static let scroll = "ottline.timeline.scroll"
}

public struct TimelineListQuery: Equatable, Hashable, Sendable {
    public var contentType: String?
    public var status: LogStatus?
    public var origin: LogOrigin?
    public var ott: String?
    public var place: Place?
    public var occasion: Occasion?
    public var query: String?
    public var userId: String?

    public init(
        typeFilter: String = "all",
        status: LogStatus? = nil,
        origin: LogOrigin? = nil,
        platformFilter: String = "",
        place: Place? = nil,
        occasion: Occasion? = nil,
        searchQuery: String = "",
        userId: String? = nil
    ) {
        let trimmedType = typeFilter.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        self.contentType = (trimmedType.isEmpty || trimmedType == "all") ? nil : trimmedType
        self.status = status
        self.origin = origin
        let trimmedOtt = platformFilter.trimmingCharacters(in: .whitespacesAndNewlines)
        self.ott = trimmedOtt.isEmpty ? nil : trimmedOtt
        self.place = place
        self.occasion = occasion
        let trimmedQuery = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        self.query = trimmedQuery.isEmpty ? nil : trimmedQuery
        let trimmedUserId = userId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        self.userId = trimmedUserId.isEmpty ? nil : trimmedUserId
    }
}

public struct TimelineListLoadTrigger: Equatable, Hashable, Sendable {
    public var isCalendarMode: Bool
    public var futureMode: Bool
    public var query: TimelineListQuery

    public init(isCalendarMode: Bool, futureMode: Bool, query: TimelineListQuery) {
        self.isCalendarMode = isCalendarMode
        self.futureMode = futureMode
        self.query = query
    }
}

public struct TimelineCalendarNavigationState: Equatable, Sendable {
    public var viewMode: TimelineViewMode
    public var month: String
    public var selectedDay: String?
    public var media: CalendarMedia
    public var includeWishlist: Bool
    public var focusedDay: String?
    public var lastReturnFocusTarget: CalendarFocusRestoreTarget?
    public var calendarScrollAnchorId: String?

    public init(
        viewMode: TimelineViewMode = .list,
        month: String,
        selectedDay: String? = nil,
        media: CalendarMedia = .all,
        includeWishlist: Bool = false,
        focusedDay: String? = nil,
        lastReturnFocusTarget: CalendarFocusRestoreTarget? = nil,
        calendarScrollAnchorId: String? = nil
    ) {
        self.viewMode = viewMode
        self.month = month
        self.selectedDay = selectedDay
        self.media = media
        self.includeWishlist = includeWishlist
        self.focusedDay = focusedDay
        self.lastReturnFocusTarget = lastReturnFocusTarget
        self.calendarScrollAnchorId = calendarScrollAnchorId
    }
}
