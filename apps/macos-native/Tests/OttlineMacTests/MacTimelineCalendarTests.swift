import AppKit
import CoreFoundation
import Foundation
import SwiftUI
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

    @MainActor
    func testMacKeyboardMonthRolloverListReturnAndRowAnchorRestore() async throws {
        let suiteName = "ottline.mac.cal.reg.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_cal_reg_\(UUID().uuidString).db")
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
            keychainService: "app.ottline.mac.cal.reg.\(UUID().uuidString)",
            vault: InMemoryRecoveryVaultStore(isAvailable: true)
        )
        prefs.saveAuth(userId: "u-mac-reg", deviceId: "d-mac-reg", pairingCode: "MACREG01")
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MacPaginationMockURLProtocol.self]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))
        let repo = OttlineRepository(db: db, prefs: prefs, api: api)

        // 1. Cross-month rollover clears previous selectedDay and Escape restores focusedDay
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let coord = TimelineCalendarCoordinator(
            db: db,
            prefs: prefs,
            api: api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-31T03:00:00Z")! },
            isOnlineProvider: { false },
            platformProvider: { "macos_native" }
        )
        coord.navigation.month = "2026-12"
        coord.selectDay("2026-12-31")
        let nextDay = coord.moveFocusDay(by: 1)
        XCTAssertEqual(coord.navigation.month, "2027-01")
        XCTAssertEqual(nextDay, "2027-01-01")
        XCTAssertNil(coord.navigation.selectedDay)
        XCTAssertNil(coord.navigation.calendarScrollAnchorId)

        coord.selectDay("2027-01-01")
        _ = coord.moveFocusDay(by: -1)
        XCTAssertEqual(coord.navigation.month, "2026-12")
        XCTAssertNil(coord.navigation.selectedDay)

        coord.selectDay("2026-12-28")
        XCTAssertEqual(coord.moveFocusDay(by: 7), "2027-01-04")
        XCTAssertNil(coord.navigation.selectedDay)

        coord.navigation.month = "2026-12"
        coord.selectDay("2026-12-03")
        XCTAssertEqual(coord.moveFocusDay(by: -7), "2026-11-26")
        XCTAssertNil(coord.navigation.selectedDay)

        coord.selectDay("2026-11-26")
        coord.clearSelectedDay()
        XCTAssertEqual(coord.navigation.focusedDay, "2026-11-26")
        XCTAssertEqual(coord.navigation.lastReturnFocusTarget, .day("2026-11-26"))

        // 2. Mac list pagination filter change via Calendar + stale response guard
        let allLog = WatchLog(
            id: "mac-all-1",
            title: Title(id: "mt-all-1", provider: .tmdb, providerId: "1", type: .movie, name: "전체 영화"),
            status: .done,
            watchedAt: "2026-12-12T12:00:00Z",
            updatedAt: "2026-12-12T12:00:00Z"
        )
        let bookLog = WatchLog(
            id: "mac-book-old",
            title: Title(id: "mt-book-old", provider: .kakao, providerId: "2", type: .book, name: "과거 책"),
            status: .done,
            watchedAt: "2026-07-02T12:00:00Z",
            updatedAt: "2026-07-02T12:00:00Z"
        )
        MacPaginationMockURLProtocol.configure(allLog: allLog, bookLog: bookLog)

        let pagination = TimelineListPaginationController()
        let allQuery = TimelineListQuery(typeFilter: "all", userId: "u-mac-reg")
        let bookQuery = TimelineListQuery(typeFilter: "book", userId: "u-mac-reg")
        await pagination.loadFirstPage(
            query: allQuery,
            api: api,
            currentUserId: { prefs.snapshot.userId },
            upsert: { repo.upsertLogsFromServerPage($0) }
        )
        XCTAssertEqual(pagination.nextCursor, "mac_cur_all")

        pagination.invalidateForFilterOrModeChange(nextQuery: bookQuery)
        XCTAssertNil(pagination.nextCursor)
        XCTAssertFalse(pagination.hasMorePages)

        await pagination.loadFirstPage(
            query: bookQuery,
            api: api,
            currentUserId: { prefs.snapshot.userId },
            upsert: { repo.upsertLogsFromServerPage($0) }
        )
        XCTAssertEqual(pagination.nextCursor, "mac_cur_book")
        XCTAssertNotNil(db.getWatchLogById("mac-book-old"))

        MacPaginationMockURLProtocol.enableDelayOnNextAll()
        let delayedTask = Task {
            await pagination.loadFirstPage(
                query: allQuery,
                api: api,
                currentUserId: { prefs.snapshot.userId },
                upsert: { repo.upsertLogsFromServerPage($0) }
            )
        }
        let waitStarted = await MacPaginationMockURLProtocol.waitForDelayedAllStart()
        XCTAssertTrue(waitStarted)
        await pagination.loadFirstPage(
            query: bookQuery,
            api: api,
            currentUserId: { prefs.snapshot.userId },
            upsert: { repo.upsertLogsFromServerPage($0) }
        )
        XCTAssertTrue(MacPaginationMockURLProtocol.releaseDelayedAll())
        await delayedTask.value
        XCTAssertEqual(pagination.nextCursor, "mac_cur_book")

        // 3. 30-record row anchor restore across 780pt breakpoint
        let records: [WatchLog] = (1...30).map { idx in
            let id = String(format: "mac-log-%02d", idx)
            return WatchLog(
                id: id,
                title: Title(id: "mt-\(id)", provider: .tmdb, providerId: "\(idx)", type: .movie, name: "기록 \(idx)"),
                status: .done,
                watchedAt: "2026-12-15T12:00:00Z",
                updatedAt: "2026-12-15T12:00:00Z"
            )
        }
        coord.navigation.month = "2026-12"
        coord.monthResult = CalendarMonthResult(state: .complete, records: records, asOf: "2026-12-15T03:00:00Z")
        coord.prepareReturnToRecord(day: "2026-12-15", logId: "mac-log-30")
        XCTAssertEqual(coord.resolveActiveReturnScrollAnchor(), "calendar-record-mac-log-30")
        XCTAssertTrue(TimelineCalendarLayoutMode.macSpread(availableWidth: 780).isTwoColumn)
        XCTAssertFalse(TimelineCalendarLayoutMode.macSpread(availableWidth: 779).isTwoColumn)
        XCTAssertEqual(coord.resolveActiveReturnScrollAnchor(), "calendar-record-mac-log-30")
        coord.prepareReturnToRecord(day: "2026-12-15", logId: "mac-log-01")
        XCTAssertEqual(coord.resolveActiveReturnScrollAnchor(), "calendar-record-mac-log-01")
    }

    @MainActor
    func testMacRecallCardScreenStateTransitionExposure() async throws {
        XCTAssertFalse(TimelineCalendarCoordinator.defaultRemoteAnalyticsEnabled)

        let suiteName = "ottline.mac.recall.vp.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_recall_vp_\(UUID().uuidString).db")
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
            keychainService: "app.ottline.mac.recall.vp.\(UUID().uuidString)",
            vault: InMemoryRecoveryVaultStore(isAvailable: true)
        )
        prefs.saveAuth(userId: "u-mac-vp", deviceId: "d-mac-vp", pairingCode: "MACVP001")
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MacCalendarMockURLProtocol.self]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))
        let seoul = try XCTUnwrap(TimeZone(identifier: "Asia/Seoul"))
        let coord = TimelineCalendarCoordinator(
            db: db,
            prefs: prefs,
            api: api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-23T00:00:00Z")! },
            isOnlineProvider: { true },
            platformProvider: { "macos_native" },
            remoteAnalyticsEnabled: true
        )

        // 1. Unit check: fixed 600..700pt card across 0 -> 610 -> 620 -> 610 -> 620pt yields 0 -> 0 -> 1 -> 1 -> 1
        var tracker = RecallViewportExposureTracker()
        let evalUnit = "55555555-5555-4555-8555-555555555555"
        var unitCumulative: [Int] = []
        var unitEmitted = 0
        for (idx, h) in [CGFloat(0), 610, 620, 610, 620].enumerated() {
            if tracker.evaluate(
                evaluationId: evalUnit,
                isVisible: true,
                tracksViewport: true,
                cardFrame: idx == 0 ? CGRect(x: 0, y: 600, width: 320, height: 100) : nil,
                viewportHeight: h
            ) != nil {
                unitEmitted += 1
            }
            unitCumulative.append(unitEmitted)
        }
        XCTAssertEqual(unitCumulative, [0, 0, 1, 1, 1])

        // 2. Real NSHostingView + NSWindow screen state transition check
        let eval1 = "66666666-6666-4666-8666-666666666666"
        let eval2 = "77777777-7777-4777-8777-777777777777"
        let sampleLog = WatchLog(
            id: "mac-recall-ui-1",
            title: Title(id: "mt-recall-ui-1", provider: .local, providerId: "1", type: .movie, name: "Mac 회상 테스트"),
            status: .done,
            watchedAt: "2025-12-23T03:00:00Z",
            updatedAt: "2025-12-23T03:00:00Z"
        )
        let hostState = MacRecallTestHostState(
            containerHeight: 0,
            model: RecallUiModel(evaluationId: eval1, policyVersion: "v1", weekStart: "2026-12-21", window: .year, record: sampleLog)
        )
        var emittedIds: [String] = []
        let hosting = NSHostingView(
            rootView: MacRecallViewportTestHostView(
                state: hostState,
                timeZone: seoul,
                onCardAppeared: { emittedId in
                    emittedIds.append(emittedId)
                    coord.trackRecallImpression(evaluationId: emittedId)
                }
            )
        )
        hosting.frame = NSRect(x: 0, y: 0, width: 480, height: 900)
        // Use a deferred offscreen NSWindow without ordering it front/back so headless macOS CI
        // runners lacking a Metal GPU never hit MTLLoader's "Target device architecture is nil" assert.
        let window = NSWindow(
            contentRect: NSRect(x: 0, y: 0, width: 480, height: 900),
            styleMask: [.titled, .closable, .resizable],
            backing: .buffered,
            defer: true
        )
        window.contentView = hosting

        try withExtendedLifetime(window) {
            func settle() {
                hosting.layoutSubtreeIfNeeded()
                RunLoop.main.run(until: Date().addingTimeInterval(0.2))
                hosting.layoutSubtreeIfNeeded()
            }

            settle()
            XCTAssertEqual(emittedIds.count, 0)
            let initialFrame = try XCTUnwrap(hostState.measuredCardFrame)
            XCTAssertGreaterThan(initialFrame.height, 0)
            XCTAssertGreaterThanOrEqual(initialFrame.minY, 595)

            let belowThreshold = floor(initialFrame.minY + initialFrame.height * 0.10)
            let atThreshold = ceil(initialFrame.minY + initialFrame.height * 0.20)
            var cumulative = [emittedIds.count]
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

            hostState.containerHeight = belowThreshold
            settle()
            hostState.model = RecallUiModel(evaluationId: eval2, policyVersion: "v1", weekStart: "2026-12-21", window: .year, record: sampleLog)
            settle()
            XCTAssertEqual(emittedIds, [eval1])

            hostState.containerHeight = atThreshold
            settle()
            XCTAssertEqual(emittedIds, [eval1, eval2])
        }

        await coord.flushCalendarEventsNow()
        let impressions = MacCalendarMockURLProtocol.requests().compactMap { entry -> (String, String)? in
            guard entry.request.url?.path.hasSuffix("/nalytic/events") == true,
                  let body = entry.body,
                  let obj = try? JSONSerialization.jsonObject(with: body) as? [String: Any],
                  (obj["eventName"] as? String) == "recall_impression",
                  let platform = obj["platform"] as? String,
                  let props = obj["properties"] as? [String: Any],
                  let evalId = props["evaluationId"] as? String else {
                return nil
            }
            return (evalId, platform)
        }
        XCTAssertEqual(impressions.map(\.0), [eval1, eval2])
        XCTAssertEqual(impressions.map(\.1), ["macos_native", "macos_native"])
    }
}

