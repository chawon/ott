import Combine
import Foundation
import Network

public final class OttlineNetworkReachability: @unchecked Sendable {
    public static let shared = OttlineNetworkReachability()

    private let monitor = NWPathMonitor()
    private let queue = DispatchQueue(label: "app.ottline.network.reachability")
    private let lock = NSLock()
    private var _isOnline: Bool = true

    public var isOnline: Bool {
        lock.withLock { _isOnline }
    }

    private init() {
        monitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            self.lock.withLock {
                self._isOnline = (path.status == .satisfied)
            }
        }
        monitor.start(queue: queue)
    }
}

public struct IncompleteCalendarReadError: Error, Sendable {
    public let message: String

    public init(_ message: String) {
        self.message = message
    }
}

private struct CheckedMonthSnapshot: Sendable {
    let ids: Set<String>
    let asOf: String
}

private struct CachedRecallResult: Sendable {
    let scopeKey: String
    let revision: Int
    let response: RecallEvaluationResponse
}

private struct CachedUnknownRecall: Sendable {
    let scopeKey: String
    let evaluationId: String
}

private struct RecallDismissalRecord: Codable, Sendable {
    let weekStart: String
    let ids: [String]
}

struct PendingCalendarAnalyticsEvent: Codable, Equatable, Sendable {
    let eventId: String
    let eventName: String
    let occurredAt: String
    let sessionId: String
    let ownerUserId: String?
    let clientId: String
    let properties: [String: CalendarAnalyticsValue]
}

/// Shared coordinator for monthly calendar loading, recall evaluation/dismissal, navigation state,
/// and `#344` calendar/recall analytics queuing (remote emission OFF by default until HQ enables it).
public final class TimelineCalendarCoordinator: ObservableObject, @unchecked Sendable {
    /// Disabled by default until `#344` production ingestion is confirmed live by HQ.
    public static let defaultRemoteAnalyticsEnabled: Bool = false

    public static let recallPolicyVersion = "v1"
    public static let eventCalendarEntryImpression = "calendar_entry_impression"
    public static let eventCalendarOpen = "calendar_open"
    public static let eventCalendarMonthChange = "calendar_month_change"
    public static let eventCalendarDaySelect = "calendar_day_select"
    public static let eventRecallEligibility = "recall_eligibility"
    public static let eventRecallImpression = "recall_impression"
    public static let eventRecallDetailOpen = "recall_detail_open"

    private static let calendarEvents: Set<String> = [
        eventCalendarEntryImpression,
        eventCalendarOpen,
        eventCalendarMonthChange,
        eventCalendarDaySelect
    ]
    private static let recallEvents: Set<String> = [
        eventRecallEligibility,
        eventRecallImpression,
        eventRecallDetailOpen
    ]
    private static let validEligibilities: Set<String> = ["eligible", "ineligible", "unknown"]
    private static let validSources: Set<String> = ["server", "local", "unknown"]

    private static let dismissalKeyPrefix = "ottline.v2.calendar.recall_dismissed."
    private static let pendingEventsKey = "ottline.v2.calendar.pending_events"
    private static let seenRecallKeysKey = "ottline.v2.calendar.seen_recall_keys"
    private static let maxCheckedMonths = 24
    private static let maxPersistedSeenKeys = 200
    private static let maxEventAgeMillis: Int64 = 35 * 24 * 60 * 60 * 1000
    private static let loadingBannerDelayNanoseconds: UInt64 = 300_000_000

    private let db: OttlineDatabase
    private let prefs: AppPreferences
    private let api: OttlineApiClient
    private let defaults: UserDefaults
    private let isAccountProtected: @Sendable () -> Bool
    private let upsertLogsFromServerPage: @Sendable ([WatchLog]) -> Void
    private let timeZoneProvider: @Sendable () -> TimeZone
    private let nowProvider: @Sendable () -> Date
    private let isOnlineProvider: @Sendable () -> Bool
    private let platformProvider: @Sendable () -> String

    private let stateLock = NSLock()
    private var _remoteAnalyticsEnabled: Bool
    private var checkedMonths: [String: CheckedMonthSnapshot] = [:]
    private var checkedMonthOrder: [String] = []
    private var cachedRecall: CachedRecallResult?
    private var cachedUnknownRecall: CachedUnknownRecall?
    private var sessionSeenKeys = Set<String>()
    private var isFlushing = false
    private var needsFlushAgain = false
    private var flushWaiters: [CheckedContinuation<Bool, Never>] = []
    private var lastObservedToday: String
    private var lastObservedTimeZoneId: String
    private var activeMonthTask: Task<Void, Never>?
    private var inFlightMonthKey: String?
    private var inFlightMonthToken: UUID?
    private var delayedLoadingTask: Task<Void, Never>?
    private var activeRecallTask: Task<Void, Never>?

    @Published public var navigation: TimelineCalendarNavigationState
    @Published public var monthResult: CalendarMonthResult = CalendarMonthResult(state: .loading, records: [], asOf: nil)
    @Published public var recallModel: RecallUiModel?
    @Published public var recordRevision: Int = 0
    @Published public var showDelayedLoadingBanner: Bool = false

    public var remoteAnalyticsEnabled: Bool {
        get { stateLock.withLock { _remoteAnalyticsEnabled } }
        set { stateLock.withLock { _remoteAnalyticsEnabled = newValue } }
    }

