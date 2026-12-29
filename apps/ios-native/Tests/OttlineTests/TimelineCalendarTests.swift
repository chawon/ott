import CoreFoundation
import Foundation
import SwiftUI
import UIKit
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

    // 9. Regression #1: Cross-month keyboard rollover clears old selectedDay and restores Escape focus
    @MainActor
    func testKeyboardMonthRolloverClearsSelectedDayAndEscapeFocus() {
        let env = makeEnv()
        defer { env.tearDown() }
        let seoul = TimeZone(identifier: "Asia/Seoul")!
        let coord = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-31T03:00:00Z")! },
            isOnlineProvider: { false }
        )

        coord.navigation.viewMode = .calendar
        coord.navigation.month = "2026-12"
        coord.selectDay("2026-12-31")
        XCTAssertEqual(coord.navigation.selectedDay, "2026-12-31")

        // Same-month move preserves selectedDay
        let sameMonthDay = coord.moveFocusDay(by: -1)
        XCTAssertEqual(coord.navigation.month, "2026-12")
        XCTAssertEqual(sameMonthDay, "2026-12-30")
        XCTAssertEqual(coord.navigation.selectedDay, "2026-12-31")

        // Restore focus to Dec 31, then right arrow -> Jan 1 clears Dec 31 selection and anchor
        coord.navigation.focusedDay = "2026-12-31"
        let nextYearDay = coord.moveFocusDay(by: 1)
        XCTAssertEqual(coord.navigation.month, "2027-01")
        XCTAssertEqual(nextYearDay, "2027-01-01")
        XCTAssertNil(coord.navigation.selectedDay)
        XCTAssertNil(coord.navigation.calendarScrollAnchorId)
        XCTAssertEqual(coord.navigation.lastReturnFocusTarget, .day("2027-01-01"))

        // Select Jan 1, then left arrow -> Dec 31 clears Jan 1
        coord.selectDay("2027-01-01")
        let backToDec = coord.moveFocusDay(by: -1)
        XCTAssertEqual(coord.navigation.month, "2026-12")
        XCTAssertEqual(backToDec, "2026-12-31")
        XCTAssertNil(coord.navigation.selectedDay)

        // Dec 1 -> -1 -> Nov 30
        coord.selectDay("2026-12-01")
        let prevMonthDay = coord.moveFocusDay(by: -1)
        XCTAssertEqual(coord.navigation.month, "2026-11")
        XCTAssertEqual(prevMonthDay, "2026-11-30")
        XCTAssertNil(coord.navigation.selectedDay)

        // Dec 28 -> +7 -> Jan 4
        coord.navigation.month = "2026-12"
        coord.selectDay("2026-12-28")
        let plusWeekDay = coord.moveFocusDay(by: 7)
        XCTAssertEqual(coord.navigation.month, "2027-01")
        XCTAssertEqual(plusWeekDay, "2027-01-04")
        XCTAssertNil(coord.navigation.selectedDay)

        // Dec 3 -> -7 -> Nov 26
        coord.navigation.month = "2026-12"
        coord.selectDay("2026-12-03")
        let minusWeekDay = coord.moveFocusDay(by: -7)
        XCTAssertEqual(coord.navigation.month, "2026-11")
        XCTAssertEqual(minusWeekDay, "2026-11-26")
        XCTAssertNil(coord.navigation.selectedDay)

        // Escape clears selectedDay and restores focusedDay to that day within current month
        coord.selectDay("2026-11-26")
        coord.clearSelectedDay()
        XCTAssertNil(coord.navigation.selectedDay)
        XCTAssertNil(coord.navigation.calendarScrollAnchorId)
        XCTAssertEqual(coord.navigation.focusedDay, "2026-11-26")
        XCTAssertEqual(coord.navigation.lastReturnFocusTarget, .day("2026-11-26"))
    }

    // 10. Regression #2: Calendar filter change + return to list resets cursor, fetches page 1, and blocks stale responses
    @MainActor
    func testListPaginationFilterChangeViaCalendarAndStaleResponseGuard() async throws {
        let env = makeEnv()
        defer { env.tearDown() }

        // Seed 2 local books
        for idx in 1...2 {
            let localBook = makeLog(
                id: "local-book-\(idx)",
                titleId: "t-local-book-\(idx)",
                name: "로컬 책 \(idx)",
                type: .book,
                watchedAt: "2026-12-0\(idx)T12:00:00Z",
                updatedAt: "2026-12-0\(idx)T12:00:00Z"
            )
            env.db.upsertWatchLog(localBook, updatedAt: localBook.updatedAt, syncStatus: "SYNCED")
        }
        env.repository.reloadFromLocalDb(notifyCalendar: false)

        let olderBook = makeLog(
            id: "srv-book-old",
            titleId: "t-srv-book-old",
            name: "과거 월 책",
            type: .book,
            watchedAt: "2026-08-15T12:00:00Z",
            updatedAt: "2026-08-15T12:00:00Z"
        )
        let staleAllLog = makeLog(
            id: "srv-all-1",
            titleId: "t-srv-all-1",
            name: "전체 영화",
            type: .movie,
            watchedAt: "2026-12-12T12:00:00Z",
            updatedAt: "2026-12-12T12:00:00Z"
        )

        CalendarMockURLProtocol.setHandler { req in
            let comps = URLComponents(url: req.url!, resolvingAgainstBaseURL: false)!
            let ct = comps.queryItems?.first(where: { $0.name == "contentType" })?.value
            if ct == "book" {
                let page = WatchLogPageResponse(items: [olderBook], nextCursor: "cur_book_1")
                return (self.makeResponse(url: req.url!, status: 200), try JSONEncoder().encode(page))
            }
            let page = WatchLogPageResponse(items: [staleAllLog], nextCursor: "cur_all_1")
            return (self.makeResponse(url: req.url!, status: 200), try JSONEncoder().encode(page))
        }

        let pagination = TimelineListPaginationController()
        let allQuery = TimelineListQuery(typeFilter: "all", userId: "u-cal-1")
        let bookQuery = TimelineListQuery(typeFilter: "book", userId: "u-cal-1")

        // Step 1: List ("all") loads page 1 -> cur_all_1
        await pagination.loadFirstPage(
            query: allQuery,
            api: env.api,
            currentUserId: { env.prefs.snapshot.userId },
            upsert: { env.repository.upsertLogsFromServerPage($0) }
        )
        XCTAssertEqual(pagination.nextCursor, "cur_all_1")
        XCTAssertTrue(pagination.hasMorePages)

        // Step 2: Enter Calendar -> switch filter to "book" -> invalidate immediately clears stale cursor
        pagination.invalidateForFilterOrModeChange(nextQuery: bookQuery)
        XCTAssertNil(pagination.nextCursor)
        XCTAssertFalse(pagination.hasMorePages)

        // Step 3: Return to List with "book" -> fresh page 1 with cursor == nil & contentType == "book"
        await pagination.loadFirstPage(
            query: bookQuery,
            api: env.api,
            currentUserId: { env.prefs.snapshot.userId },
            upsert: { env.repository.upsertLogsFromServerPage($0) }
        )
        XCTAssertEqual(pagination.nextCursor, "cur_book_1")
        XCTAssertTrue(pagination.hasMorePages)
        XCTAssertNotNil(env.db.getWatchLogById("srv-book-old"))

        let bookReq = CalendarMockURLProtocol.recordedRequests().last?.request
        let bookComps = try XCTUnwrap(bookReq.flatMap { URLComponents(url: $0.url!, resolvingAgainstBaseURL: false) })
        XCTAssertEqual(bookComps.queryItems?.first(where: { $0.name == "contentType" })?.value, "book")
        XCTAssertNil(bookComps.queryItems?.first(where: { $0.name == "cursor" })?.value)

        // Step 4: Delayed stale "all" response must never overwrite newer "book" cursor
        // Use URLProtocol's non-blocking deferral so "book" genuinely completes BEFORE "all" responds.
        let deferredProto = DeferredAllURLProtocol.self
        deferredProto.configure(allLog: staleAllLog, bookLog: olderBook)
        let defConfig = URLSessionConfiguration.ephemeral
        defConfig.protocolClasses = [deferredProto]
        let defApi = OttlineApiClient(prefs: env.prefs, session: URLSession(configuration: defConfig))
        deferredProto.enableDelayOnNextAll()
        let staleTask = Task {
            await pagination.loadFirstPage(
                query: allQuery,
                api: defApi,
                currentUserId: { env.prefs.snapshot.userId },
                upsert: { env.repository.upsertLogsFromServerPage($0) }
            )
        }
        let waitStarted = await deferredProto.waitForDelayedAllStart()
        XCTAssertTrue(waitStarted)
        await pagination.loadFirstPage(
            query: bookQuery,
            api: defApi,
            currentUserId: { env.prefs.snapshot.userId },
            upsert: { env.repository.upsertLogsFromServerPage($0) }
        )
        XCTAssertEqual(pagination.nextCursor, "cur_book_1")
        XCTAssertTrue(deferredProto.releaseDelayedAll())
        await staleTask.value

        XCTAssertEqual(pagination.nextCursor, "cur_book_1")
        XCTAssertTrue(pagination.hasMorePages)
    }

    // 11. Regression #3 + Bonus #4: 30-record day row-level anchor return & recall viewport visibility
    @MainActor
    func testLongDayListRowAnchorReturnAndViewportRecallVisibility() {
        let env = makeEnv()
        defer { env.tearDown() }
        let seoul = TimeZone(identifier: "Asia/Seoul")!
        let coord = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-15T03:00:00Z")! },
            isOnlineProvider: { false }
        )

        let records: [WatchLog] = (1...30).map { idx in
            let id = String(format: "log-%02d", idx)
            return makeLog(id: id, titleId: "t-\(id)", name: "기록 \(idx)", watchedAt: "2026-12-15T12:00:00Z")
        }
        coord.navigation.month = "2026-12"
        coord.monthResult = CalendarMonthResult(state: .complete, records: records, asOf: "2026-12-15T03:00:00Z")

        // Open last record (log-30) -> returns to log-30 anchor
        coord.prepareReturnToRecord(day: "2026-12-15", logId: "log-30")
        XCTAssertEqual(coord.navigation.lastReturnFocusTarget, .record(day: "2026-12-15", logId: "log-30"))
        XCTAssertEqual(coord.resolveActiveReturnScrollAnchor(), "calendar-record-log-30")

        // Scroll to top, open first record (log-01) -> returns to log-01 anchor
        coord.prepareReturnToRecord(day: "2026-12-15", logId: "log-01")
        XCTAssertEqual(coord.navigation.lastReturnFocusTarget, .record(day: "2026-12-15", logId: "log-01"))
        XCTAssertEqual(coord.resolveActiveReturnScrollAnchor(), "calendar-record-log-01")

        // If record disappears after refresh -> gracefully falls back to day panel anchor
        coord.monthResult = CalendarMonthResult(state: .complete, records: Array(records.dropFirst()), asOf: "2026-12-15T03:05:00Z")
        XCTAssertEqual(coord.resolveActiveReturnScrollAnchor(), TimelineCalendarHelper.dayPanelAnchorId)

        // Switching month clears row anchor and returns nil
        coord.navigation.focusedDay = "2026-12-31"
        _ = coord.moveFocusDay(by: 1)
        XCTAssertNil(coord.resolveActiveReturnScrollAnchor())

        // Recall viewport visibility boundaries (minVisibleRatio = 0.2)
        XCTAssertFalse(TimelineCalendarHelper.isCardVisibleInViewport(cardMinY: -200, cardMaxY: -10, viewportHeight: 700))
        XCTAssertFalse(TimelineCalendarHelper.isCardVisibleInViewport(cardMinY: 710, cardMaxY: 850, viewportHeight: 700))
        XCTAssertFalse(TimelineCalendarHelper.isCardVisibleInViewport(cardMinY: -90, cardMaxY: 10, viewportHeight: 700)) // 10/100 = 0.10
        XCTAssertTrue(TimelineCalendarHelper.isCardVisibleInViewport(cardMinY: -80, cardMaxY: 20, viewportHeight: 700)) // 20/100 = 0.20
        XCTAssertTrue(TimelineCalendarHelper.isCardVisibleInViewport(cardMinY: 40, cardMaxY: 180, viewportHeight: 700))
    }

    // 12. #344 pre-activation: block height-0 exposure and recompute on viewportHeight resize
    @MainActor
    func testRecallViewportExposureHeightZeroAndResizeSequence() async throws {
        XCTAssertFalse(TimelineCalendarCoordinator.defaultRemoteAnalyticsEnabled)

        let env = makeEnv()
        defer { env.tearDown() }
        CalendarMockURLProtocol.setHandler { req in
            (self.makeResponse(url: req.url!, status: 200), Data(#"{"accepted":true}"#.utf8))
        }
        let coord = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { TimeZone(identifier: "Asia/Seoul")! },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-23T00:00:00Z")! },
            isOnlineProvider: { true },
            remoteAnalyticsEnabled: true
        )

        let eval1 = "11111111-1111-4111-8111-111111111111"
        let eval2 = "22222222-2222-4222-8222-222222222222"
        var tracker = RecallViewportExposureTracker()
        let fixedCard = CGRect(x: 0, y: 600, width: 320, height: 100)

        // Pre-measurement height 0 edge cases must never emit exposure.
        XCTAssertNil(tracker.evaluate(evaluationId: eval1, isVisible: true, tracksViewport: true, viewportHeight: 0))
        XCTAssertNil(tracker.evaluate(evaluationId: eval1, isVisible: false, tracksViewport: true, cardFrame: fixedCard, viewportHeight: 0))
        XCTAssertNil(tracker.evaluate(evaluationId: eval1, isVisible: true, tracksViewport: true, viewportHeight: 0))
        XCTAssertNil(tracker.evaluate(evaluationId: eval2, isVisible: true, tracksViewport: true, viewportHeight: 0))
        XCTAssertFalse(tracker.isInViewport)

        // Exact HQ sequence: card 600..700pt fixed, viewport height 0 -> 610 -> 620 -> 610 -> 620pt => cumulative 0 -> 0 -> 1 -> 1 -> 1
        var seqTracker = RecallViewportExposureTracker()
        let heights: [CGFloat] = [0, 610, 620, 610, 620]
        var cumulativeCounts: [Int] = []
        var visibilityStates: [Bool] = []
        var emittedCount = 0

        for (index, height) in heights.enumerated() {
            if let emitted = seqTracker.evaluate(
                evaluationId: eval1,
                isVisible: true,
                tracksViewport: true,
                cardFrame: index == 0 ? fixedCard : nil,
                viewportHeight: height
            ) {
                emittedCount += 1
                coord.trackRecallImpression(evaluationId: emitted)
            }
            cumulativeCounts.append(emittedCount)
            visibilityStates.append(seqTracker.isInViewport)
        }
        XCTAssertEqual(cumulativeCounts, [0, 0, 1, 1, 1])
        XCTAssertEqual(visibilityStates, [false, false, true, false, true])

        await coord.flushCalendarEventsNow()
        let eval1Impressions = CalendarMockURLProtocol.recordedRequests().filter { entry in
            guard entry.request.url?.path.hasSuffix("/nalytic/events") == true,
                  let body = entry.body,
                  let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
                  (obj["eventName"] as? String) == "recall_impression",
                  let props = obj["properties"] as? [String: Any] else {
                return false
            }
            return (props["evaluationId"] as? String) == eval1
        }
        XCTAssertEqual(eval1Impressions.count, 1)

        // Shrink back to 610pt -> new evaluationId stays blocked until height grows to 620pt.
        XCTAssertNil(seqTracker.evaluate(evaluationId: eval1, isVisible: true, tracksViewport: true, viewportHeight: 610))
        XCTAssertNil(seqTracker.evaluate(evaluationId: eval2, isVisible: true, tracksViewport: true, viewportHeight: 610))
        XCTAssertEqual(seqTracker.evaluate(evaluationId: eval2, isVisible: true, tracksViewport: true, viewportHeight: 620), eval2)
    }

    // 13. #344 pre-activation: real SwiftUI TimelineRecallCardView transition in UIHostingController
    @MainActor
    func testTimelineRecallCardViewScreenStateTransitionExposure() async throws {
        let env = makeEnv()
        defer { env.tearDown() }
        CalendarMockURLProtocol.setHandler { req in
            (self.makeResponse(url: req.url!, status: 200), Data(#"{"accepted":true}"#.utf8))
        }
        let coord = TimelineCalendarCoordinator(
            db: env.db,
            prefs: env.prefs,
            api: env.api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { TimeZone(identifier: "Asia/Seoul")! },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-23T00:00:00Z")! },
            isOnlineProvider: { true },
            remoteAnalyticsEnabled: true
        )

        let eval1 = "33333333-3333-4333-8333-333333333333"
        let eval2 = "44444444-4444-4444-8444-444444444444"
        let sampleLog = makeLog(id: "recall-ui-1", name: "회상 테스트 영화", watchedAt: "2025-12-23T03:00:00Z", posterUrl: nil)
        let hostState = RecallTestHostState(
            containerHeight: 0,
            model: RecallUiModel(evaluationId: eval1, policyVersion: "v1", weekStart: "2026-12-21", window: .year, record: sampleLog)
        )

        var emittedIds: [String] = []
        let rootView = RecallViewportTestHostView(
            state: hostState,
            timeZone: TimeZone(identifier: "Asia/Seoul")!,
            onCardAppeared: { emittedId in
                emittedIds.append(emittedId)
                coord.trackRecallImpression(evaluationId: emittedId)
            }
        )

        let controller = UIHostingController(rootView: rootView)
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 420, height: 900))
        window.rootViewController = controller
        window.makeKeyAndVisible()
        defer { window.isHidden = true }

        func settle() {
            controller.view.setNeedsLayout()
            controller.view.layoutIfNeeded()
            RunLoop.main.run(until: Date().addingTimeInterval(0.2))
            controller.view.layoutIfNeeded()
        }

        // Step 0: height = 0 (pre-measurement) -> must measure card frame >= 600pt and emit 0 impressions.
        settle()
        XCTAssertEqual(emittedIds.count, 0)
        let initialFrame = try XCTUnwrap(hostState.measuredCardFrame)
        XCTAssertGreaterThan(initialFrame.height, 0)
        XCTAssertGreaterThanOrEqual(initialFrame.minY, 595)

        let belowThreshold = floor(initialFrame.minY + initialFrame.height * 0.10)
        let atThreshold = ceil(initialFrame.minY + initialFrame.height * 0.20)
        var cumulative = [emittedIds.count] // height 0 -> 0
        var framesByHeight: [CGRect] = []

        for nextHeight in [belowThreshold, atThreshold, belowThreshold, atThreshold] {
            hostState.containerHeight = nextHeight
            settle()
            cumulative.append(emittedIds.count)
            if let f = hostState.measuredCardFrame {
                framesByHeight.append(f)
            }
        }
        XCTAssertEqual(cumulative, [0, 0, 1, 1, 1])
        XCTAssertEqual(framesByHeight.count, 4)
        for frame in framesByHeight {
            XCTAssertEqual(frame.minY, framesByHeight[0].minY, accuracy: 0.5)
            XCTAssertEqual(frame.maxY, framesByHeight[0].maxY, accuracy: 0.5)
        }

        // Shrink below threshold and replace evaluationId -> 0 until expanded back to atThreshold -> 1.
        hostState.containerHeight = belowThreshold
        settle()
        hostState.model = RecallUiModel(evaluationId: eval2, policyVersion: "v1", weekStart: "2026-12-21", window: .year, record: sampleLog)
        settle()
        XCTAssertEqual(emittedIds, [eval1])

        hostState.containerHeight = atThreshold
        settle()
        XCTAssertEqual(emittedIds, [eval1, eval2])

        await coord.flushCalendarEventsNow()
        let sentEvalIds: [String] = CalendarMockURLProtocol.recordedRequests().compactMap { entry in
            guard entry.request.url?.path.hasSuffix("/nalytic/events") == true,
                  let body = entry.body,
                  let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
                  (obj["eventName"] as? String) == "recall_impression",
                  let props = obj["properties"] as? [String: Any] else {
                return nil
            }
            return props["evaluationId"] as? String
        }
        XCTAssertEqual(sentEvalIds, [eval1, eval2])
    }
}

