import CoreFoundation
import Foundation
import XCTest
@testable import OttlineCore
@testable import OttlineMacApp

private final class MacCalendarMockURLProtocol: URLProtocol {
    private static let lock = NSLock()
    private static var _requests: [(request: URLRequest, body: Data?)] = []

    static func reset() {
        lock.withLock { _requests = [] }
    }

    static func requests() -> [(request: URLRequest, body: Data?)] {
        lock.withLock { _requests }
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let body = Self.readBody(from: request)
        Self.lock.withLock { Self._requests.append((request, body)) }
        let url = request.url!
        let responseBody: Data
        if url.path.hasSuffix("/calendar/recall") {
            responseBody = Data(#"{"eligibility":"ineligible","evaluationId":"44444444-4444-4444-8444-444444444444","policyVersion":"v1","evaluatedAt":"2026-12-22T01:00:00Z","localDate":"2026-12-22","weekStart":"2026-12-21","candidate":null}"#.utf8)
        } else {
            responseBody = Data(#"{"accepted":true}"#.utf8)
        }
        let resp = HTTPURLResponse(
            url: url,
            statusCode: 200,
            httpVersion: nil,
            headerFields: ["Content-Type": "application/json"]
        )!
        client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: responseBody)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}

    private static func readBody(from request: URLRequest) -> Data? {
        if let body = request.httpBody { return body }
        guard let stream = request.httpBodyStream else { return nil }
        stream.open()
        defer { stream.close() }
        var data = Data()
        let buffer = UnsafeMutablePointer<UInt8>.allocate(capacity: 4096)
        defer { buffer.deallocate() }
        while stream.hasBytesAvailable {
            let count = stream.read(buffer, maxLength: 4096)
            if count <= 0 { break }
            data.append(buffer, count: count)
        }
        return data
    }
}

final class MacTimelineCalendarTests: XCTestCase {
    override func tearDown() {
        MacCalendarMockURLProtocol.reset()
        super.tearDown()
    }

    func testMacCalendarPlatformSplitPreservesGeneralEventCompatibility() async throws {
        let suiteName = "ottline.mac.cal.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_cal_test_\(UUID().uuidString).db")
            .path
        let db = OttlineDatabase(path: dbPath)
        defer {
            db.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: dbPath + suffix)
            }
            defaults.removePersistentDomain(forName: suiteName)
        }

        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.mac.cal.\(UUID().uuidString)",
            vault: InMemoryRecoveryVaultStore(isAvailable: true)
        )
        prefs.saveAuth(userId: "u-mac-1", deviceId: "d-mac-1", pairingCode: "MAC01234")
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MacCalendarMockURLProtocol.self]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))
        let repo = OttlineRepository(db: db, prefs: prefs, api: api)

        // General event must stay body platform="ios_native" + header X-Client-Platform="macos_native" (#344 compat)
        repo.trackEvent("app_open")
        try await Task.sleep(nanoseconds: 100_000_000)

        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let coord = TimelineCalendarCoordinator(
            db: db,
            prefs: prefs,
            api: api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-22T01:00:00Z")! },
            isOnlineProvider: { true },
            platformProvider: { "macos_native" },
            remoteAnalyticsEnabled: true
        )
        _ = await coord.loadRecall(revision: 0)
        coord.trackCalendarOpen()
        await coord.flushCalendarEventsNow()

        let analyticsReqs = MacCalendarMockURLProtocol.requests()
            .filter { $0.request.url?.path.hasSuffix("/nalytic/events") == true }
        XCTAssertGreaterThanOrEqual(analyticsReqs.count, 3)

        var sawGeneral = false
        var sawRecallEligibility = false
        var sawCalendarOpen = false
        for entry in analyticsReqs {
            XCTAssertEqual(entry.request.value(forHTTPHeaderField: "X-Client-Platform"), "macos_native")
            let obj = try XCTUnwrap(try JSONSerialization.jsonObject(with: try XCTUnwrap(entry.body)) as? [String: Any])
            let name = try XCTUnwrap(obj["eventName"] as? String)
            if name == "app_open" {
                sawGeneral = true
                XCTAssertEqual(obj["platform"] as? String, "ios_native")
            } else if name == "recall_eligibility" {
                sawRecallEligibility = true
                XCTAssertEqual(obj["platform"] as? String, "macos_native")
                let props = try XCTUnwrap(obj["properties"] as? [String: Any])
                let completeNum = try XCTUnwrap(props["complete"] as? NSNumber)
                XCTAssertEqual(CFGetTypeID(completeNum), CFBooleanGetTypeID())
                XCTAssertEqual(completeNum.boolValue, true)
            } else if name == "calendar_open" {
                sawCalendarOpen = true
                XCTAssertEqual(obj["platform"] as? String, "macos_native")
            }
        }
        XCTAssertTrue(sawGeneral)
        XCTAssertTrue(sawRecallEligibility)
        XCTAssertTrue(sawCalendarOpen)
    }

    func testMacKeyboardDayNavigationLayoutBreakpointAndOverlayRouting() {
        // Month/year rollover navigation
        let prevMonth = TimelineCalendarHelper.navigateDay(from: "2026-12-01", inMonth: "2026-12", offsetDays: -1)
        XCTAssertEqual(prevMonth.month, "2026-11")
        XCTAssertEqual(prevMonth.day, "2026-11-30")

        let nextYear = TimelineCalendarHelper.navigateDay(from: "2026-12-31", inMonth: "2026-12", offsetDays: 1)
        XCTAssertEqual(nextYear.month, "2027-01")
        XCTAssertEqual(nextYear.day, "2027-01-01")

        let nextWeek = TimelineCalendarHelper.navigateDay(from: "2026-12-28", inMonth: "2026-12", offsetDays: 7)
        XCTAssertEqual(nextWeek.month, "2027-01")
        XCTAssertEqual(nextWeek.day, "2027-01-04")

        // Mac 2-column breakpoint
        XCTAssertTrue(TimelineCalendarLayoutMode.macSpread(availableWidth: 780).isTwoColumn)
        XCTAssertFalse(TimelineCalendarLayoutMode.macSpread(availableWidth: 779).isTwoColumn)

        // Overlay routing preserves distinct calendar return metadata
        let appState = OttlineMacAppState()
        appState.activeTab = .timeline
        appState.overlayStack.append(
            .titleDetailFromCalendar(
                titleId: "t-1",
                logId: "l-1",
                recallEvaluationId: "44444444-4444-4444-8444-444444444444",
                backToCalendar: true
            )
        )
        XCTAssertEqual(appState.overlayStack.count, 1)
        _ = appState.overlayStack.popLast()
        XCTAssertTrue(appState.overlayStack.isEmpty)
        XCTAssertEqual(appState.activeTab, .timeline)
    }
}