    public init(
        db: OttlineDatabase,
        prefs: AppPreferences,
        api: OttlineApiClient,
        defaults: UserDefaults? = nil,
        isAccountProtected: @escaping @Sendable () -> Bool = { false },
        upsertLogsFromServerPage: @escaping @Sendable ([WatchLog]) -> Void,
        timeZoneProvider: @escaping @Sendable () -> TimeZone = { .current },
        nowProvider: @escaping @Sendable () -> Date = { Date() },
        isOnlineProvider: @escaping @Sendable () -> Bool = { OttlineNetworkReachability.shared.isOnline },
        platformProvider: @escaping @Sendable () -> String = { OttlineApiClient.defaultClientPlatform },
        remoteAnalyticsEnabled: Bool = TimelineCalendarCoordinator.defaultRemoteAnalyticsEnabled
    ) {
        self.db = db
        self.prefs = prefs
        self.api = api
        self.defaults = defaults ?? prefs.userDefaultsForCore
        self.isAccountProtected = isAccountProtected
        self.upsertLogsFromServerPage = upsertLogsFromServerPage
        self.timeZoneProvider = timeZoneProvider
        self.nowProvider = nowProvider
        self.isOnlineProvider = isOnlineProvider
        self.platformProvider = platformProvider
        self._remoteAnalyticsEnabled = remoteAnalyticsEnabled

        let initialZone = timeZoneProvider()
        let initialNow = nowProvider()
        let initialToday = TimelineCalendarHelper.localDateString(from: initialNow, timeZone: initialZone)
        let initialMonth = TimelineCalendarHelper.localMonthKey(from: initialNow, timeZone: initialZone)
        self.lastObservedToday = initialToday
        self.lastObservedTimeZoneId = initialZone.identifier
        self.navigation = TimelineCalendarNavigationState(
            viewMode: .list,
            month: initialMonth,
            selectedDay: nil,
            media: .all,
            includeWishlist: false,
            focusedDay: initialToday
        )
    }

    public func currentTimeZone() -> TimeZone {
        timeZoneProvider()
    }

    public func currentLocalToday() -> String {
        TimelineCalendarHelper.localDateString(from: nowProvider(), timeZone: timeZoneProvider())
    }

    public func currentLocalMonth() -> String {
        TimelineCalendarHelper.localMonthKey(from: nowProvider(), timeZone: timeZoneProvider())
    }

    // MARK: - Invalidation & Lifecycle

    private func runOnMain(_ block: @escaping @MainActor () -> Void) {
        if Thread.isMainThread {
            MainActor.assumeIsolated(block)
        } else {
            DispatchQueue.main.async {
                MainActor.assumeIsolated(block)
            }
        }
    }

    public func notifyRecordsChanged() {
        stateLock.withLock {
            checkedMonths.removeAll()
            checkedMonthOrder.removeAll()
            cachedRecall = nil
        }
        runOnMain { [weak self] in
            self?.recordRevision += 1
        }
    }

    public func invalidateCheckedMonths() {
        stateLock.withLock {
            checkedMonths.removeAll()
            checkedMonthOrder.removeAll()
            cachedRecall = nil
        }
    }

    public func onAccountCleared(clearedUserId: String?) {
        stateLock.withLock {
            checkedMonths.removeAll()
            checkedMonthOrder.removeAll()
            cachedRecall = nil
            cachedUnknownRecall = nil
            sessionSeenKeys.removeAll()
            if let uid = clearedUserId, !uid.isEmpty {
                defaults.removeObject(forKey: Self.dismissalKeyPrefix + uid)
            } else {
                for key in defaults.dictionaryRepresentation().keys where key.hasPrefix(Self.dismissalKeyPrefix) {
                    defaults.removeObject(forKey: key)
                }
            }
            defaults.removeObject(forKey: Self.pendingEventsKey)
            defaults.removeObject(forKey: Self.seenRecallKeysKey)
        }
        runOnMain { [weak self] in
            guard let self else { return }
            self.activeMonthTask?.cancel()
            self.activeMonthTask = nil
            self.inFlightMonthKey = nil
            self.inFlightMonthToken = nil
            self.delayedLoadingTask?.cancel()
            self.activeRecallTask?.cancel()
            self.showDelayedLoadingBanner = false
            self.navigation.selectedDay = nil
            self.navigation.lastReturnFocusTarget = nil
            self.navigation.calendarScrollAnchorId = nil
            self.monthResult = CalendarMonthResult(state: .loading, records: [], asOf: nil)
            self.recallModel = nil
            self.recordRevision += 1
        }
    }

    @MainActor
    public func syncEnvironmentIfNeeded() {
        let zone = timeZoneProvider()
        let today = TimelineCalendarHelper.localDateString(from: nowProvider(), timeZone: zone)
        let prevTodayAndZone: (today: String, zoneId: String) = stateLock.withLock {
            let prev = (lastObservedToday, lastObservedTimeZoneId)
            lastObservedToday = today
            lastObservedTimeZoneId = zone.identifier
            return prev
        }
        guard prevTodayAndZone.today != today || prevTodayAndZone.zoneId != zone.identifier else {
            return
        }
        let prevMonth = String(prevTodayAndZone.today.prefix(7))
        let newMonth = String(today.prefix(7))
        if prevTodayAndZone.zoneId != zone.identifier {
            invalidateCheckedMonths()
        } else {
            stateLock.withLock { cachedRecall = nil }
        }
        if navigation.month == prevMonth && prevMonth != newMonth {
            navigation.month = newMonth
            navigation.focusedDay = today
            if let sel = navigation.selectedDay, !sel.hasPrefix("\(newMonth)-") {
                navigation.selectedDay = nil
            }
        }
        recordRevision += 1
    }

    // MARK: - Navigation Actions

    @MainActor
    public func setViewMode(_ mode: TimelineViewMode) {
        guard navigation.viewMode != mode else { return }
        navigation.viewMode = mode
        if mode == .calendar {
            trackCalendarOpen()
            refreshActiveMonth()
        }
    }

    @MainActor
    public func selectMedia(_ media: CalendarMedia) {
        guard navigation.media != media else { return }
        navigation.media = media
        if navigation.viewMode == .calendar {
            refreshActiveMonth()
        }
    }

    @MainActor
    public func toggleIncludeWishlist() {
        navigation.includeWishlist.toggle()
        if navigation.viewMode == .calendar {
            refreshActiveMonth()
        }
    }

    @MainActor
    public func shiftMonth(by offset: Int) {
        let next = TimelineCalendarHelper.shiftMonth(navigation.month, by: offset)
        guard next != navigation.month else { return }
        navigation.month = next
        if let sel = navigation.selectedDay, !sel.hasPrefix("\(next)-") {
            navigation.selectedDay = nil
            navigation.calendarScrollAnchorId = nil
        }
        let nextFocus = TimelineCalendarHelper.firstDayOfMonth(next)
        navigation.focusedDay = nextFocus
        navigation.lastReturnFocusTarget = .day(nextFocus)
        trackMonthChange()
        if navigation.viewMode == .calendar {
            refreshActiveMonth()
        }
    }

