import CoreFoundation
import Foundation
import XCTest
@testable import OttlineCore
@testable import OttlineApp

private final class CalendarMockURLProtocol: URLProtocol {
    typealias Handler = @Sendable (URLRequest) throws -> (HTTPURLResponse, Data)

    private static let lock = NSLock()
    private static var _handler: Handler?
    private static var _recordedRequests: [(request: URLRequest, body: Data?)] = []

    static func setHandler(_ handler: @escaping Handler) {
        lock.withLock {
            _handler = handler
            _recordedRequests = []
        }
    }

    static func reset() {
        lock.withLock {
            _handler = nil
            _recordedRequests = []
        }
    }

    static func recordedRequests() -> [(request: URLRequest, body: Data?)] {
        lock.withLock { _recordedRequests }
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let bodyData = Self.readBody(from: request)
        let handler: Handler? = Self.lock.withLock {
            Self._recordedRequests.append((request, bodyData))
            return Self._handler
        }
        guard let handler else {
            client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
            return
        }
        do {
            let (resp, data) = try handler(request)
            client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: data)
            client?.urlProtocolDidFinishLoading(self)
        } catch {
            client?.urlProtocol(self, didFailWithError: error)
        }
    }

    override func stopLoading() {}

    private static func readBody(from request: URLRequest) -> Data? {
        if let body = request.httpBody { return body }
        guard let stream = request.httpBodyStream else { return nil }
        stream.open()
        defer { stream.close() }
        var data = Data()
        let bufferSize = 4096
        let buffer = UnsafeMutablePointer<UInt8>.allocate(capacity: bufferSize)
        defer { buffer.deallocate() }
        while stream.hasBytesAvailable {
            let read = stream.read(buffer, maxLength: bufferSize)
            if read <= 0 { break }
            data.append(buffer, count: read)
        }
        return data
    }
}

final class TimelineCalendarTests: XCTestCase {
    private struct TestEnv {
        let suiteName: String
        let defaults: UserDefaults
        let dbPath: String
        let db: OttlineDatabase
        let prefs: AppPreferences
        let api: OttlineApiClient
        let repository: OttlineRepository