private final class MacRecallTestHostState: ObservableObject {
    @Published var containerHeight: CGFloat
    @Published var model: RecallUiModel
    var measuredCardFrame: CGRect?

    init(containerHeight: CGFloat, model: RecallUiModel) {
        self.containerHeight = containerHeight
        self.model = model
    }
}

private struct MacTestRecallFramePreferenceKey: PreferenceKey {
    static var defaultValue: CGRect = .zero
    static func reduce(value: inout CGRect, nextValue: () -> CGRect) {
        let next = nextValue()
        if next != .zero {
            value = next
        }
    }
}

private struct MacRecallViewportTestHostView: View {
    @ObservedObject var state: MacRecallTestHostState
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
                                key: MacTestRecallFramePreferenceKey.self,
                                value: cardGeo.frame(in: .named(TimelineCalendarCoordinateSpace.scroll))
                            )
                        }
                    )
                }
            }
            .coordinateSpace(name: TimelineCalendarCoordinateSpace.scroll)
            .onPreferenceChange(MacTestRecallFramePreferenceKey.self) { frame in
                state.measuredCardFrame = frame
            }
        }
        .frame(width: 440, height: state.containerHeight, alignment: .top)
        .environment(\.ottlinePalette, OttlinePalette.light)
        .environment(\.appLocale, "ko")
    }
}

private final class MacPaginationMockURLProtocol: URLProtocol {
    private static let lock = NSLock()
    private static var allPageData = Data()
    private static var bookPageData = Data()
    private static var delayNextAll = false
    private static var didStart = false
    private static var deferredDeliver: (() -> Void)?

    static func configure(allLog: WatchLog, bookLog: WatchLog) {
        let enc = JSONEncoder()
        let allData = (try? enc.encode(WatchLogPageResponse(items: [allLog], nextCursor: "mac_cur_all"))) ?? Data()
        let bookData = (try? enc.encode(WatchLogPageResponse(items: [bookLog], nextCursor: "mac_cur_book"))) ?? Data()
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