    @MainActor
    public func jumpToThisMonth() {
        let today = currentLocalToday()
        let currentMonth = String(today.prefix(7))
        let changed = navigation.month != currentMonth
        navigation.month = currentMonth
        navigation.focusedDay = today
        navigation.selectedDay = today
        if changed {
            trackMonthChange()
        }
        if navigation.viewMode == .calendar {
            refreshActiveMonth()
        }
    }

    @MainActor
    public func selectDay(_ day: String) {
        guard TimelineCalendarHelper.isValidCalendarDay(day) else { return }
        let targetMonth = String(day.prefix(7))
        let monthChanged = targetMonth != navigation.month
        if monthChanged {
            navigation.month = targetMonth
            trackMonthChange()
        }
        navigation.selectedDay = day
        navigation.focusedDay = day
        navigation.calendarScrollAnchorId = "calendar-day-panel"
        trackDaySelect()
        if monthChanged && navigation.viewMode == .calendar {
            refreshActiveMonth()
        }
    }

    @MainActor
    public func clearSelectedDay() {
        let prev = navigation.selectedDay
        navigation.selectedDay = nil
        navigation.calendarScrollAnchorId = nil
        if let prev, prev.hasPrefix("\(navigation.month)-") {
            navigation.focusedDay = prev
            navigation.lastReturnFocusTarget = .day(prev)
        } else {
            let fallback = navigation.focusedDay ?? TimelineCalendarHelper.firstDayOfMonth(navigation.month)
            navigation.focusedDay = fallback
            navigation.lastReturnFocusTarget = .day(fallback)
        }
    }

    @MainActor
    public func moveFocusDay(by offsetDays: Int) -> String {
        let result = TimelineCalendarHelper.navigateDay(
            from: navigation.focusedDay ?? navigation.selectedDay,
            inMonth: navigation.month,
            offsetDays: offsetDays
        )
        let monthChanged = result.month != navigation.month
        navigation.month = result.month
        navigation.focusedDay = result.day
        if monthChanged {
            if let sel = navigation.selectedDay, !sel.hasPrefix("\(result.month)-") {
                navigation.selectedDay = nil
                navigation.calendarScrollAnchorId = nil
            }
            navigation.lastReturnFocusTarget = .day(result.day)
            trackMonthChange()
            if navigation.viewMode == .calendar {
                refreshActiveMonth()
            }
        }
        return result.day
    }

    @MainActor
    public func prepareReturnToRecord(day: String, logId: String) {
        if TimelineCalendarHelper.isValidCalendarDay(day) {
            navigation.selectedDay = day
            navigation.focusedDay = day
        }
        navigation.lastReturnFocusTarget = .record(day: day, logId: logId)
        navigation.calendarScrollAnchorId = TimelineCalendarHelper.recordRowAnchorId(logId: logId)
    }

    public func resolveActiveReturnScrollAnchor() -> String? {
        guard let selectedDay = navigation.selectedDay,
              selectedDay.hasPrefix("\(navigation.month)-") else {
            return nil
        }
        let grouped = TimelineCalendarHelper.groupRecordsByLocalDay(
            monthResult.records,
            month: navigation.month,
            timeZone: currentTimeZone()
        )
        return TimelineCalendarHelper.resolveReturnScrollAnchor(
            savedAnchorId: navigation.calendarScrollAnchorId,
            selectedDay: selectedDay,
            selectedDayRecords: grouped[selectedDay] ?? []
        )
    }

    @MainActor
    public func focusMonthBoundaryDay(start: Bool) -> String {
        let day = start
            ? TimelineCalendarHelper.firstDayOfMonth(navigation.month)
            : TimelineCalendarHelper.lastDayOfMonth(navigation.month)
        navigation.focusedDay = day
        return day
    }

    @MainActor
    public func dismissActiveRecall() {
        guard let active = recallModel,
              let uid = Self.nonEmpty(prefs.snapshot.userId) else {
            return
        }
        dismissRecall(userId: uid, weekStart: active.weekStart, logId: active.record.id)
        recallModel = nil
        navigation.lastReturnFocusTarget = .viewToggle
    }