        func tearDown() {
            db.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: dbPath + suffix)
            }
            defaults.removePersistentDomain(forName: suiteName)
        }
    }

    override func tearDown() {
        CalendarMockURLProtocol.reset()
        super.tearDown()
    }

    private func makeEnv(userId: String? = "u-cal-1", deviceId: String? = "d-cal-1") -> TestEnv {
        let suiteName = "ottline.cal.test.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("cal_test_\(UUID().uuidString).db")
            .path
        let db = OttlineDatabase(path: dbPath)
        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.cal.test.\(UUID().uuidString)",
            vault: InMemoryRecoveryVaultStore(isAvailable: true)
        )
        if let userId, let deviceId {
            prefs.saveAuth(userId: userId, deviceId: deviceId, pairingCode: "ABCD2345")
        }
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [CalendarMockURLProtocol.self]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))
        let repo = OttlineRepository(db: db, prefs: prefs, api: api)
        return TestEnv(
            suiteName: suiteName,
            defaults: defaults,
            dbPath: dbPath,
            db: db,
            prefs: prefs,
            api: api,
            repository: repo
        )
    }

    private func makeResponse(url: URL, status: Int) -> HTTPURLResponse {
        HTTPURLResponse(
            url: url,
            statusCode: status,
            httpVersion: nil,
            headerFields: ["Content-Type": "application/json"]
        )!
    }

    private func makeLog(
        id: String,
        titleId: String? = nil,
        name: String = "작품",
        type: TitleType = .movie,
        status: LogStatus = .done,
        watchedAt: String = "2026-12-10T12:00:00Z",
        updatedAt: String = "2026-12-10T12:00:00Z",
        posterUrl: String? = "https://image.tmdb.org/t/p/w342/a.jpg",
        deletedAt: String? = nil
    ) -> WatchLog {
        WatchLog(
            id: id,
            title: Title(id: titleId ?? "t-\(id)", provider: .tmdb, providerId: id, type: type, name: name, posterUrl: posterUrl),
            status: status,
            note: "메모 \(id)",
            watchedAt: watchedAt,
            updatedAt: updatedAt,
            deletedAt: deletedAt
        )
    }

    private func isoString(ms: Int64) -> String {
        let date = Date(timeIntervalSince1970: Double(ms) / 1000.0)
        return TimelineCalendarHelper.nowIso(from: date)
    }

    // 1. Seoul vs Los Angeles timezone & DST month boundary + Monday weekStart
    func testSeoulAndLosAngelesBoundariesDstAndWeekStart() throws {
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let la = try XCTUnwrap(TimeZone(identifier: "America/Los_Angeles"))
        let boundaryIso = "2026-12-01T02:00:00Z"

        XCTAssertEqual(TimelineCalendarHelper.localDateString(fromIso: boundaryIso, timeZone: seoul), "2026-12-01")
        XCTAssertEqual(TimelineCalendarHelper.localDateString(fromIso: boundaryIso, timeZone: la), "2026-11-30")

        // LA DST transitions in March (23h day) and November (25h day)
        let marchBounds = try XCTUnwrap(TimelineCalendarHelper.monthStartEndBoundsMillis("2026-03", timeZone: la))
        let novBounds = try XCTUnwrap(TimelineCalendarHelper.monthStartEndBoundsMillis("2026-11", timeZone: la))
        XCTAssertEqual((marchBounds.toMs - marchBounds.fromMs) / 3_600_000, 31 * 24 - 1)
        XCTAssertEqual((novBounds.toMs - novBounds.fromMs) / 3_600_000, 30 * 24 + 1)

        // Strict calendar day validation
        XCTAssertFalse(TimelineCalendarHelper.isValidCalendarDay("2026-02-30"))
        XCTAssertTrue(TimelineCalendarHelper.isValidCalendarDay("2026-02-28"))

        // Monday-start weekStart matching Java TemporalAdjusters.previousOrSame(MONDAY)
        let sundayDec20 = try XCTUnwrap(TimelineCalendarHelper.parseInstantDate("2026-12-20T15:00:00Z")) // Mon 12-21 in Seoul, Sun 12-20 in LA
        XCTAssertEqual(TimelineCalendarHelper.localWeekStartMonday(from: sundayDec20, timeZone: seoul), "2026-12-21")
        XCTAssertEqual(TimelineCalendarHelper.localWeekStartMonday(from: sundayDec20, timeZone: la), "2026-12-14")
    }

    // 2. Media & wishlist filter (2 -> 3 count) and representative cover priority
    func testMediaWishlistFilterCountsAndRepresentativeCoverPriority() throws {
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let doneMovie = makeLog(id: "l1", name: "완료 영화", type: .movie, status: .done, watchedAt: "2026-12-10T03:00:00Z", posterUrl: "https://example.com/movie.jpg")
        let readingBook = makeLog(id: "l2", name: "읽는 책", type: .book, status: .inProgress, watchedAt: "2026-12-10T05:00:00Z", posterUrl: nil)
        let wishlistSeries = makeLog(id: "l3", name: "아껴둔 드라마", type: .series, status: .wishlist, watchedAt: "2026-12-10T08:00:00Z", posterUrl: "https://example.com/series.jpg")
        let deleted = makeLog(id: "l4", name: "삭제됨", type: .movie, status: .done, watchedAt: "2026-12-10T09:00:00Z", deletedAt: "2026-12-11T00:00:00Z")
        let all = [doneMovie, readingBook, wishlistSeries, deleted]

        let defaultLogs = all.filter { TimelineCalendarHelper.matchesCalendarFilter($0, media: .all, includeWishlist: false) }
        let defaultGrouped = TimelineCalendarHelper.groupRecordsByLocalDay(defaultLogs, month: "2026-12", timeZone: seoul)
        XCTAssertEqual(defaultGrouped["2026-12-10"]?.count, 2) // +1 badge

        let withWishlist = all.filter { TimelineCalendarHelper.matchesCalendarFilter($0, media: .all, includeWishlist: true) }
        let wishlistGrouped = TimelineCalendarHelper.groupRecordsByLocalDay(withWishlist, month: "2026-12", timeZone: seoul)
        XCTAssertEqual(wishlistGrouped["2026-12-10"]?.count, 3) // +2 badge

        let bookOnly = all.filter { TimelineCalendarHelper.matchesCalendarFilter($0, media: .book, includeWishlist: true) }
        XCTAssertEqual(bookOnly.map(\.id), ["l2"])

        let videoOnly = all.filter { TimelineCalendarHelper.matchesCalendarFilter($0, media: .video, includeWishlist: false) }
        XCTAssertEqual(videoOnly.map(\.id), ["l1"])

        // Prefer DONE record with poster over newer IN_PROGRESS or WISHLIST
        let dayRecords = try XCTUnwrap(wishlistGrouped["2026-12-10"])
        XCTAssertEqual(TimelineCalendarHelper.representativeCoverRecord(for: dayRecords)?.id, "l1")
        // When no posters exist, fall back to first entry
        let noPoster = [readingBook, makeLog(id: "l5", name: "무표지", type: .movie, status: .done, posterUrl: nil)]
        XCTAssertEqual(TimelineCalendarHelper.representativeCoverRecord(for: noPoster)?.id, "l2")
    }

    // 3. 50->51 pagination, 409 cursor_stale restart, partial/offline/error/unconnected separation
    func testPagination51RecordsStaleCursorRetryAndLoadStateSeparation() async throws {
        let env = makeEnv()
        defer { env.tearDown() }
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let bounds = try XCTUnwrap(TimelineCalendarHelper.monthStartEndBoundsMillis("2026-12", timeZone: seoul))
        let fromIso = isoString(ms: bounds.fromMs)
        let toIso = isoString(ms: bounds.toMs)
        let asOf = "2026-12-15T10:00:00Z"

        let page1Items = (1...50).map { i in
            makeLog(id: String(format: "log-%02d", i), name: "작품 \(i)", watchedAt: "2026-12-10T12:00:00Z")
        }
        let page2Items = [makeLog(id: "log-51", name: "작품 51", watchedAt: "2026-12-10T11:00:00Z")]

        var step = 0
        CalendarMockURLProtocol.setHandler { req in
            let url = req.url!
            let comps = URLComponents(url: url, resolvingAgainstBaseURL: false)!
            let cursor = comps.queryItems?.first(where: { $0.name == "cursor" })?.value
            step += 1
            if step == 1 && cursor == nil {
                let page = CalendarMonthPageResponse(items: page1Items, from: fromIso, to: toIso, asOf: asOf, nextCursor: "c-stale", complete: false)
                return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(page))
            }
            if step == 2 && cursor == "c-stale" {
                return (self.makeResponse(url: url, status: 409), Data(#"{"error":"cursor_stale"}"#.utf8))
            }
            if cursor == nil {
                let page = CalendarMonthPageResponse(items: page1Items, from: fromIso, to: toIso, asOf: asOf, nextCursor: "c-fresh", complete: false)
                return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(page))
            }
            let page = CalendarMonthPageResponse(items: page2Items, from: fromIso, to: toIso, asOf: asOf, nextCursor: nil, complete: true)
            return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(page))
        }

        let onlineFlag = LockedBool(true)
        let coordinator = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { env.repository.upsertLogsFromServerPage($0, notifyCalendar: false) },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-15T10:00:00Z")! },
            isOnlineProvider: { onlineFlag.get() },
            platformProvider: { "ios_native" },
            remoteAnalyticsEnabled: false
        )

        let completeResult = await coordinator.loadMonth(month: "2026-12", media: .all, includeWishlist: false)
        XCTAssertEqual(completeResult.state, .complete)
        XCTAssertEqual(completeResult.records.count, 51)
        XCTAssertEqual(completeResult.asOf, asOf)
        XCTAssertGreaterThanOrEqual(step, 4)

        // Page 2 fails with 500 -> .partial (never .complete empty month!)
        CalendarMockURLProtocol.setHandler { req in
            let url = req.url!
            let comps = URLComponents(url: url, resolvingAgainstBaseURL: false)!
            let cursor = comps.queryItems?.first(where: { $0.name == "cursor" })?.value
            if cursor == nil {
                let page = CalendarMonthPageResponse(items: [page1Items[0]], from: fromIso, to: toIso, asOf: asOf, nextCursor: "c-2", complete: false)
                return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(page))
            }
            return (self.makeResponse(url: url, status: 500), Data(#"{"error":"server_error"}"#.utf8))
        }
        let partialResult = await coordinator.loadMonth(month: "2026-12", media: .all, includeWishlist: false)
        XCTAssertEqual(partialResult.state, .partial)
        XCTAssertEqual(partialResult.records.count, 51)

        // Offline -> .offline preserving local records
        onlineFlag.set(false)
        let offlineResult = await coordinator.loadMonth(month: "2026-12", media: .all, includeWishlist: false)
        XCTAssertEqual(offlineResult.state, .offline)
        XCTAssertEqual(offlineResult.records.count, 51)

        // Unconnected -> .unconnected
        onlineFlag.set(true)
        env.prefs.clearAccountSession()
        let unconnectedResult = await coordinator.loadMonth(month: "2026-12", media: .all, includeWishlist: false)
        XCTAssertEqual(unconnectedResult.state, .unconnected)
        XCTAssertEqual(unconnectedResult.records.count, 51)
    }

    // 4. Stale account discard on mid-flight month & recall responses
    func testStaleAccountResponsesAreDiscarded() async throws {
        let env = makeEnv(userId: "u-old", deviceId: "d-old")
        defer { env.tearDown() }
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let bounds = try XCTUnwrap(TimelineCalendarHelper.monthStartEndBoundsMillis("2026-12", timeZone: seoul))
        let fromIso = isoString(ms: bounds.fromMs)
        let toIso = isoString(ms: bounds.toMs)
        let evalId = "11111111-1111-4111-8111-111111111111"

        CalendarMockURLProtocol.setHandler { req in
            let url = req.url!
            if url.path.hasSuffix("/calendar/month") {
                env.prefs.saveAuth(userId: "u-new-month", deviceId: "d-new-month", pairingCode: "NEWCODE1", allowCloudOverwriteForDifferentUser: true)
                let page = CalendarMonthPageResponse(
                    items: [self.makeLog(id: "stale-log", name: "이전 계정 작품")],
                    from: fromIso,
                    to: toIso,
                    asOf: "2026-12-15T10:00:00Z",
                    nextCursor: nil,
                    complete: true
                )
                return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(page))
            }
            env.prefs.saveAuth(userId: "u-new-recall", deviceId: "d-new-recall", pairingCode: "NEWCODE2", allowCloudOverwriteForDifferentUser: true)
            let recall = RecallEvaluationResponse(
                eligibility: "eligible",
                evaluationId: evalId,
                policyVersion: "v1",
                evaluatedAt: "2026-12-15T10:00:00Z",
                localDate: "2026-12-15",
                weekStart: "2026-12-14",
                candidate: RecallCandidateDto(
                    window: "year",
                    record: self.makeLog(id: "stale-recall", watchedAt: "2025-12-15T12:00:00Z")
                )
            )
            return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(recall))
        }

        let coordinator = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { env.repository.upsertLogsFromServerPage($0, notifyCalendar: false) },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-15T10:00:00Z")! },
            isOnlineProvider: { true },
            platformProvider: { "ios_native" },
            remoteAnalyticsEnabled: true
        )

        let monthRes = await coordinator.loadMonth(month: "2026-12", media: .all, includeWishlist: false)
        XCTAssertNotEqual(monthRes.state, .complete)
        XCTAssertNil(env.db.getWatchLogById("stale-log"))

        let recallRes = await coordinator.loadRecall(revision: 0)
        XCTAssertNil(recallRes)
        XCTAssertNil(env.db.getWatchLogById("stale-recall"))
        XCTAssertTrue(coordinator.pendingQueuedEventsForTesting().isEmpty)
    }

    // 5. Outbox & record/history ID preservation + recall unknown when outbox pending
    func testOutboxPreservationAndRecallUnknownWhilePending() async throws {
        let env = makeEnv()
        defer { env.tearDown() }
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let bounds = try XCTUnwrap(TimelineCalendarHelper.monthStartEndBoundsMillis("2026-12", timeZone: seoul))

        let localTitle = Title(id: "t-keep", provider: .tmdb, providerId: "100", type: .movie, name: "로컬 수정작")
        env.db.upsertTitle(localTitle, updatedAt: "2026-12-10T12:00:00Z")
        let localLog = WatchLog(
            id: "l-keep",
            title: localTitle,
            status: .done,
            note: "오프라인 메모",
            watchedAt: "2026-12-10T12:00:00Z",
            updatedAt: "2026-12-10T13:00:00Z"
        )
        env.db.upsertWatchLog(localLog, updatedAt: "2026-12-10T13:00:00Z", deletedAt: nil, syncStatus: "PENDING")
        env.db.insertHistory(WatchLogHistoryItem(id: "h-keep-1", logId: "l-keep", recordedAt: "2026-12-10T12:00:00Z", status: .done, note: "이전 메모"))
        _ = env.db.enqueueOutbox(entityType: "LOG", entityId: "l-keep", op: "UPSERT", payloadJson: "{}", updatedAt: "2026-12-10T13:00:00Z")

        let serverOlder = WatchLog(
            id: "l-keep",
            title: localTitle,
            status: .done,
            note: "오래된 서버 메모",
            watchedAt: "2026-12-10T12:00:00Z",
            updatedAt: "2026-12-10T12:00:00Z"
        )

        CalendarMockURLProtocol.setHandler { req in
            let url = req.url!
            let page = CalendarMonthPageResponse(
                items: [serverOlder],
                from: self.isoString(ms: bounds.fromMs),
                to: self.isoString(ms: bounds.toMs),
                asOf: "2026-12-15T10:00:00Z",
                nextCursor: nil,
                complete: true
            )
            return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(page))
        }

        let coordinator = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { env.repository.upsertLogsFromServerPage($0, notifyCalendar: false) },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-15T10:00:00Z")! },
            isOnlineProvider: { true },
            platformProvider: { "ios_native" },
            remoteAnalyticsEnabled: true
        )

        let res = await coordinator.loadMonth(month: "2026-12", media: .all, includeWishlist: false)
        XCTAssertEqual(res.state, .complete)
        XCTAssertEqual(env.db.getWatchLogById("l-keep")?.log.note, "오프라인 메모")
        XCTAssertEqual(env.db.getHistoryForLog("l-keep").map(\.id), ["h-keep-1"])
        XCTAssertEqual(env.db.outboxCount(), 1)

        // Pending outbox must force recall -> unknown (complete: false, source: "unknown")
        let recall = await coordinator.loadRecall(revision: 0)
        XCTAssertNil(recall)
        try await Task.sleep(nanoseconds: 50_000_000)
        let events = CalendarMockURLProtocol.recordedRequests().filter { $0.request.url?.path.hasSuffix("/nalytic/events") == true }
        XCTAssertFalse(events.isEmpty)
        if let body = events.first?.body,
           let obj = try JSONSerialization.jsonObject(with: body) as? [String: Any],
           let props = obj["properties"] as? [String: Any] {
            XCTAssertEqual(props["eligibility"] as? String, "unknown")
            XCTAssertEqual(props["source"] as? String, "unknown")
            let completeNum = try XCTUnwrap(props["complete"] as? NSNumber)
            XCTAssertEqual(CFGetTypeID(completeNum), CFBooleanGetTypeID())
            XCTAssertEqual(completeNum.boolValue, false)
        }
    }

    // 6. Recall windows, ineligible response, same-week dismissal & account clear
    func testRecallWindowsIneligibleAndSameWeekDismissal() async throws {
        XCTAssertEqual(TimelineCalendarHelper.recallWindowLabel(.year, locale: "ko"), "1년 전 이맘때")
        XCTAssertEqual(TimelineCalendarHelper.recallWindowLabel(.sixMonths, locale: "ko"), "반년 전 이맘때")
        XCTAssertEqual(TimelineCalendarHelper.recallWindowLabel(.month, locale: "ko"), "한 달 전 이맘때")
        XCTAssertEqual(TimelineCalendarHelper.recallWindowLabel(.year, locale: "en"), "Around a year ago")
        XCTAssertEqual(TimelineCalendarHelper.recallWindowLabel(.sixMonths, locale: "en"), "Around six months ago")
        XCTAssertEqual(TimelineCalendarHelper.recallWindowLabel(.month, locale: "en"), "Around a month ago")

        let env = makeEnv()
        defer { env.tearDown() }
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let evalId = "22222222-2222-4222-8222-222222222222"
        let recallLog = makeLog(id: "l-recall-1", name: "작년 명작", watchedAt: "2025-12-15T12:00:00Z", updatedAt: "2025-12-15T12:00:00Z")

        CalendarMockURLProtocol.setHandler { req in
            let url = req.url!
            if url.path.hasSuffix("/nalytic/events") {
                return (self.makeResponse(url: url, status: 200), Data(#"{"eventId":"x","accepted":true,"occurredAt":"2026-12-15T10:00:00Z"}"#.utf8))
            }
            let payload = RecallEvaluationResponse(
                eligibility: "eligible",
                evaluationId: evalId,
                policyVersion: "v1",
                evaluatedAt: "2026-12-15T10:00:00Z",
                localDate: "2026-12-15",
                weekStart: "2026-12-14",
                candidate: RecallCandidateDto(window: "six_months", record: recallLog)
            )
            return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(payload))
        }

        let coordinator = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { env.repository.upsertLogsFromServerPage($0, notifyCalendar: false) },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-15T10:00:00Z")! },
            isOnlineProvider: { true },
            platformProvider: { "ios_native" },
            remoteAnalyticsEnabled: false
        )

        let model = await coordinator.loadRecall(revision: 0)
        XCTAssertEqual(model?.window, .sixMonths)
        XCTAssertEqual(model?.record.id, "l-recall-1")

        // Dismiss in same Monday week -> suppressed
        coordinator.dismissRecall(userId: "u-cal-1", weekStart: "2026-12-14", logId: "l-recall-1")
        XCTAssertTrue(coordinator.isRecallDismissed(userId: "u-cal-1", weekStart: "2026-12-14", logId: "l-recall-1"))
        XCTAssertFalse(coordinator.isRecallDismissed(userId: "u-cal-1", weekStart: "2026-12-21", logId: "l-recall-1"))
        let suppressed = await coordinator.loadRecall(revision: 0)
        XCTAssertNil(suppressed)

        // Account cleared wipes dismissal
        coordinator.onAccountCleared(clearedUserId: "u-cal-1")
        XCTAssertFalse(coordinator.isRecallDismissed(userId: "u-cal-1", weekStart: "2026-12-14", logId: "l-recall-1"))
    }

    // 7. #344 analytics contract: default OFF, JSON bool complete, shared evaluationId, distinct eventIds, 400 drop, 503 retry, cross-account guard
    func testAnalyticsContractDefaultOffAndRetryGuards() async throws {
        XCTAssertFalse(TimelineCalendarCoordinator.defaultRemoteAnalyticsEnabled)

        let env = makeEnv()
        defer { env.tearDown() }
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let evalId = "33333333-3333-4333-8333-333333333333"

        CalendarMockURLProtocol.setHandler { req in
            return (self.makeResponse(url: req.url!, status: 200), Data(#"{"accepted":true}"#.utf8))
        }

        // Default OFF emits zero requests
        let offCoord = env.repository.calendarCoordinator!
        offCoord.trackCalendarOpen()
        offCoord.trackRecallImpression(evaluationId: evalId)
        await offCoord.flushCalendarEventsNow()
        XCTAssertTrue(CalendarMockURLProtocol.recordedRequests().isEmpty)

        // Enabled emits strict #344 contract
        var statusToReturn = 503
        CalendarMockURLProtocol.setHandler { req in
            return (self.makeResponse(url: req.url!, status: statusToReturn), Data(#"{"error":"tmp"}"#.utf8))
        }
        let clock = LockedDate(TimelineCalendarHelper.parseInstantDate("2026-12-22T01:00:00Z")!)
        let coord = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { seoul },
            nowProvider: { clock.get() },
            isOnlineProvider: { true },
            platformProvider: { "ios_native" },
            remoteAnalyticsEnabled: true
        )

        coord.trackCalendarOpen()
        await coord.flushCalendarEventsNow()
        let queuedAfter503 = coord.pendingQueuedEventsForTesting()
        XCTAssertEqual(queuedAfter503.count, 2) // entry_impression + calendar_open
        let savedEventId = queuedAfter503[0].eventId
        let savedOccurredAt = queuedAfter503[0].occurredAt

        // Switch account -> old account's queued events MUST NOT flush
        env.prefs.saveAuth(userId: "u-other", deviceId: "d-other", pairingCode: "OTHER123", allowCloudOverwriteForDifferentUser: true)
        statusToReturn = 200
        let beforeOtherFlush = CalendarMockURLProtocol.recordedRequests().count
        await coord.flushCalendarEventsNow()
        XCTAssertEqual(CalendarMockURLProtocol.recordedRequests().count, beforeOtherFlush)

        // Restore original owner -> exact same eventId & occurredAt are retried and accepted
        env.prefs.saveAuth(userId: "u-cal-1", deviceId: "d-cal-1", pairingCode: "ABCD2345", allowCloudOverwriteForDifferentUser: true)
        let retryStartIdx = CalendarMockURLProtocol.recordedRequests().count
        await coord.flushCalendarEventsNow()
        XCTAssertTrue(coord.pendingQueuedEventsForTesting().isEmpty)
        let retryBodies = CalendarMockURLProtocol.recordedRequests()[retryStartIdx...].compactMap { $0.body }
        let firstRetryObj = try XCTUnwrap(try JSONSerialization.jsonObject(with: retryBodies[0]) as? [String: Any])
        XCTAssertEqual(firstRetryObj["eventId"] as? String, savedEventId)
        XCTAssertEqual(firstRetryObj["occurredAt"] as? String, savedOccurredAt)
        XCTAssertEqual(firstRetryObj["platform"] as? String, "ios_native")
        XCTAssertEqual((firstRetryObj["properties"] as? [String: Any])?.isEmpty, true)
        XCTAssertEqual(CalendarMockURLProtocol.recordedRequests()[retryStartIdx].request.value(forHTTPHeaderField: "X-Client-Platform"), "ios_native")

        // 400 drops event without keeping it queued
        statusToReturn = 400
        coord.trackDaySelect()
        await coord.flushCalendarEventsNow()
        XCTAssertTrue(coord.pendingQueuedEventsForTesting().isEmpty)

        // Recall eligibility + impression + detail_open share evaluationId with distinct eventIds & JSON boolean complete
        statusToReturn = 200
        CalendarMockURLProtocol.setHandler { req in
            let url = req.url!
            if url.path.hasSuffix("/calendar/recall") {
                let payload = RecallEvaluationResponse(
                    eligibility: "ineligible",
                    evaluationId: evalId,
                    policyVersion: "v1",
                    evaluatedAt: "2026-12-22T01:00:00Z",
                    localDate: "2026-12-22",
                    weekStart: "2026-12-21",
                    candidate: nil
                )
                return (self.makeResponse(url: url, status: 200), try JSONEncoder().encode(payload))
            }
            return (self.makeResponse(url: url, status: 200), Data(#"{"accepted":true}"#.utf8))
        }
        _ = await coord.loadRecall(revision: 0)
        coord.trackRecallImpression(evaluationId: evalId)
        coord.trackRecallDetailOpened(evaluationId: evalId)
        await coord.flushCalendarEventsNow()

        let recallReqs = CalendarMockURLProtocol.recordedRequests()
            .filter { $0.request.url?.path.hasSuffix("/nalytic/events") == true }
        XCTAssertEqual(recallReqs.count, 3)
        var eventIds = Set<String>()
        for entry in recallReqs {
            XCTAssertEqual(entry.request.value(forHTTPHeaderField: "X-Client-Platform"), "ios_native")
            XCTAssertNil(entry.request.value(forHTTPHeaderField: "X-Device-Id"))
            let obj = try XCTUnwrap(try JSONSerialization.jsonObject(with: try XCTUnwrap(entry.body)) as? [String: Any])
            XCTAssertEqual(obj["platform"] as? String, "ios_native")
            let eid = try XCTUnwrap(obj["eventId"] as? String)
            XCTAssertTrue(TimelineCalendarHelper.isCanonicalLowercaseUUID(eid))
            eventIds.insert(eid)
            let props = try XCTUnwrap(obj["properties"] as? [String: Any])
            XCTAssertEqual(props["evaluationId"] as? String, evalId)
            XCTAssertEqual(props["policyVersion"] as? String, "v1")
            if (obj["eventName"] as? String) == "recall_eligibility" {
                let completeNum = try XCTUnwrap(props["complete"] as? NSNumber)
                XCTAssertEqual(CFGetTypeID(completeNum), CFBooleanGetTypeID())
                XCTAssertEqual(completeNum.boolValue, true)
                XCTAssertEqual(props["eligibility"] as? String, "ineligible")
            }
        }
        XCTAssertEqual(eventIds.count, 3)
    }

    // 8. #158 confirmed KO/EN labels & iPad 700pt threshold
    func testConfirmedCopyAndPadSpreadThreshold() {
        XCTAssertEqual(TimelineCalendarHelper.dayAccessibilityLabel(day: "2026-12-03", count: 2, locale: "ko"), "2026년 12월 3일 목요일, 기록 2건")
        XCTAssertEqual(TimelineCalendarHelper.dayAccessibilityLabel(day: "2026-12-03", count: 1, locale: "en"), "Thursday, December 3, 2026, 1 record")
        XCTAssertEqual(TimelineCalendarHelper.dayAccessibilityLabel(day: "2026-12-03", count: 2, locale: "en"), "Thursday, December 3, 2026, 2 records")

        XCTAssertTrue(PadLayoutMetrics.resolve(isRegularHorizontalClass: true, viewportWidth: 700).isSpread)
        XCTAssertFalse(PadLayoutMetrics.resolve(isRegularHorizontalClass: true, viewportWidth: 699).isSpread)
        XCTAssertFalse(PadLayoutMetrics.resolve(isRegularHorizontalClass: false, viewportWidth: 760).isSpread)
    }
}

private final class LockedBool: @unchecked Sendable {
    private let lock = NSLock()
    private var value: Bool
    init(_ value: Bool) { self.value = value }
    func get() -> Bool { lock.withLock { value } }
    func set(_ next: Bool) { lock.withLock { value = next } }
}

private final class LockedDate: @unchecked Sendable {
    private let lock = NSLock()
    private var value: Date
    init(_ value: Date) { self.value = value }
    func get() -> Date { lock.withLock { value } }
}