private final class RecallTestHostState: ObservableObject {
    @Published var containerHeight: CGFloat
    @Published var model: RecallUiModel
    var measuredCardFrame: CGRect?

    init(containerHeight: CGFloat, model: RecallUiModel) {
        self.containerHeight = containerHeight
        self.model = model
    }
}

private struct TestRecallFramePreferenceKey: PreferenceKey {
    static var defaultValue: CGRect = .zero
    static func reduce(value: inout CGRect, nextValue: () -> CGRect) {
        let next = nextValue()
        if next != .zero {
            value = next
        }
    }
}

private struct RecallViewportTestHostView: View {
    @ObservedObject var state: RecallTestHostState
    let timeZone: TimeZone
    let onCardAppeared: (String) -> Void

    var body: some View {
        GeometryReader { scrollGeo in
            ScrollView {
                VStack(spacing: 0) {
                    Color.clear.frame(height: 600)
                    TimelineRecallCardView(
                        model: state.model,
                        timeZone: timeZone,
                        isVisible: true,
                        scrollCoordinateSpaceName: TimelineCalendarCoordinateSpace.scroll,
                        viewportHeight: scrollGeo.size.height,
                        onCardAppeared: onCardAppeared,
                        onOpenDetail: { _ in },
                        onDismiss: {}
                    )
                    .background(
                        GeometryReader { cardGeo in
                            Color.clear.preference(
                                key: TestRecallFramePreferenceKey.self,
                                value: cardGeo.frame(in: .named(TimelineCalendarCoordinateSpace.scroll))
                            )
                        }
                    )
                }
            }
            .coordinateSpace(name: TimelineCalendarCoordinateSpace.scroll)
            .onPreferenceChange(TestRecallFramePreferenceKey.self) { frame in
                state.measuredCardFrame = frame
            }
        }
        .frame(width: 390, height: state.containerHeight, alignment: .top)
        .environment(\.ottlinePalette, OttlinePalette.light)
        .environment(\.appLocale, "ko")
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

private final class DeferredAllURLProtocol: URLProtocol {
    private static let lock = NSLock()
    private static var allPageData = Data()
    private static var bookPageData = Data()
    private static var delayNextAll = false
    private static var didStart = false
    private static var deferredDeliver: (() -> Void)?

    static func configure(allLog: WatchLog, bookLog: WatchLog) {
        let enc = JSONEncoder()
        let allData = (try? enc.encode(WatchLogPageResponse(items: [allLog], nextCursor: "cur_all_1"))) ?? Data()
        let bookData = (try? enc.encode(WatchLogPageResponse(items: [bookLog], nextCursor: "cur_book_1"))) ?? Data()
        lock.withLock {
            allPageData = allData
            bookPageData = bookData
            delayNextAll = false
            didStart = false
            deferredDeliver = nil
        }
    }

    static func enableDelayOnNextAll() {
        lock.withLock {
            delayNextAll = true
            didStart = false
            deferredDeliver = nil
        }
    }

    static func waitForDelayedAllStart() async -> Bool {
        let deadline = Date().addingTimeInterval(5)
        while Date() < deadline {
            if lock.withLock({ didStart }) {
                return true
            }
            try? await Task.sleep(nanoseconds: 10_000_000)
        }
        return lock.withLock { didStart }
    }

    static func releaseDelayedAll() -> Bool {
        let fn: (() -> Void)? = lock.withLock {
            let f = deferredDeliver
            deferredDeliver = nil
            return f
        }
        guard let fn else { return false }
        DispatchQueue.global().async(execute: fn)
        return true
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let url = request.url!
        let comps = URLComponents(url: url, resolvingAgainstBaseURL: false)
        let ct = comps?.queryItems?.first(where: { $0.name == "contentType" })?.value
        let (data, shouldDelay): (Data, Bool) = Self.lock.withLock {
            if ct == "book" {
                return (Self.bookPageData, false)
            }
            let delay = Self.delayNextAll
            Self.delayNextAll = false
            return (Self.allPageData, delay)
        }
        let resp = HTTPURLResponse(
            url: url,
            statusCode: 200,
            httpVersion: nil,
            headerFields: ["Content-Type": "application/json"]
        )!
        let deliver: () -> Void = { [weak self] in
            guard let self else { return }
            self.client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            self.client?.urlProtocol(self, didLoad: data)
            self.client?.urlProtocolDidFinishLoading(self)
        }
        if shouldDelay {
            Self.lock.withLock {
                Self.deferredDeliver = deliver
                Self.didStart = true
            }
        } else {
            deliver()
        }
    }

    override func stopLoading() {}
}