    @MainActor
    public func refreshActiveMonth(force: Bool = false) {
        let month = navigation.month
        let media = navigation.media
        let includeWishlist = navigation.includeWishlist
        let uid = Self.nonEmpty(prefs.snapshot.userId)
        let did = Self.nonEmpty(prefs.snapshot.deviceId)
        let reqKey = "\(month)|\(media.queryParam)|\(includeWishlist)|\(recordRevision)|\(uid ?? "")|\(did ?? "")"
        if !force && inFlightMonthKey == reqKey && activeMonthTask != nil {
            return
        }

        activeMonthTask?.cancel()
        delayedLoadingTask?.cancel()
        showDelayedLoadingBanner = false
        let token = UUID()
        inFlightMonthKey = reqKey
        inFlightMonthToken = token

        let cacheKey = monthCacheKey(
            userId: uid,
            deviceId: did,
            month: month,
            zoneId: timeZoneProvider().identifier,
            media: media,
            includeWishlist: includeWishlist
        )
        let checked = stateLock.withLock { checkedMonths[cacheKey] }
        let preview = readLocalMonthRecords(month: month, media: media, includeWishlist: includeWishlist, checked: checked)
        monthResult = CalendarMonthResult(state: .loading, records: preview, asOf: checked?.asOf)

        delayedLoadingTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: Self.loadingBannerDelayNanoseconds)
            guard !Task.isCancelled, let self, self.monthResult.state == .loading else { return }
            self.showDelayedLoadingBanner = true
        }

        activeMonthTask = Task { [weak self] in
            guard let self else { return }
            let result = await self.loadMonth(
                month: month,
                media: media,
                includeWishlist: includeWishlist
            )
            await MainActor.run {
                guard self.inFlightMonthToken == token else { return }
                self.inFlightMonthKey = nil
                self.inFlightMonthToken = nil
                self.activeMonthTask = nil
                guard !Task.isCancelled else { return }
                self.delayedLoadingTask?.cancel()
                self.showDelayedLoadingBanner = false
                if self.navigation.month == month
                    && self.navigation.media == media
                    && self.navigation.includeWishlist == includeWishlist {
                    self.monthResult = result
                }
            }
        }
    }

    @MainActor
    public func refreshRecall() {
        activeRecallTask?.cancel()
        let revision = recordRevision
        activeRecallTask = Task { [weak self] in
            guard let self else { return }
            let model = await self.loadRecall(revision: revision)
            guard !Task.isCancelled else { return }
            await MainActor.run {
                self.recallModel = model
            }
        }
    }

    // MARK: - Month Loading (`GET /api/logs/calendar/month`)

    public func readLocalMonthRecords(
        month: String,
        media: CalendarMedia,
        includeWishlist: Bool
    ) -> [WatchLog] {
        readLocalMonthRecords(month: month, media: media, includeWishlist: includeWishlist, checked: nil)
    }

    private func readLocalMonthRecords(
        month: String,
        media: CalendarMedia,
        includeWishlist: Bool,
        checked: CheckedMonthSnapshot?
    ) -> [WatchLog] {
        let zone = timeZoneProvider()
        let allLogs = db.getActiveLogs()
        let outboxIds = Set(db.getAllOutbox().filter { $0.entityType == "LOG" }.map(\.entityId))
        let syncStatuses = db.getLogSyncStatuses()
        return filterLocalMonthRecords(
            logs: allLogs,
            outboxLogIds: outboxIds,
            syncStatuses: syncStatuses,
            month: month,
            media: media,
            includeWishlist: includeWishlist,
            zone: zone,
            checked: checked
        )
    }

    public func loadMonth(
        month: String,
        media: CalendarMedia,
        includeWishlist: Bool
    ) async -> CalendarMonthResult {
        let zone = timeZoneProvider()
        let snap = prefs.snapshot
        let uid = Self.nonEmpty(snap.userId)
        let did = Self.nonEmpty(snap.deviceId)
        let cacheKey = monthCacheKey(
            userId: uid,
            deviceId: did,
            month: month,
            zoneId: zone.identifier,
            media: media,
            includeWishlist: includeWishlist
        )
        let checkedBefore = stateLock.withLock { checkedMonths[cacheKey] }
        let localInitial = readLocalMonthRecords(
            month: month,
            media: media,
            includeWishlist: includeWishlist,
            checked: checkedBefore
        )

        let online = isOnlineProvider()
        if isAccountProtected() {
            return CalendarMonthResult(
                state: online ? .error : .offline,
                records: localInitial,
                asOf: checkedBefore?.asOf
            )
        }
        if !online {
            return CalendarMonthResult(
                state: .offline,
                records: localInitial,
                asOf: checkedBefore?.asOf
            )
        }
        guard let uid, let did else {
            return CalendarMonthResult(
                state: .unconnected,
                records: localInitial,
                asOf: nil
            )
        }

        do {
            let complete = try await readCalendarMonthComplete(
                month: month,
                zone: zone,
                media: media,
                includeWishlist: includeWishlist,
                userId: uid,
                deviceId: did
            )
            // Stale account guard: discard mid-flight response if credentials switched or became protected.
            let currentSnap = prefs.snapshot
            if Self.nonEmpty(currentSnap.userId) != uid
                || Self.nonEmpty(currentSnap.deviceId) != did
                || isAccountProtected() {
                let fallback = readLocalMonthRecords(
                    month: month,
                    media: media,
                    includeWishlist: includeWishlist,
                    checked: nil
                )
                return CalendarMonthResult(
                    state: isOnlineProvider() ? .error : .offline,
                    records: fallback,
                    asOf: nil
                )
            }

            if !complete.items.isEmpty {
                upsertLogsFromServerPage(complete.items)
            }

            let monthSnapshot = CheckedMonthSnapshot(ids: complete.ids, asOf: complete.asOf)
            let merged = readLocalMonthRecords(
                month: month,
                media: media,
                includeWishlist: includeWishlist,
                checked: monthSnapshot
            )
            storeCheckedMonth(key: cacheKey, snapshot: monthSnapshot)

            return CalendarMonthResult(
                state: isOnlineProvider() ? .complete : .offline,
                records: merged,
                asOf: complete.asOf
            )
        } catch is CancellationError {
            return CalendarMonthResult(state: .loading, records: localInitial, asOf: checkedBefore?.asOf)
        } catch is IncompleteCalendarReadError {
            return CalendarMonthResult(
                state: !isOnlineProvider() ? .offline : .partial,
                records: localInitial,
                asOf: checkedBefore?.asOf
            )
        } catch {
            return CalendarMonthResult(
                state: !isOnlineProvider() ? .offline : .error,
                records: localInitial,
                asOf: checkedBefore?.asOf
            )
        }
    }

    private struct CompleteMonthRead {
        let items: [WatchLog]
        let ids: Set<String>
        let asOf: String
    }

    private func readCalendarMonthComplete(
        month: String,
        zone: TimeZone,
        media: CalendarMedia,
        includeWishlist: Bool,
        userId: String,
        deviceId: String
    ) async throws -> CompleteMonthRead {
        guard let bounds = TimelineCalendarHelper.monthStartEndBoundsMillis(month, timeZone: zone) else {
            throw IncompleteCalendarReadError("Invalid month bounds")
        }
        var items: [WatchLog] = []
        var ids = Set<String>()
        var seenCursors = Set<String>()
        var cursor: String?
        var firstAsOf: String?
        var firstAsOfMs: Int64?
        var restarted = false

        while true {
            try Task.checkCancellation()
            let page: CalendarMonthPageResponse
            do {
                page = try await api.getCalendarMonthPage(
                    month: month,
                    timeZone: zone.identifier,
                    contentType: media.queryParam,
                    includeWishlist: includeWishlist,
                    limit: 50,
                    cursor: cursor,
                    userIdOverride: userId,
                    deviceIdOverride: deviceId
                )
            } catch is CancellationError {
                throw CancellationError()
            } catch let err as ApiError {
                guard cursor != nil else { throw err }
                if !restarted && isStaleCursorError(err) {
                    restarted = true
                    cursor = nil
                    firstAsOf = nil
                    firstAsOfMs = nil
                    items.removeAll()
                    ids.removeAll()
                    seenCursors.removeAll()
                    continue
                }
                if err.statusCode == 401 {
                    throw err
                }
                throw IncompleteCalendarReadError("Calendar pagination interrupted")
            } catch {
                guard cursor != nil else { throw error }
                throw IncompleteCalendarReadError("Calendar pagination failed")
            }

            let pageFromMs = TimelineCalendarHelper.parseInstantMillis(page.from)
            let pageToMs = TimelineCalendarHelper.parseInstantMillis(page.to)
            let pageAsOfMs = TimelineCalendarHelper.parseInstantMillis(page.asOf)
            if pageAsOfMs <= 0
                || pageFromMs != bounds.fromMs
                || pageToMs != bounds.toMs
                || (firstAsOfMs != nil && pageAsOfMs != firstAsOfMs) {
                throw IncompleteCalendarReadError("Invalid calendar page boundaries or asOf")
            }
            if firstAsOf == nil {
                firstAsOf = page.asOf
                firstAsOfMs = pageAsOfMs
            }

            for item in page.items {
                guard !item.id.isEmpty,
                      ids.insert(item.id).inserted,
                      TimelineCalendarHelper.matchesCalendarFilter(item, media: media, includeWishlist: includeWishlist),
                      let localDay = TimelineCalendarHelper.localDateString(fromIso: item.watchedAt, timeZone: zone),
                      localDay.hasPrefix("\(month)-") else {
                    throw IncompleteCalendarReadError("Unexpected record in calendar month page")
                }
                items.append(item)
            }

            if page.complete && page.nextCursor == nil {
                return CompleteMonthRead(items: items, ids: ids, asOf: firstAsOf ?? page.asOf)
            }
            guard !page.complete,
                  let next = page.nextCursor,
                  !next.isEmpty,
                  seenCursors.insert(next).inserted else {
                throw IncompleteCalendarReadError("Invalid calendar pagination cursor state")
            }
            cursor = next
        }
    }

    private func isStaleCursorError(_ err: ApiError) -> Bool {
        err.statusCode == 409 && (
            err.code == "cursor_stale"
            || err.message.localizedCaseInsensitiveContains("cursor_stale")
        )
    }

    // MARK: - Recall Evaluation (`GET /api/logs/calendar/recall`)

    public func loadRecall(revision: Int? = nil) async -> RecallUiModel? {
        let effectiveRevision = revision ?? recordRevision
        let zone = timeZoneProvider()
        let localToday = TimelineCalendarHelper.localDateString(from: nowProvider(), timeZone: zone)
        let snap = prefs.snapshot
        guard let uid = Self.nonEmpty(snap.userId),
              let did = Self.nonEmpty(snap.deviceId),
              !isAccountProtected() else {
            return nil
        }

        let scopeKey = "\(uid)|\(did)|\(zone.identifier)|\(localToday)"

        func markUnknown() -> RecallUiModel? {
            let evalId: String = stateLock.withLock {
                if cachedRecall?.scopeKey == scopeKey {
                    cachedRecall = nil
                }
                if let existing = cachedUnknownRecall, existing.scopeKey == scopeKey {
                    return existing.evaluationId
                }
                let created = UUID().uuidString.lowercased()
                cachedUnknownRecall = CachedUnknownRecall(scopeKey: scopeKey, evaluationId: created)
                return created
            }
            queueCalendarEvent(
                eventName: Self.eventRecallEligibility,
                properties: [
                    "evaluationId": .string(evalId),
                    "policyVersion": .string(Self.recallPolicyVersion),
                    "eligibility": .string("unknown"),
                    "source": .string("unknown"),
                    "complete": .bool(false)
                ],
                onceKey: evalId,
                explicitOwnerUserId: uid
            )
            return nil
        }

        do {
            if !isOnlineProvider() || db.outboxCount() > 0 {
                return markUnknown()
            }

            let cached: RecallEvaluationResponse? = stateLock.withLock {
                guard let hit = cachedRecall, hit.scopeKey == scopeKey, hit.revision == effectiveRevision else {
                    return nil
                }
                return hit.response
            }

            let response: RecallEvaluationResponse
            if let cached {
                response = cached
            } else {
                response = try await api.getCalendarRecall(
                    timeZone: zone.identifier,
                    userIdOverride: uid,
                    deviceIdOverride: did
                )
            }

            // Stale account guard: discard without emitting events if account changed mid-flight.
            let currentSnap = prefs.snapshot
            if Self.nonEmpty(currentSnap.userId) != uid
                || Self.nonEmpty(currentSnap.deviceId) != did
                || isAccountProtected() {
                return nil
            }

            guard isValidRecallResponse(response, localToday: localToday, timeZone: zone) else {
                return markUnknown()
            }

            var resolvedLocalRecord: WatchLog?
            if let candidate = response.candidate {
                let remoteRecord = candidate.record
                upsertLogsFromServerPage([remoteRecord])
                guard let localRow = db.getWatchLogById(remoteRecord.id),
                      localRow.deletedAt == nil,
                      localRow.log.status == .done,
                      localRow.syncStatus.uppercased() == "SYNCED",
                      TimelineCalendarHelper.parseInstantMillis(localRow.log.watchedAt) == TimelineCalendarHelper.parseInstantMillis(remoteRecord.watchedAt) else {
                    return markUnknown()
                }
                let remoteUpdatedMs = TimelineCalendarHelper.parseInstantMillis(remoteRecord.updatedAt)
                let localUpdatedMs = TimelineCalendarHelper.parseInstantMillis(localRow.updatedAt)
                if remoteUpdatedMs > 0 && localUpdatedMs > 0 && localUpdatedMs != remoteUpdatedMs {
                    return markUnknown()
                }
                resolvedLocalRecord = localRow.log
            }

            if !isOnlineProvider() || db.outboxCount() > 0 {
                return markUnknown()
            }
            let afterSnap = prefs.snapshot
            if Self.nonEmpty(afterSnap.userId) != uid
                || Self.nonEmpty(afterSnap.deviceId) != did
                || isAccountProtected() {
                return nil
            }

            stateLock.withLock {
                if cached == nil {
                    cachedRecall = CachedRecallResult(scopeKey: scopeKey, revision: effectiveRevision, response: response)
                }
                if cachedUnknownRecall?.scopeKey == scopeKey {
                    cachedUnknownRecall = nil
                }
            }

            queueCalendarEvent(
                eventName: Self.eventRecallEligibility,
                properties: [
                    "evaluationId": .string(response.evaluationId),
                    "policyVersion": .string(response.policyVersion),
                    "eligibility": .string(response.eligibility),
                    "source": .string("server"),
                    "complete": .bool(true)
                ],
                onceKey: response.evaluationId,
                explicitOwnerUserId: uid
            )

            guard let candidate = response.candidate,
                  let window = RecallWindow(rawValue: candidate.window),
                  let record = resolvedLocalRecord,
                  !isRecallDismissed(userId: uid, weekStart: response.weekStart, logId: record.id) else {
                return nil
            }
            return RecallUiModel(
                evaluationId: response.evaluationId,
                policyVersion: response.policyVersion,
                weekStart: response.weekStart,
                window: window,
                record: record
            )
        } catch is CancellationError {
            return nil
        } catch {
            return markUnknown()
        }
    }

    private func isValidRecallResponse(_ response: RecallEvaluationResponse, localToday: String, timeZone: TimeZone) -> Bool {
        guard TimelineCalendarHelper.isCanonicalLowercaseUUID(response.evaluationId),
              response.policyVersion == Self.recallPolicyVersion,
              response.localDate == localToday,
              TimelineCalendarHelper.parseInstantMillis(response.evaluatedAt) > 0,
              TimelineCalendarHelper.isValidCalendarDay(response.weekStart) else {
            return false
        }
        if response.eligibility == "ineligible" {
            return response.candidate == nil
        }
        if response.eligibility == "eligible" {
            guard let candidate = response.candidate,
                  RecallWindow(rawValue: candidate.window) != nil else {
                return false
            }
            let rec = candidate.record
            let isDeleted = !(rec.deletedAt?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true)
            return !rec.id.isEmpty
                && !rec.title.id.isEmpty
                && rec.status == .done
                && !isDeleted
                && TimelineCalendarHelper.localDateString(fromIso: rec.watchedAt, timeZone: timeZone) != nil
        }
        return false
    }

    // MARK: - Recall Dismissal

    public func isRecallDismissed(userId: String, weekStart: String, logId: String) -> Bool {
        guard !userId.isEmpty, !weekStart.isEmpty, !logId.isEmpty else { return false }
        return stateLock.withLock {
            guard let data = defaults.data(forKey: Self.dismissalKeyPrefix + userId),
                  let record = try? JSONDecoder().decode(RecallDismissalRecord.self, from: data) else {
                return false
            }
            return record.weekStart == weekStart && record.ids.contains(logId)
        }
    }

    public func dismissRecall(userId: String, weekStart: String, logId: String) {
        guard !userId.isEmpty, !weekStart.isEmpty, !logId.isEmpty else { return }
        stateLock.withLock {
            let key = Self.dismissalKeyPrefix + userId
            var existingIds: [String] = []
            if let data = defaults.data(forKey: key),
               let record = try? JSONDecoder().decode(RecallDismissalRecord.self, from: data),
               record.weekStart == weekStart {
                existingIds = record.ids
            }
            if !existingIds.contains(logId) {
                existingIds.append(logId)
            }
            let updated = RecallDismissalRecord(weekStart: weekStart, ids: existingIds)
            if let encoded = try? JSONEncoder().encode(updated) {
                defaults.set(encoded, forKey: key)
            }
        }
    }

    // MARK: - Analytics (`#344` contract, remote emission gated by `remoteAnalyticsEnabled`)

    public func trackEntryImpression() {
        queueCalendarEvent(eventName: Self.eventCalendarEntryImpression, onceKey: "session")
    }

    public func trackCalendarOpen() {
        trackEntryImpression()
        queueCalendarEvent(eventName: Self.eventCalendarOpen)
    }

    public func trackMonthChange() {
        queueCalendarEvent(eventName: Self.eventCalendarMonthChange)
    }

    public func trackDaySelect() {
        queueCalendarEvent(eventName: Self.eventCalendarDaySelect)
    }

    public func trackRecallImpression(evaluationId: String) {
        guard TimelineCalendarHelper.isCanonicalLowercaseUUID(evaluationId) else { return }
        queueCalendarEvent(
            eventName: Self.eventRecallImpression,
            properties: [
                "evaluationId": .string(evaluationId),
                "policyVersion": .string(Self.recallPolicyVersion)
            ],
            onceKey: evaluationId
        )
    }

    public func trackRecallDetailOpened(evaluationId: String) {
        guard TimelineCalendarHelper.isCanonicalLowercaseUUID(evaluationId) else { return }
        queueCalendarEvent(
            eventName: Self.eventRecallDetailOpen,
            properties: [
                "evaluationId": .string(evaluationId),
                "policyVersion": .string(Self.recallPolicyVersion)
            ],
            onceKey: evaluationId
        )
    }

    public func scheduleFlushCalendarEvents() {
        guard remoteAnalyticsEnabled, isOnlineProvider(), !isAccountProtected() else { return }
        Task { [weak self] in
            await self?.flushCalendarEventsNow()
        }
    }

    public func flushCalendarEventsNow() async {
        guard remoteAnalyticsEnabled, isOnlineProvider(), !isAccountProtected() else { return }
        let shouldStart: Bool = await withCheckedContinuation { (cont: CheckedContinuation<Bool, Never>) in
            let resumeNow: Bool = stateLock.withLock {
                if isFlushing {
                    needsFlushAgain = true
                    flushWaiters.append(cont)
                    return false
                }
                isFlushing = true
                return true
            }
            if resumeNow {
                cont.resume(returning: true)
            }
        }
        guard shouldStart else { return }

        while true {
            stateLock.withLock { needsFlushAgain = false }
            let nowMs = Int64((nowProvider().timeIntervalSince1970 * 1000.0).rounded())
            let currentOwner = Self.nonEmpty(prefs.snapshot.userId)
            let currentClientId = prefs.snapshot.analyticsClientId
            let platform = platformProvider()

            let snapshotQueue: [PendingCalendarAnalyticsEvent] = stateLock.withLock {
                let all = readPendingQueueLocked()
                let valid = all.filter { ev in
                    let ts = TimelineCalendarHelper.parseInstantMillis(ev.occurredAt)
                    return ts > 0 && (nowMs - ts) <= Self.maxEventAgeMillis
                }
                if valid.count != all.count {
                    writePendingQueueLocked(valid)
                }
                return valid
            }

            var aborted = false
            for event in snapshotQueue {
                guard remoteAnalyticsEnabled, isOnlineProvider(), !isAccountProtected() else {
                    aborted = true
                    break
                }
                let liveOwner = Self.nonEmpty(prefs.snapshot.userId)
                guard liveOwner == currentOwner else {
                    aborted = true
                    break
                }
                // Cross-account guard: never emit events queued under a different account or anonymous client.
                guard event.ownerUserId == currentOwner && event.clientId == currentClientId else {
                    continue
                }
                let req = CalendarAnalyticsEventRequest(
                    eventId: event.eventId,
                    eventName: event.eventName,
                    platform: platform,
                    sessionId: event.sessionId,
                    clientVersion: OttlineRepository.appVersion,
                    occurredAt: event.occurredAt,
                    properties: event.properties
                )
                let outcome = await api.trackCalendarAnalyticsEvent(
                    req,
                    clientId: event.clientId,
                    ownerUserId: event.ownerUserId,
                    clientPlatformOverride: platform
                )
                switch outcome {
                case .sent, .dropBadRequest:
                    stateLock.withLock {
                        let remaining = readPendingQueueLocked().filter { $0.eventId != event.eventId }
                        writePendingQueueLocked(remaining)
                    }
                case .retryableFailure:
                    aborted = true
                }
                if aborted { break }
            }

            let waitersToResume: [CheckedContinuation<Bool, Never>]? = stateLock.withLock {
                if !aborted && needsFlushAgain {
                    return nil
                }
                isFlushing = false
                needsFlushAgain = false
                let pending = flushWaiters
                flushWaiters.removeAll()
                return pending
            }
            if let waitersToResume {
                for waiter in waitersToResume {
                    waiter.resume(returning: false)
                }
                break
            }
        }
    }

    func pendingQueuedEventsForTesting() -> [PendingCalendarAnalyticsEvent] {
        stateLock.withLock { readPendingQueueLocked() }
    }

    private func queueCalendarEvent(
        eventName: String,
        properties: [String: CalendarAnalyticsValue] = [:],
        onceKey: String? = nil,
        explicitOwnerUserId: String? = nil
    ) {
        guard remoteAnalyticsEnabled, !isAccountProtected() else { return }
        guard let sanitized = sanitizeCalendarProperties(eventName: eventName, incoming: properties) else {
            return
        }
        let owner = explicitOwnerUserId ?? Self.nonEmpty(prefs.snapshot.userId)
        let clientId = prefs.snapshot.analyticsClientId
        let actorKey = owner ?? clientId

        let enqueued: Bool = stateLock.withLock {
            if let onceKey {
                let dedupKey = "\(actorKey)|\(eventName)|\(onceKey)"
                if Self.recallEvents.contains(eventName) {
                    var persisted = readPersistedSeenKeysLocked()
                    if persisted.contains(dedupKey) || sessionSeenKeys.contains(dedupKey) {
                        return false
                    }
                    sessionSeenKeys.insert(dedupKey)
                    persisted.append(dedupKey)
                    if persisted.count > Self.maxPersistedSeenKeys {
                        persisted = Array(persisted.suffix(Self.maxPersistedSeenKeys))
                    }
                    writePersistedSeenKeysLocked(persisted)
                } else {
                    if !sessionSeenKeys.insert(dedupKey).inserted {
                        return false
                    }
                }
            }

            let event = PendingCalendarAnalyticsEvent(
                eventId: UUID().uuidString.lowercased(),
                eventName: eventName,
                occurredAt: TimelineCalendarHelper.nowIso(from: nowProvider()),
                sessionId: prefs.sessionId,
                ownerUserId: owner,
                clientId: clientId,
                properties: sanitized
            )
            var queue = readPendingQueueLocked()
            queue.append(event)
            writePendingQueueLocked(queue)
            return true
        }

        if enqueued {
            scheduleFlushCalendarEvents()
        }
    }

    private func sanitizeCalendarProperties(
        eventName: String,
        incoming: [String: CalendarAnalyticsValue]
    ) -> [String: CalendarAnalyticsValue]? {
        if Self.calendarEvents.contains(eventName) {
            return [:]
        }
        guard Self.recallEvents.contains(eventName) else { return nil }
        guard case .string(let evalId) = incoming["evaluationId"],
              case .string(let policyVersion) = incoming["policyVersion"],
              TimelineCalendarHelper.isCanonicalLowercaseUUID(evalId),
              policyVersion == Self.recallPolicyVersion else {
            return nil
        }
        var safe: [String: CalendarAnalyticsValue] = [
            "evaluationId": .string(evalId),
            "policyVersion": .string(Self.recallPolicyVersion)
        ]
        if eventName == Self.eventRecallEligibility {
            guard case .string(let eligibility) = incoming["eligibility"],
                  case .string(let source) = incoming["source"],
                  case .bool(let complete) = incoming["complete"],
                  Self.validEligibilities.contains(eligibility),
                  Self.validSources.contains(source) else {
                return nil
            }
            safe["eligibility"] = .string(eligibility)
            safe["source"] = .string(source)
            safe["complete"] = .bool(complete)
        }
        return safe
    }

    // MARK: - Private Helpers

    private func filterLocalMonthRecords(
        logs: [WatchLog],
        outboxLogIds: Set<String>,
        syncStatuses: [String: String],
        month: String,
        media: CalendarMedia,
        includeWishlist: Bool,
        zone: TimeZone,
        checked: CheckedMonthSnapshot?
    ) -> [WatchLog] {
        let checkedAsOfMs = checked.map { TimelineCalendarHelper.parseInstantMillis($0.asOf) } ?? 0
        return logs.filter { log in
            guard TimelineCalendarHelper.matchesCalendarFilter(log, media: media, includeWishlist: includeWishlist) else {
                return false
            }
            let statusUpper = syncStatuses[log.id]?.uppercased()
            let matchesChecked: Bool = {
                guard let checked else { return true }
                if checked.ids.contains(log.id) || outboxLogIds.contains(log.id) {
                    return true
                }
                if statusUpper == "PENDING" || statusUpper == "FAILED" {
                    return true
                }
                if checkedAsOfMs > 0 {
                    let updatedMs = TimelineCalendarHelper.parseInstantMillis(log.updatedAt ?? log.watchedAt)
                    return updatedMs > checkedAsOfMs
                }
                return false
            }()
            guard matchesChecked else { return false }
            guard let localDay = TimelineCalendarHelper.localDateString(fromIso: log.watchedAt, timeZone: zone) else {
                return false
            }
            return localDay.hasPrefix("\(month)-")
        }
    }

    private func storeCheckedMonth(key: String, snapshot: CheckedMonthSnapshot) {
        stateLock.withLock {
            checkedMonths[key] = snapshot
            checkedMonthOrder.removeAll { $0 == key }
            checkedMonthOrder.append(key)
            while checkedMonthOrder.count > Self.maxCheckedMonths {
                let oldest = checkedMonthOrder.removeFirst()
                checkedMonths.removeValue(forKey: oldest)
            }
        }
    }

    private func monthCacheKey(
        userId: String?,
        deviceId: String?,
        month: String,
        zoneId: String,
        media: CalendarMedia,
        includeWishlist: Bool
    ) -> String {
        "\(userId ?? "")|\(deviceId ?? "")|\(month)|\(zoneId)|\(media.queryParam)|\(includeWishlist)"
    }

    private func readPendingQueueLocked() -> [PendingCalendarAnalyticsEvent] {
        guard let data = defaults.data(forKey: Self.pendingEventsKey),
              let events = try? JSONDecoder().decode([PendingCalendarAnalyticsEvent].self, from: data) else {
            return []
        }
        return events
    }

    private func writePendingQueueLocked(_ events: [PendingCalendarAnalyticsEvent]) {
        if events.isEmpty {
            defaults.removeObject(forKey: Self.pendingEventsKey)
        } else if let encoded = try? JSONEncoder().encode(events) {
            defaults.set(encoded, forKey: Self.pendingEventsKey)
        }
    }

    private func readPersistedSeenKeysLocked() -> [String] {
        defaults.stringArray(forKey: Self.seenRecallKeysKey) ?? []
    }

    private func writePersistedSeenKeysLocked(_ keys: [String]) {
        defaults.set(keys, forKey: Self.seenRecallKeysKey)
    }

    private static func nonEmpty(_ raw: String?) -> String? {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else {
            return nil
        }
        return trimmed
    }
}

/// Shared cursor pagination controller for Timeline List view so switching between List and Calendar
/// resets stale cursors, fetches page 1 cleanly on return, and discards out-of-order responses.
@MainActor
public final class TimelineListPaginationController: ObservableObject {
    @Published public private(set) var nextCursor: String?
    @Published public private(set) var hasMorePages: Bool = false
    @Published public private(set) var loadingMore: Bool = false

    private var activeQuery: TimelineListQuery?
    private var requestGeneration: UInt64 = 0

    public init() {}

    public func invalidateForFilterOrModeChange(nextQuery: TimelineListQuery? = nil) {
        requestGeneration &+= 1
        activeQuery = nextQuery
        nextCursor = nil
        hasMorePages = false
        loadingMore = false
    }

    public func loadFirstPage(
        query: TimelineListQuery,
        api: OttlineApiClient,
        currentUserId: @escaping () -> String?,
        upsert: @escaping ([WatchLog]) -> Void
    ) async {
        requestGeneration &+= 1
        let gen = requestGeneration
        activeQuery = query
        nextCursor = nil
        hasMorePages = false
        loadingMore = false

        guard let userId = query.userId, !userId.isEmpty,
              currentUserId() == userId else {
            return
        }

        if let page = try? await api.getLogsPage(
            limit: 50,
            cursor: nil,
            contentType: query.contentType,
            status: query.status,
            origin: query.origin,
            ott: query.ott,
            place: query.place,
            occasion: query.occasion,
            query: query.query
        ) {
            guard !Task.isCancelled,
                  requestGeneration == gen,
                  activeQuery == query,
                  currentUserId() == userId else {
                return
            }
            upsert(page.items)
            nextCursor = page.nextCursor
            hasMorePages = page.hasMore
        }
    }

    public func loadNextPage(
        query: TimelineListQuery,
        api: OttlineApiClient,
        currentUserId: @escaping () -> String?,
        upsert: @escaping ([WatchLog]) -> Void
    ) async {
        guard hasMorePages,
              !loadingMore,
              let cursor = nextCursor,
              activeQuery == query,
              let userId = query.userId, !userId.isEmpty,
              currentUserId() == userId else {
            return
        }
        let gen = requestGeneration
        loadingMore = true
        defer {
            if self.requestGeneration == gen {
                self.loadingMore = false
            }
        }

        if let page = try? await api.getLogsPage(
            limit: 50,
            cursor: cursor,
            contentType: query.contentType,
            status: query.status,
            origin: query.origin,
            ott: query.ott,
            place: query.place,
            occasion: query.occasion,
            query: query.query
        ) {
            guard !Task.isCancelled,
                  requestGeneration == gen,
                  activeQuery == query,
                  currentUserId() == userId else {
                return
            }
            upsert(page.items)
            nextCursor = page.nextCursor
            hasMorePages = page.hasMore
        }
    }
}
