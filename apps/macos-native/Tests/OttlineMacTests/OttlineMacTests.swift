import AppKit
import XCTest
@testable import OttlineCore
@testable import OttlineMacApp

final class OttlineMacTests: XCTestCase {
    private var macOpenDbsByPath: [String: [OttlineDatabase]] = [:]

    func testMacCorePlatformPathsPreferencesAndShareDrain() async throws {
        XCTAssertNotNil(NSImage(named: "menubar_icon"))
        let suiteName = "ottline.mac.test.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: defaults,
            keychainService: "app.ottline.mac.test.\(UUID().uuidString)"
        )
        XCTAssertTrue(prefs.snapshot.macosMenuBarEnabled)
        prefs.setMacosMenuBarEnabled(false)
        XCTAssertFalse(prefs.snapshot.macosMenuBarEnabled)

        let db = OttlineDatabase()
        XCTAssertTrue(db.databasePath.contains("app.ottline/OttlineDB/ottline_v2.db"))

        let yt = ShareIntentParser.parse(sharedText: "인셉션 4K 리뷰 - YouTube https://youtu.be/xyz")
        XCTAssertEqual(yt.query, "인셉션 4K 리뷰")
        XCTAssertEqual(yt.suggestedPlatform, "YouTube")

        let entry = SharedExtensionLogEntry(
            id: "mac-shared-1",
            title: Title(id: "t-mac-1", provider: .tmdb, providerId: "27205", type: .movie, name: "인셉션"),
            status: .done,
            rating: 5.0,
            note: "맥 테스트 기록",
            ott: "넷플릭스",
            watchedAt: "2026-11-17T11:00:00Z",
            createdAt: "2026-11-17T11:00:00Z"
        )
        prefs.enqueueSharedExtensionLog(entry)

        let tempDbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_test_\(UUID().uuidString).db")
            .path
        let tempDb = OttlineDatabase(path: tempDbPath)
        defer {
            tempDb.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: tempDbPath + suffix)
            }
        }
        let repo = OttlineRepository(db: tempDb, prefs: prefs, api: OttlineApiClient(prefs: prefs))
        let count = await repo.drainSharedExtensionQueue()
        XCTAssertEqual(count, 1)
        XCTAssertEqual(repo.logs.first?.id, "mac-shared-1")

        // Verify on-device share card PNG generation (`1080x1920` Story & `1080x1350` Feed) & temporary file export
        let sampleLog = repo.logs.first!
        let storyImg = await MacImageExportHelper.renderShareCardImage(
            log: sampleLog,
            ratioKey: "9:16",
            showRatingLabel: true,
            includeNote: true,
            includeSignature: true,
            nickname: "밤산책",
            personaKey: .cinemaKeeper,
            locale: "ko"
        )
        let storyRep = try XCTUnwrap(storyImg.representations.compactMap { $0 as? NSBitmapImageRep }.first)
        XCTAssertEqual(storyRep.pixelsWide, 1080)
        XCTAssertEqual(storyRep.pixelsHigh, 1920)

        let feedImg = await MacImageExportHelper.renderShareCardImage(
            log: sampleLog,
            ratioKey: "4:5",
            showRatingLabel: true,
            includeNote: true,
            includeSignature: false,
            locale: "en"
        )
        let feedRep = try XCTUnwrap(feedImg.representations.compactMap { $0 as? NSBitmapImageRep }.first)
        XCTAssertEqual(feedRep.pixelsWide, 1080)
        XCTAssertEqual(feedRep.pixelsHigh, 1350)

        let cardImg = await MainActor.run {
            MacImageExportHelper.renderFallbackShareCard(log: sampleLog, ratioKey: "9:16", locale: "ko")
        }
        XCTAssertGreaterThan(cardImg.size.width, 0)
        guard let pngData = MacImageExportHelper.pngData(from: storyImg) else {
            return XCTFail("Expected PNG data from on-device share card")
        }
        XCTAssertGreaterThan(pngData.count, 8)
        XCTAssertEqual(Array(pngData.prefix(4)), [0x89, 0x50, 0x4E, 0x47])
        guard let tempUrl = MacImageExportHelper.writeTempSharePng(data: pngData, titleName: "인셉션: 1부/2부") else {
            return XCTFail("Expected temporary share PNG URL")
        }
        defer { try? FileManager.default.removeItem(at: tempUrl) }
        XCTAssertTrue(FileManager.default.fileExists(atPath: tempUrl.path))
        XCTAssertEqual(tempUrl.pathExtension.lowercased(), "png")
    }

    func testFeaturedPosterLayoutAndBookCoverResolution() {
        let standard = MacFeaturedBodyLayout.metrics(forTotalWidth: 749)
        XCTAssertEqual(standard.posterWidth, 332)
        XCTAssertEqual(standard.posterHeight, 498)
        XCTAssertEqual(standard.storyWidth, 391)

        let wide = MacFeaturedBodyLayout.metrics(forTotalWidth: 809)
        XCTAssertEqual(wide.posterWidth, 359)
        XCTAssertEqual(wide.posterHeight, 539)
        XCTAssertEqual(wide.storyWidth, 424)

        let narrow = MacFeaturedBodyLayout.metrics(forTotalWidth: 280)
        XCTAssertGreaterThanOrEqual(narrow.posterWidth, 135)
        XCTAssertEqual(narrow.posterHeight, round(narrow.posterWidth * 1.5))

        let kakaoThumb = "https://search1.kakaocdn.net/thumb/R120x174.q85/?fname=http%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F542617"
        XCTAssertEqual(
            MacFeaturedPosterView.originalBookCoverUrl(kakaoThumb),
            "https://t1.daumcdn.net/lbook/image/542617"
        )
        XCTAssertNil(MacFeaturedPosterView.originalBookCoverUrl("https://example.com/thumb/R120x174/?fname=https://t1.daumcdn.net/lbook/image/542617"))
        XCTAssertNil(MacFeaturedPosterView.originalBookCoverUrl("https://search1.kakaocdn.net/thumb/R120x174.q85/?fname=https://evil.example/lbook/image/542617"))

        let movieCandidates = MacFeaturedPosterView.candidateUrls(
            posterUrl: "https://image.tmdb.org/t/p/w342/abc.jpg",
            titleType: .movie
        )
        XCTAssertEqual(movieCandidates.first?.absoluteString, "https://image.tmdb.org/t/p/w780/abc.jpg")
    }

    func testMacClientPlatformHeaderAndDeviceDisplayName() {
        XCTAssertEqual(OttlineApiClient.defaultClientPlatform, "macos_native")
        XCTAssertEqual(OttlineApiClient.defaultDeviceName, "Mac (ottline)")
        XCTAssertEqual(
            DeviceItem(id: "d1", os: "macOS", browser: "Unknown Browser").displayName,
            "macOS"
        )
        XCTAssertEqual(
            DeviceItem(id: "d2", os: "macOS", browser: "macOS App").displayName,
            "macOS App · macOS"
        )
    }

    func testUniversalQuickLinkAliasesAndBrowserHandoffMerge() async throws {
        final class HandoffMockProtocol: URLProtocol {
            static var seenClientPlatforms: [String] = []
            static var seenPaths: [String] = []

            override class func canInit(with request: URLRequest) -> Bool { true }
            override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

            override func startLoading() {
                if let plat = request.value(forHTTPHeaderField: "X-Client-Platform") {
                    Self.seenClientPlatforms.append(plat)
                }
                let path = request.url?.path ?? ""
                Self.seenPaths.append(path)

                let body: String
                if path == "/api/auth/register" {
                    body = #"{"userId":"u-temp","deviceId":"d-mac-temp","pairingCode":"TEMP0001"}"#
                } else if path == "/api/sync/push" {
                    body = #"{"results":[]}"#
                } else if path == "/api/auth/pair" {
                    body = #"{"userId":"u-web","deviceId":"d-mac-paired","pairingCode":"ABCD2345","mergedLogsCount":1}"#
                } else if path == "/api/auth/profile" {
                    body = #"{"userId":"u-web","nickname":"밤산책","personaKey":"book_drifter","pairingCode":"ABCD2345"}"#
                } else if path == "/api/sync/pull" {
                    body = #"{"serverTime":"2026-11-18T14:00:00Z","titles":[],"logs":[],"history":[]}"#
                } else {
                    body = "{}"
                }

                let response = HTTPURLResponse(
                    url: request.url!,
                    statusCode: 200,
                    httpVersion: nil,
                    headerFields: ["Content-Type": "application/json"]
                )!
                client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: Data(body.utf8))
                client?.urlProtocolDidFinishLoading(self)
            }

            override func stopLoading() {}
        }

        let suiteName = "ottline.mac.handoff.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.mac.handoff.\(UUID().uuidString)"
        )
        prefs.setLocale("ko")

        let tempDbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_handoff_\(UUID().uuidString).db")
            .path

        HandoffMockProtocol.seenClientPlatforms = []
        HandoffMockProtocol.seenPaths = []
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [HandoffMockProtocol.self]
        let mockSession = URLSession(configuration: config)

        let handoffDb = OttlineDatabase(path: tempDbPath)
        defer {
            handoffDb.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: tempDbPath + suffix)
            }
        }
        let repo = OttlineRepository(
            db: handoffDb,
            prefs: prefs,
            api: OttlineApiClient(prefs: prefs, session: mockSession)
        )
        let appState = OttlineMacAppState()

        // 1. Standard `ottline://quick?quick=1&title=...&q=...&platform=...&type=video`
        let quickUrl = URL(string: "ottline://quick?quick=1&title=%EB%8D%94%20%EB%B2%A0%EC%96%B4&q=%EB%8D%94%20%EB%B2%A0%EC%96%B4&platform=Netflix&type=video&source_url=https://netflix.com/watch/1")!
        appState.handleIncomingUrl(quickUrl, repository: repo)
        XCTAssertEqual(appState.quickRecordRequest?.initialQuery, "더 베어")
        XCTAssertEqual(appState.quickRecordRequest?.initialTypeTab, "video")
        XCTAssertEqual(appState.quickRecordRequest?.prefilledPlatform, "Netflix")

        // 2. Alias parsing (`capture_title`, `capture_platform`, `capture_type`, `id`)
        let aliasUrl = URL(string: "ottline://quick-record?capture_title=Dune&capture_platform=Apple%20Books&capture_type=book&id=t-99")!
        XCTAssertEqual(
            OttlineDeepLinkParser.parse(aliasUrl),
            .quickRecord(ParsedQuickRecordLink(query: "Dune", typeTab: "book", platform: "Apple Books", titleId: "t-99"))
        )

        // 3. Handoff start URL & empty status guidance
        let startUrl = try XCTUnwrap(repo.buildBrowserHandoffStartUrl())
        XCTAssertTrue(startUrl.absoluteString.hasPrefix("https://ottline.app/ko?native_handoff=1&ts="))

        let emptyOutcome = await repo.importBrowserHandoff(ParsedBrowserHandoff(status: "empty"))
        XCTAssertFalse(emptyOutcome.success)
        XCTAssertTrue(emptyOutcome.message.contains("8자리 연결 코드"))

        // 4. Seed 1 offline local record, then receive `ottline://open?handoff=1&status=ok...` and verify lossless merge
        _ = await repo.saveLogForTitle(
            candidateTitle: Title(id: "local-t-1", provider: .tmdb, providerId: "155", type: .movie, name: "다크 나이트"),
            draft: LogDraft(status: .done, watchedAt: "2026-11-18T10:00:00Z")
        )
        let okUrl = URL(string: "ottline://open?handoff=1&status=ok&user_id=u-web&device_id=d-web&pairing_code=abcd2345&nickname=%EB%B0%A4%EC%82%B0%EC%B1%85&persona_key=book_drifter")!
        guard case .browserHandoff(let parsedOk) = OttlineDeepLinkParser.parse(okUrl) else {
            return XCTFail("Expected browserHandoff parse result")
        }
        let okOutcome = await repo.importBrowserHandoff(parsedOk)
        XCTAssertTrue(okOutcome.success)
        XCTAssertTrue(HandoffMockProtocol.seenPaths.contains("/api/auth/register"))
        XCTAssertTrue(HandoffMockProtocol.seenPaths.contains("/api/sync/push"))
        XCTAssertTrue(HandoffMockProtocol.seenPaths.contains("/api/auth/pair"))
        XCTAssertTrue(HandoffMockProtocol.seenPaths.contains("/api/sync/pull"))
        XCTAssertTrue(HandoffMockProtocol.seenClientPlatforms.allSatisfy { $0 == "macos_native" })
        XCTAssertEqual(prefs.snapshot.userId, "u-web")
        XCTAssertEqual(prefs.snapshot.deviceId, "d-mac-paired")
        XCTAssertNotEqual(prefs.snapshot.deviceId, "d-web")
        XCTAssertEqual(prefs.snapshot.pairingCode, "ABCD2345")
        XCTAssertEqual(prefs.snapshot.nickname, "밤산책")
        XCTAssertEqual(prefs.snapshot.personaKey, .bookDrifter)
    }

    func testMacFutureTimeline202PollingDroppedRecoveryAndCrossLocaleIsolation() async {
        final class MacMockRecTransport: RecommendationTransport, @unchecked Sendable {
            private let lock = NSLock()
            private var states: [Result<RecommendationState, Error>] = []
            private var fallback: RecommendationState
            private var onGenerate: ((String) async throws -> (Int, RecommendationState))?
            private(set) var requestIds: [String] = []

            init(initial: RecommendationState) { self.fallback = initial }
            func setFallback(_ s: RecommendationState) { lock.withLock { fallback = s } }
            func enqueue(_ list: [Result<RecommendationState, Error>]) { lock.withLock { states.append(contentsOf: list) } }
            func setOnGenerate(_ fn: @escaping (String) async throws -> (Int, RecommendationState)) { lock.withLock { onGenerate = fn } }

            func getRecommendationState() async throws -> RecommendationState {
                let res: Result<RecommendationState, Error> = lock.withLock {
                    states.isEmpty ? .success(fallback) : states.removeFirst()
                }
                return try res.get()
            }

            func generateRecommendations(requestId: String) async throws -> (statusCode: Int, state: RecommendationState) {
                let fn = lock.withLock { () -> ((String) async throws -> (Int, RecommendationState))? in
                    requestIds.append(requestId)
                    return onGenerate
                }
                if let fn { return try await fn(requestId) }
                return (200, lock.withLock { fallback })
            }

            func excludeRecommendation(_ item: RecommendationItem) async throws -> RecommendationExclusion {
                RecommendationExclusion(key: "k-\(item.name)", name: item.name, type: item.type)
            }

            func restoreRecommendationExclusion(key: String) async throws {}
        }

        XCTAssertEqual(OttlineApiClient.recommendationGenerateTimeoutSeconds, 90)
        XCTAssertTrue(OttlineApiClient.defaultUserAgent.contains("Macintosh; Mac OS X"))

        let suiteName = "ottline.mac.future.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }
        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.mac.future.\(UUID().uuidString)"
        )

        func makeState(items: [RecommendationItem], used: Int, genId: String?, generating: Bool = false) -> RecommendationState {
            RecommendationState(
                items: items,
                exclusions: [],
                quota: RecommendationQuota(date: "2026-11-21", timezone: "Asia/Seoul", limit: 3, used: used, remaining: max(0, 3 - used), resetsAt: "2026-11-22T00:00:00+09:00"),
                generatedAt: items.isEmpty ? nil : "2026-11-21T15:00:00+09:00",
                generationId: genId,
                generating: generating,
                hasBatch: !items.isEmpty,
                eligible: true
            )
        }

        let prevItem = RecommendationItem(name: "맥 기존작", type: .movie, reason: "이전")
        let doneItem = RecommendationItem(name: "맥 복구작", type: .series, reason: "202 폴링 복구")
        let sInitial = makeState(items: [prevItem], used: 1, genId: "mac-gen-1")
        let sRunning = makeState(items: [prevItem], used: 1, genId: "mac-gen-1", generating: true)
        let sOtherLocaleDone = makeState(items: [prevItem], used: 2, genId: "mac-gen-1", generating: false)
        let sCompleted = makeState(items: [doneItem], used: 3, genId: "mac-req-2", generating: false)

        let transport = MacMockRecTransport(initial: sInitial)
        var attempt = 0
        transport.setOnGenerate { _ in
            attempt += 1
            if attempt == 1 {
                return (202, sRunning)
            }
            // Retry drops response while server completes
            transport.setFallback(sCompleted)
            throw URLError(.timedOut)
        }
        transport.enqueue([
            .success(sInitial),
            .failure(URLError(.networkConnectionLost)),
            .success(sOtherLocaleDone), // other locale finished -> NOT success for ko!
            .success(sOtherLocaleDone), // retry pre-check `/state`
            .success(sCompleted)        // post-drop recovery `/state`
        ])

        let coord = FutureTimelineCoordinator(
            transport: transport,
            attemptStore: prefs,
            ensureUserId: { "mac-user-1" },
            pollIntervalNanoseconds: 1_000_000,
            maxPollAttempts: 8,
            maxConsecutivePollErrors: 3,
            uuidGenerator: { "mac-req-2" }
        )

        await coord.loadState(locale: "ko")
        await coord.requestGeneration(locale: "ko")

        // After 202 polling through transient error, other locale finished -> preserved previous batch + same requestId
        XCTAssertEqual(coord.state.items.map(\.name), ["맥 기존작"])
        XCTAssertTrue(coord.hasPendingAttempt)
        XCTAssertNotNil(coord.errorMessage)
        XCTAssertEqual(prefs.pendingRecommendationRequestId(userId: "mac-user-1", locale: "ko"), "mac-req-2")

        // Retry uses exact same `mac-req-2`, drops response, and recovers completed batch from `/state`
        await coord.requestGeneration(locale: "ko")
        XCTAssertEqual(transport.requestIds, ["mac-req-2", "mac-req-2"])
        XCTAssertEqual(coord.state.items.map(\.name), ["맥 복구작"])
        XCTAssertEqual(coord.state.quota.used, 3)
        XCTAssertFalse(coord.hasPendingAttempt)
        XCTAssertNil(coord.errorMessage)
    }

    func testMacServerAccountDeletionPreservationTogetherHelpersAndWidgetSnapshot() async throws {
        final class MacDeleteMockProtocol: URLProtocol {
            nonisolated(unsafe) static var statusCode: Int = 500
            nonisolated(unsafe) static var failOffline: Bool = false
            nonisolated(unsafe) static var seenPaths: [String] = []

            override class func canInit(with request: URLRequest) -> Bool { true }
            override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

            override func startLoading() {
                Self.seenPaths.append(request.url?.path ?? "")
                if Self.failOffline {
                    client?.urlProtocol(self, didFailWithError: URLError(.notConnectedToInternet))
                    return
                }
                let resp = HTTPURLResponse(
                    url: request.url!,
                    statusCode: Self.statusCode,
                    httpVersion: nil,
                    headerFields: ["Content-Type": "application/json"]
                )!
                client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: Data("{}".utf8))
                client?.urlProtocolDidFinishLoading(self)
            }

            override func stopLoading() {}
        }

        XCTAssertEqual(AppPreferences.macAppGroupId, "3Z9ULN66D4.group.app.ottline")

        let suiteName = "ottline.mac.del.\(UUID().uuidString)"
        let groupSuiteName = "ottline.mac.group.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let groupDefaults = UserDefaults(suiteName: groupSuiteName)!
        defer {
            defaults.removePersistentDomain(forName: suiteName)
            groupDefaults.removePersistentDomain(forName: groupSuiteName)
        }

        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: groupDefaults,
            keychainService: "app.ottline.mac.del.\(UUID().uuidString)"
        )
        prefs.setLocale("ko")
        prefs.saveAuth(userId: "u-mac-del", deviceId: "d-mac-del", pairingCode: "MAC12345", nickname: "맥유저", personaKey: .cinemaKeeper)

        let tempDbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_del_\(UUID().uuidString).db")
            .path

        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MacDeleteMockProtocol.self]
        let mockSession = URLSession(configuration: config)
        let delDb = OttlineDatabase(path: tempDbPath)
        defer {
            delDb.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: tempDbPath + suffix)
            }
        }
        let repo = OttlineRepository(
            db: delDb,
            prefs: prefs,
            api: OttlineApiClient(prefs: prefs, session: mockSession)
        )

        _ = await repo.saveLogForTitle(
            candidateTitle: Title(id: "t-mac-keep", provider: .tmdb, providerId: "550", type: .movie, name: "파이트 클럽"),
            draft: LogDraft(status: .inProgress, note: "맥 위젯 테스트", watchedAt: "2026-11-23T10:00:00Z")
        )

        // Verify shared widget snapshot written for macOS WidgetKit extension
        let snapData = try XCTUnwrap(groupDefaults.data(forKey: AppPreferences.widgetSnapshotKey))
        let snap = try JSONDecoder().decode(SharedWidgetSnapshot.self, from: snapData)
        XCTAssertEqual(snap.continueItem?.titleName, "파이트 클럽")
        XCTAssertEqual(snap.inProgressCount, 1)

        // 1. Offline failure preserves local DB & session
        MacDeleteMockProtocol.seenPaths = []
        MacDeleteMockProtocol.failOffline = true
        let offlineOutcome = await repo.performServerAccountDeletion(locale: "ko")
        XCTAssertFalse(offlineOutcome.isSuccess)
        XCTAssertEqual(repo.logs.count, 1)
        XCTAssertEqual(prefs.snapshot.userId, "u-mac-del")

        // 2. HTTP 500 preserves local DB & session
        MacDeleteMockProtocol.failOffline = false
        MacDeleteMockProtocol.statusCode = 500
        let errOutcome = await repo.performServerAccountDeletion(locale: "en")
        XCTAssertFalse(errOutcome.isSuccess)
        XCTAssertTrue(errOutcome.message.contains("Couldn't delete server data"))
        XCTAssertEqual(repo.logs.count, 1)
        XCTAssertEqual(prefs.snapshot.userId, "u-mac-del")

        // 3. HTTP 204 succeeds and clears local DB & session
        MacDeleteMockProtocol.statusCode = 204
        let okOutcome = await repo.performServerAccountDeletion(locale: "ko")
        XCTAssertTrue(okOutcome.isSuccess)
        XCTAssertEqual(repo.logs.count, 0)
        XCTAssertNil(prefs.snapshot.userId)
        XCTAssertTrue(MacDeleteMockProtocol.seenPaths.contains("/api/auth/account"))

        // 4. Together filter/sort & reaction race guard
        let sampleDiscussions = [
            DiscussionListItem(id: "m1", titleId: "tm1", titleName: "Dune", titleType: .movie, commentCount: 2, createdAt: "2026-11-20T10:00:00Z"),
            DiscussionListItem(id: "b1", titleId: "tb1", titleName: "Dune Messiah", titleType: .book, commentCount: 9, createdAt: "2026-11-22T10:00:00Z")
        ]
        XCTAssertEqual(
            TogetherFilterSort.filterAndSort(sampleDiscussions, selectedType: "book", searchQuery: "dune", sortBy: "comments").map(\.id),
            ["b1"]
        )
        var guardState = TogetherReactionGuard()
        let t1 = guardState.beginLoad(for: "m1")
        guardState.markMutation(for: "m1")
        XCTAssertFalse(guardState.shouldApplyLoad(for: "m1", token: t1))

        // 5. Widget & Public Discussion deep link parsing (`ottline://title/...`, `ottline://public/...`, Universal Links)
        XCTAssertEqual(
            OttlineDeepLinkParser.parse(URL(string: "ottline://title/t-mac-keep")!),
            .overlay(.titleDetail("t-mac-keep"))
        )
        XCTAssertEqual(
            OttlineDeepLinkParser.parse(URL(string: "ottline://public/disc-42")!),
            .overlay(.publicDiscussion("disc-42"))
        )
        XCTAssertEqual(
            OttlineDeepLinkParser.parse(URL(string: "https://ottline.app/ko/public/disc-42")!),
            .overlay(.publicDiscussion("disc-42"))
        )

        // 6. Spotlight Korean brand aliases (`오티티라인`, `오티티 라인`) & zero-log brand entry (#187)
        let macLog = WatchLog(
            id: "mac-spot-1",
            title: Title(id: "t-mac-spot", type: .movie, name: "컨택트"),
            status: .done,
            note: "언어와 시간의 여운",
            ott: "넷플릭스",
            watchedAt: "2026-11-29T10:00:00Z"
        )
        let macSpotPayload = SpotlightIndexManager.makePayload(for: macLog, locale: "ko")
        XCTAssertTrue(macSpotPayload.keywords.contains("ottline"))
        XCTAssertTrue(macSpotPayload.keywords.contains("오티티라인"))
        XCTAssertTrue(macSpotPayload.keywords.contains("오티티 라인"))
        XCTAssertTrue(macSpotPayload.keywords.contains("오트라인"))
        let brandPayload = SpotlightIndexManager.makeBrandEntryPayload(locale: "ko")
        XCTAssertEqual(brandPayload.title, "ottline")
        XCTAssertEqual(brandPayload.uniqueIdentifier, SpotlightIndexManager.brandUniqueIdentifier)
        XCTAssertNil(SpotlightIndexManager.parseTitleId(from: brandPayload.uniqueIdentifier))
        XCTAssertTrue(brandPayload.contentDescription.contains("오티티라인"))
        XCTAssertTrue(brandPayload.keywords.contains("오티티라인"))
        XCTAssertTrue(brandPayload.keywords.contains("오티티 라인"))

        // 7. #207 continueSeries deduplication on local report
        let olderSeries = WatchLog(
            id: "mac-s-old",
            title: Title(id: "t-mac-series", type: .series, name: "세브란스"),
            status: .inProgress,
            seasonNumber: 1,
            episodeNumber: 4,
            watchedAt: "2026-11-01T10:00:00Z"
        )
        let newerSeriesDone = WatchLog(
            id: "mac-s-done",
            title: Title(id: "t-mac-series", type: .series, name: "세브란스"),
            status: .done,
            seasonNumber: 1,
            episodeNumber: 9,
            watchedAt: "2026-11-12T10:00:00Z"
        )
        let localReport = PersonalReportBuilder.buildFromLocalLogs([olderSeries, newerSeriesDone])
        XCTAssertNil(localReport.continueSeriesTitleId)

        // 8. #187 macOS bundle Info.plist & localized InfoPlist.strings carry Spotlight keywords while keeping display name "ottline"
        let hostBundle = Bundle.main
        XCTAssertEqual(hostBundle.object(forInfoDictionaryKey: "CoreSpotlightContinuation") as? Bool, true)
        XCTAssertEqual(hostBundle.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String, "ottline")
        for lang in ["ko", "en"] {
            let stringsUrl = hostBundle.url(forResource: "InfoPlist", withExtension: "strings", subdirectory: nil, localization: lang)
            XCTAssertNotNil(stringsUrl, "Expected \(lang).lproj/InfoPlist.strings in macOS app bundle")
            if let stringsUrl, let dict = NSDictionary(contentsOf: stringsUrl) as? [String: String] {
                XCTAssertEqual(dict["CFBundleDisplayName"], "ottline")
                XCTAssertTrue((dict["MDItemKeywords"] ?? "").contains("오티티라인"))
                XCTAssertTrue((dict["MDItemKeywords"] ?? "").contains("오티티 라인"))
                XCTAssertTrue((dict["kMDItemKeywords"] ?? "").contains("오티티라인"))
            }
        }
    }
}

// MARK: - Mac reinstall & device-change recovery (#237)

fileprivate final class MacRecoveryNullProtocol: URLProtocol {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func startLoading() {
        let resp = HTTPURLResponse(url: request.url!, statusCode: 200, httpVersion: nil, headerFields: ["Content-Type": "application/json"])!
        client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data("{}".utf8))
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}

fileprivate final class MacRecoveryMockProtocol: URLProtocol {
    struct Recorded {
        let method: String
        let path: String
        let headers: [String: String]
        let body: String
    }

    private static let lock = NSLock()
    private static var _recorded: [Recorded] = []
    private static var _pairDeviceId = "d-mac-new"
    private static var _pairUserId = "u-mac"
    private static var _offline = false
    private static var _revokedDeviceIds: Set<String> = []

    static func reset(pairUserId: String = "u-mac", pairDeviceId: String = "d-mac-new") {
        lock.withLock {
            _recorded = []
            _pairUserId = pairUserId
            _pairDeviceId = pairDeviceId
            _offline = false
            _revokedDeviceIds = []
        }
    }

    static var offline: Bool {
        get { lock.withLock { _offline } }
        set { lock.withLock { _offline = newValue } }
    }

    static var revokedDeviceIds: Set<String> {
        get { lock.withLock { _revokedDeviceIds } }
        set { lock.withLock { _revokedDeviceIds = newValue } }
    }

    static var recorded: [Recorded] { lock.withLock { _recorded } }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    private static func readBody(_ req: URLRequest) -> String {
        if let d = req.httpBody { return String(data: d, encoding: .utf8) ?? "" }
        guard let stream = req.httpBodyStream else { return "" }
        stream.open()
        defer { stream.close() }
        var data = Data()
        let buf = UnsafeMutablePointer<UInt8>.allocate(capacity: 1024)
        defer { buf.deallocate() }
        while stream.hasBytesAvailable {
            let n = stream.read(buf, maxLength: 1024)
            if n > 0 { data.append(buf, count: n) } else { break }
        }
        return String(data: data, encoding: .utf8) ?? ""
    }

    override func startLoading() {
        let url = request.url!
        let path = url.path
        let method = request.httpMethod ?? "GET"
        let headers = request.allHTTPHeaderFields ?? [:]
        let body = Self.readBody(request)
        Self.lock.withLock {
            Self._recorded.append(Recorded(method: method, path: path, headers: headers, body: body))
        }
        if Self.offline {
            client?.urlProtocol(self, didFailWithError: URLError(.notConnectedToInternet))
            return
        }
        var status = 200
        let payload: String
        if let did = headers["X-Device-Id"], Self.revokedDeviceIds.contains(did) {
            status = 401
            payload = "{\"code\":\"device_revoked\"}"
        } else {
            switch (method, path) {
            case ("POST", "/api/auth/pair"):
                let (uid, did) = Self.lock.withLock { (Self._pairUserId, Self._pairDeviceId) }
                payload = "{\"userId\":\"\(uid)\",\"deviceId\":\"\(did)\",\"pairingCode\":\"MACCODE1\"}"
            case ("POST", "/api/sync/push"):
                var accepted: [String] = []
                if let d = body.data(using: .utf8),
                   let obj = try? JSONSerialization.jsonObject(with: d) as? [String: Any],
                   let changes = obj["changes"] as? [String: Any],
                   let logs = changes["logs"] as? [[String: Any]] {
                    accepted = logs.compactMap { $0["id"] as? String }
                }
                let accJson = accepted.map { "\"\($0)\"" }.joined(separator: ",")
                payload = "{\"accepted\":[\(accJson)],\"rejected\":[],\"serverTime\":\"2026-12-08T12:00:00Z\"}"
            case ("GET", "/api/sync/pull"):
                payload = "{\"serverTime\":\"2026-12-08T12:00:00Z\",\"changes\":{\"titles\":[],\"logs\":[]}}"
            case ("GET", "/api/auth/profile"):
                let uid = Self.lock.withLock { Self._pairUserId }
                payload = "{\"userId\":\"\(uid)\",\"pairingCode\":\"MACCODE1\"}"
            case ("GET", "/api/auth/devices"):
                payload = "[]"
            default:
                payload = "{}"
            }
        }
        let resp = HTTPURLResponse(url: url, statusCode: status, httpVersion: nil, headerFields: ["Content-Type": "application/json"])!
        client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(payload.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

extension OttlineMacTests {
    private func launchMacInstall(
        vault: RecoveryVaultStore,
        suiteName: String? = nil,
        dbPath: String? = nil,
        hardwareId: String? = "mac-hw-1",
        protocolClass: AnyClass = MacRecoveryNullProtocol.self,
        seedDb: (OttlineDatabase) -> Void = { _ in },
        seed: (UserDefaults) -> Void = { _ in }
    ) -> (repo: OttlineRepository, prefs: AppPreferences, suite: String, dbPath: String, cleanUp: () -> Void) {
        let suite = suiteName ?? "ottline.mac.recovery.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        seed(defaults)
        let resolvedDbPath = dbPath ?? FileManager.default.temporaryDirectory.appendingPathComponent("mac_recovery_\(UUID().uuidString).db").path
        let db = OttlineDatabase(path: resolvedDbPath)
        macOpenDbsByPath[resolvedDbPath, default: []].append(db)
        seedDb(db)
        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.mac.recovery.\(suite)",
            vault: vault,
            hardwareIdProvider: { hardwareId }
        )
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [protocolClass]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))
        let repo = OttlineRepository(db: db, prefs: prefs, api: api)
        return (repo, prefs, suite, resolvedDbPath, { [weak self] in
            self?.macOpenDbsByPath[resolvedDbPath]?.forEach { $0.close() }
            self?.macOpenDbsByPath.removeValue(forKey: resolvedDbPath)
            defaults.removePersistentDomain(forName: suite)
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: resolvedDbPath + suffix)
            }
        })
    }

    func testMacReinstallRecoveryEvidenceAndVaultBoundaries() async throws {
        // 1. Pre-2.0.4 Mac transferred copy with lastSyncSince + records + history + outbox:
        //    cannot prove same Mac -> must NEVER reuse old deviceId, must preserve all local data,
        //    prompt once, and issue a brand-new deviceId on confirmation.
        MacRecoveryMockProtocol.reset(pairUserId: "u-mac", pairDeviceId: "d-mac-new")
        let migratedPre204Vault = InMemoryRecoveryVaultStore()
        let title = Title(id: "t-mac-1", provider: .tmdb, providerId: "tm-1", type: .movie, name: "맥 이전 테스트")
        let syncedLog = WatchLog(
            id: "log-mac-1",
            title: title,
            status: .done,
            note: "before migration",
            createdAt: "2026-12-01T00:00:00Z",
            watchedAt: "2026-12-01T00:00:00Z",
            updatedAt: "2026-12-01T00:00:00Z"
        )
        let pendingTitle = Title(id: "t-mac-pending", provider: .tmdb, providerId: "tm-2", type: .book, name: "미전송 책")
        let pendingLog = WatchLog(
            id: "log-mac-pending",
            title: pendingTitle,
            status: .inProgress,
            note: "unsent edit",
            createdAt: "2026-12-02T00:00:00Z",
            watchedAt: "2026-12-02T00:00:00Z",
            updatedAt: "2026-12-02T00:00:00Z"
        )
        let pendingPayload = try String(
            data: JSONEncoder().encode(SyncLogChange(
                id: pendingLog.id,
                op: "UPSERT",
                updatedAt: "2026-12-02T00:00:00Z",
                payload: SyncLogPayload(
                    titleId: pendingTitle.id,
                    status: pendingLog.status.rawValue,
                    note: pendingLog.note,
                    origin: pendingLog.origin.rawValue,
                    watchedAt: pendingLog.watchedAt
                )
            )),
            encoding: .utf8
        )!
        let seedTransferredRecords: (OttlineDatabase) -> Void = { db in
            db.upsertTitle(title, updatedAt: "2026-12-01T00:00:00Z")
            db.upsertWatchLog(syncedLog, updatedAt: "2026-12-01T00:00:00Z", syncStatus: "SYNCED")
            db.insertHistory(WatchLogHistoryItem(
                id: "hist-mac-1",
                logId: syncedLog.id,
                recordedAt: "2026-12-01T00:00:00Z",
                status: .done,
                note: "initial note",
                watchedAt: "2026-12-01T00:00:00Z"
            ))
            db.upsertTitle(pendingTitle, updatedAt: "2026-12-02T00:00:00Z")
            db.upsertWatchLog(pendingLog, updatedAt: "2026-12-02T00:00:00Z", syncStatus: "PENDING")
            _ = db.enqueueOutbox(entityType: "LOG", entityId: pendingLog.id, op: "UPSERT", payloadJson: pendingPayload, updatedAt: "2026-12-02T00:00:00Z")
        }
        // The destination keychain belongs to another account. Relaunch before accepting migration.
        let destinationVault = InMemoryRecoveryVaultStore(
            deviceLocal: DeviceLocalVaultPayload(userId: "u-other", deviceId: "d-other", pairingCode: "OTHERKEY"),
            accountCloud: AccountCloudVaultPayload(userId: "u-other", pairingCode: "OTHERKEY")
        )
        let firstLaunch = launchMacInstall(
            vault: destinationVault, protocolClass: MacRecoveryMockProtocol.self,
            seedDb: seedTransferredRecords
        ) { defaults in
            defaults.set("u-mac", forKey: "ottline.v2.user_id")
            defaults.set("d-mac-old", forKey: "ottline.v2.device_id")
        }
        defer { firstLaunch.cleanUp() }
        XCTAssertEqual(firstLaunch.repo.recoveryPrompt?.candidateUserId, "u-mac")
        let relaunched = launchMacInstall(
            vault: destinationVault, suiteName: firstLaunch.suite, dbPath: firstLaunch.dbPath,
            protocolClass: MacRecoveryMockProtocol.self
        )
        XCTAssertNil(relaunched.prefs.snapshot.userId)
        XCTAssertNil(relaunched.prefs.snapshot.deviceId)
        XCTAssertEqual(relaunched.repo.recoveryPrompt?.candidateUserId, "u-mac")
        XCTAssertTrue(relaunched.repo.recoveryPrompt?.canResolveCodeOnline == true)
        XCTAssertEqual(relaunched.prefs.snapshot.recoveryCandidateLookupDeviceId, "d-mac-old")
        XCTAssertEqual(relaunched.prefs.snapshot.outboxOwnerUserId, "u-mac")
        let syncBeforeChoice = await relaunched.repo.syncOutbox()
        XCTAssertFalse(syncBeforeChoice)
        XCTAssertTrue(MacRecoveryMockProtocol.recorded.isEmpty)
        XCTAssertEqual(relaunched.repo.logs.count, 2)
        XCTAssertEqual(relaunched.repo.db.getHistoryForLog(syncedLog.id).first?.id, "hist-mac-1")
        XCTAssertNotNil(relaunched.repo.db.getOutboxById("LOG:log-mac-pending"))
        XCTAssertEqual(destinationVault.storedDeviceLocal?.deviceId, "d-other")

        // Starting fresh must not revive the destination keychain either.
        relaunched.repo.startFreshFromRecoveryPrompt()
        let freshLaunch = launchMacInstall(
            vault: destinationVault, suiteName: firstLaunch.suite, dbPath: firstLaunch.dbPath,
            protocolClass: MacRecoveryMockProtocol.self
        )
        XCTAssertNil(freshLaunch.prefs.snapshot.userId)
        XCTAssertNil(freshLaunch.repo.recoveryPrompt)
        XCTAssertTrue(freshLaunch.repo.logs.isEmpty)
        XCTAssertEqual(destinationVault.storedAccountCloud?.userId, "u-other")

        let pre204 = launchMacInstall(
            vault: migratedPre204Vault,
            hardwareId: "mac-hw-new",
            protocolClass: MacRecoveryMockProtocol.self,
            seedDb: seedTransferredRecords,
            seed: { d in
                d.set("u-mac", forKey: "ottline.v2.user_id")
                d.set("d-mac-old", forKey: "ottline.v2.device_id")
                d.set("MACCODE1", forKey: "ottline.v2.pairing_code")
                d.set("2026-12-01T00:00:00Z", forKey: "ottline.v2.last_sync_since")
            }
        )
        defer { pre204.cleanUp() }
        XCTAssertNil(pre204.prefs.snapshot.userId)
        XCTAssertNil(pre204.prefs.snapshot.deviceId)
        XCTAssertNil(migratedPre204Vault.storedDeviceLocal)
        XCTAssertEqual(pre204.repo.logs.count, 2)
        XCTAssertEqual(pre204.repo.db.getHistoryForLog(syncedLog.id).count, 1)
        XCTAssertEqual(pre204.repo.outboxCount, 1)
        XCTAssertEqual(pre204.repo.recoveryPrompt?.source, .cloudNewDevice)
        XCTAssertEqual(pre204.repo.recoveryPrompt?.candidateUserId, "u-mac")
        XCTAssertTrue(pre204.repo.isBlockingAnonymousRegistration)
        XCTAssertTrue(MacRecoveryMockProtocol.recorded.allSatisfy { $0.headers["X-Device-Id"] != "d-mac-old" })

        // Confirming pairs with `{ code }` only, mints a brand-new deviceId, preserves records/history, and pushes outbox
        let confirmed = await pre204.repo.confirmRecoveryPrompt()
        XCTAssertTrue(confirmed)
        XCTAssertEqual(pre204.prefs.snapshot.userId, "u-mac")
        XCTAssertEqual(pre204.prefs.snapshot.deviceId, "d-mac-new")
        XCTAssertNotEqual(pre204.prefs.snapshot.deviceId, "d-mac-old")
        XCTAssertEqual(migratedPre204Vault.storedDeviceLocal?.deviceId, "d-mac-new")
        XCTAssertEqual(pre204.repo.logs.count, 2)
        XCTAssertEqual(pre204.repo.db.getHistoryForLog(syncedLog.id).count, 1)
        XCTAssertEqual(pre204.repo.outboxCount, 0)
        XCTAssertTrue(MacRecoveryMockProtocol.recorded.allSatisfy { $0.headers["X-Device-Id"] != "d-mac-old" })
        let pairReq = try XCTUnwrap(MacRecoveryMockProtocol.recorded.first { $0.path == "/api/auth/pair" })
        XCTAssertFalse(pairReq.body.contains("oldUserId"))
        XCTAssertNil(pairReq.headers["X-Device-Id"])
        let pushReq = try XCTUnwrap(MacRecoveryMockProtocol.recorded.first { $0.path == "/api/sync/push" })
        XCTAssertEqual(pushReq.headers["X-Device-Id"], "d-mac-new")

        // 1b. Same-Mac deviceId update + keychain write failure -> relaunch preserves records, history & outbox and retries write
        migratedPre204Vault.simulateDeviceLocalWriteFailure = true
        pre204.prefs.saveAuth(userId: "u-mac", deviceId: "d-mac-rotated", pairingCode: "MACCODE1")
        XCTAssertEqual(migratedPre204Vault.storedDeviceLocal?.deviceId, "d-mac-new")
        XCTAssertTrue(pre204.prefs.snapshot.vaultDeviceLocalPendingWrite)
        migratedPre204Vault.simulateDeviceLocalWriteFailure = false
        let relaunchedSameMac = launchMacInstall(
            vault: migratedPre204Vault,
            suiteName: pre204.suite,
            dbPath: pre204.dbPath,
            hardwareId: "mac-hw-new",
            protocolClass: MacRecoveryMockProtocol.self
        )
        XCTAssertEqual(relaunchedSameMac.prefs.snapshot.deviceId, "d-mac-rotated")
        XCTAssertEqual(migratedPre204Vault.storedDeviceLocal?.deviceId, "d-mac-rotated")
        XCTAssertEqual(relaunchedSameMac.repo.logs.count, 2)
        XCTAssertEqual(relaunchedSameMac.repo.db.getHistoryForLog(syncedLog.id).count, 1)

        // 1c. Pre-2.0.4 Mac with valid session, NO pairingCode (e.g. legacy browser handoff),
        //     NO account_cloud vault, and unsent local outbox: offline launch -> online confirm ->
        //     salvages pairingCode once via /api/auth/profile -> mints brand-new deviceId via /api/auth/pair ->
        //     backfills device_local + account_cloud and pushes unsent outbox under the new deviceId.
        MacRecoveryMockProtocol.reset(pairUserId: "u-mac", pairDeviceId: "d-mac-fresh-2")
        MacRecoveryMockProtocol.offline = true
        let noCodeVault = InMemoryRecoveryVaultStore()
        let noCodeInstall = launchMacInstall(
            vault: noCodeVault,
            hardwareId: "mac-hw-nocode",
            protocolClass: MacRecoveryMockProtocol.self,
            seedDb: { db in
                db.upsertTitle(title, updatedAt: "2026-12-01T00:00:00Z")
                db.upsertWatchLog(syncedLog, updatedAt: "2026-12-01T00:00:00Z", syncStatus: "SYNCED")
                db.insertHistory(WatchLogHistoryItem(
                    id: "hist-mac-nocode-1",
                    logId: syncedLog.id,
                    recordedAt: "2026-12-01T00:00:00Z",
                    status: .done,
                    note: "initial note",
                    watchedAt: "2026-12-01T00:00:00Z"
                ))
                db.upsertTitle(pendingTitle, updatedAt: "2026-12-02T00:00:00Z")
                db.upsertWatchLog(pendingLog, updatedAt: "2026-12-02T00:00:00Z", syncStatus: "PENDING")
                _ = db.enqueueOutbox(entityType: "LOG", entityId: pendingLog.id, op: "UPSERT", payloadJson: pendingPayload, updatedAt: "2026-12-02T00:00:00Z")
            },
            seed: { d in
                d.set("u-mac", forKey: "ottline.v2.user_id")
                d.set("d-mac-nocode", forKey: "ottline.v2.device_id")
                d.set("2026-12-01T00:00:00Z", forKey: "ottline.v2.last_sync_since")
            }
        )
        defer { noCodeInstall.cleanUp() }
        XCTAssertNil(noCodeInstall.prefs.snapshot.userId)
        XCTAssertNil(noCodeInstall.prefs.snapshot.deviceId)
        XCTAssertNil(noCodeVault.storedDeviceLocal)
        XCTAssertNil(noCodeVault.storedAccountCloud)
        XCTAssertEqual(noCodeInstall.repo.logs.count, 2)
        XCTAssertEqual(noCodeInstall.repo.db.getHistoryForLog(syncedLog.id).count, 1)
        XCTAssertEqual(noCodeInstall.repo.outboxCount, 1)
        XCTAssertEqual(noCodeInstall.repo.recoveryPrompt?.source, .cloudNewDevice)
        XCTAssertEqual(noCodeInstall.repo.recoveryPrompt?.candidateUserId, "u-mac")
        XCTAssertNil(noCodeInstall.repo.recoveryPrompt?.pairingCode)
        XCTAssertEqual(noCodeInstall.repo.recoveryPrompt?.canResolveCodeOnline, true)
        XCTAssertTrue(MacRecoveryMockProtocol.recorded.isEmpty)

        // Confirming while offline keeps the lookup candidate, local records, history, and outbox intact
        let offlineConfirm = await noCodeInstall.repo.confirmRecoveryPrompt()
        XCTAssertFalse(offlineConfirm)
        XCTAssertEqual(noCodeInstall.repo.recoveryPrompt?.errorKind, .network)
        XCTAssertEqual(noCodeInstall.repo.recoveryPrompt?.canResolveCodeOnline, true)
        XCTAssertEqual(noCodeInstall.prefs.snapshot.recoveryCandidateLookupDeviceId, "d-mac-nocode")
        XCTAssertEqual(noCodeInstall.repo.outboxCount, 1)

        // Relaunching after coming back online resolves the code once, mints a fresh deviceId, and syncs outbox
        MacRecoveryMockProtocol.reset(pairUserId: "u-mac", pairDeviceId: "d-mac-fresh-2")
        let relaunchedNoCode = launchMacInstall(
            vault: noCodeVault,
            suiteName: noCodeInstall.suite,
            dbPath: noCodeInstall.dbPath,
            hardwareId: "mac-hw-nocode",
            protocolClass: MacRecoveryMockProtocol.self
        )
        XCTAssertEqual(relaunchedNoCode.repo.recoveryPrompt?.source, .cloudNewDevice)
        XCTAssertEqual(relaunchedNoCode.repo.recoveryPrompt?.canResolveCodeOnline, true)
        XCTAssertTrue(MacRecoveryMockProtocol.recorded.isEmpty)
        let onlineConfirm = await relaunchedNoCode.repo.confirmRecoveryPrompt()
        XCTAssertTrue(onlineConfirm)
        XCTAssertNil(relaunchedNoCode.repo.recoveryPrompt)
        XCTAssertEqual(relaunchedNoCode.prefs.snapshot.userId, "u-mac")
        XCTAssertEqual(relaunchedNoCode.prefs.snapshot.deviceId, "d-mac-fresh-2")
        XCTAssertNotEqual(relaunchedNoCode.prefs.snapshot.deviceId, "d-mac-nocode")
        XCTAssertEqual(relaunchedNoCode.prefs.snapshot.pairingCode, "MACCODE1")
        XCTAssertNil(relaunchedNoCode.prefs.snapshot.recoveryCandidateLookupDeviceId)
        XCTAssertEqual(noCodeVault.storedDeviceLocal?.deviceId, "d-mac-fresh-2")
        XCTAssertEqual(noCodeVault.storedDeviceLocal?.pairingCode, "MACCODE1")
        XCTAssertEqual(noCodeVault.storedAccountCloud?.pairingCode, "MACCODE1")
        XCTAssertEqual(relaunchedNoCode.repo.logs.count, 2)
        XCTAssertEqual(relaunchedNoCode.repo.db.getHistoryForLog(syncedLog.id).count, 1)
        XCTAssertEqual(relaunchedNoCode.repo.outboxCount, 0)
        let noCodePair = try XCTUnwrap(MacRecoveryMockProtocol.recorded.first { $0.path == "/api/auth/pair" })
        XCTAssertFalse(noCodePair.body.contains("oldUserId"))
        XCTAssertNil(noCodePair.headers["X-Device-Id"])
        let noCodePush = try XCTUnwrap(MacRecoveryMockProtocol.recorded.first { $0.path == "/api/sync/push" })
        XCTAssertEqual(noCodePush.headers["X-Device-Id"], "d-mac-fresh-2")
        XCTAssertTrue(
            MacRecoveryMockProtocol.recorded
                .filter { $0.path == "/api/sync/push" || $0.path == "/api/sync/pull" }
                .allSatisfy { $0.headers["X-Device-Id"] == "d-mac-fresh-2" }
        )

        // 1d. Revoked legacy no-code Mac session falls back to manual code entry while preserving local records & outbox
        MacRecoveryMockProtocol.reset(pairUserId: "u-mac", pairDeviceId: "d-mac-unused")
        MacRecoveryMockProtocol.revokedDeviceIds = ["d-mac-revoked-nocode"]
        let revokedNoCodeVault = InMemoryRecoveryVaultStore()
        let revokedNoCode = launchMacInstall(
            vault: revokedNoCodeVault,
            hardwareId: "mac-hw-revoked",
            protocolClass: MacRecoveryMockProtocol.self,
            seedDb: { db in
                db.upsertTitle(pendingTitle, updatedAt: "2026-12-02T00:00:00Z")
                db.upsertWatchLog(pendingLog, updatedAt: "2026-12-02T00:00:00Z", syncStatus: "PENDING")
                _ = db.enqueueOutbox(entityType: "LOG", entityId: pendingLog.id, op: "UPSERT", payloadJson: pendingPayload, updatedAt: "2026-12-02T00:00:00Z")
            },
            seed: { d in
                d.set("u-mac", forKey: "ottline.v2.user_id")
                d.set("d-mac-revoked-nocode", forKey: "ottline.v2.device_id")
            }
        )
        defer { revokedNoCode.cleanUp() }
        XCTAssertEqual(revokedNoCode.repo.recoveryPrompt?.canResolveCodeOnline, true)
        let revokedConfirm = await revokedNoCode.repo.confirmRecoveryPrompt()
        XCTAssertFalse(revokedConfirm)
        XCTAssertEqual(revokedNoCode.repo.recoveryPrompt?.errorKind, .invalidCode)
        XCTAssertEqual(revokedNoCode.repo.recoveryPrompt?.canResolveCodeOnline, false)
        XCTAssertNil(revokedNoCode.prefs.snapshot.recoveryCandidateLookupDeviceId)
        XCTAssertEqual(revokedNoCode.repo.logs.count, 1)
        XCTAssertEqual(revokedNoCode.repo.outboxCount, 1)

        // 2. After 2.0.4 the vault is required: settings copied to another Mac are quarantined, never reused
        let otherMacVault = InMemoryRecoveryVaultStore()
        let migrated = launchMacInstall(vault: otherMacVault) { d in
            d.set("u-mac", forKey: "ottline.v2.user_id")
            d.set("d-mac", forKey: "ottline.v2.device_id")
            d.set("MACCODE1", forKey: "ottline.v2.pairing_code")
            d.set(true, forKey: "ottline.v2.vault_backfill_completed_v1")
        }
        defer { migrated.cleanUp() }
        XCTAssertNil(migrated.prefs.snapshot.userId)
        XCTAssertNil(migrated.prefs.snapshot.deviceId)
        XCTAssertEqual(migrated.repo.recoveryPrompt?.source, .cloudNewDevice)
        XCTAssertEqual(migrated.repo.recoveryPrompt?.candidateUserId, "u-mac")
        XCTAssertTrue(migrated.repo.isBlockingAnonymousRegistration)

        // 3. Container wiped and app reinstalled on the same Mac: silent restore + full pull pending
        let sameMacVault = InMemoryRecoveryVaultStore(
            deviceLocal: DeviceLocalVaultPayload(userId: "u-mac", deviceId: "d-mac", pairingCode: "MACCODE1")
        )
        let reinstalled = launchMacInstall(vault: sameMacVault)
        defer { reinstalled.cleanUp() }
        XCTAssertEqual(reinstalled.prefs.snapshot.userId, "u-mac")
        XCTAssertEqual(reinstalled.prefs.snapshot.deviceId, "d-mac")
        XCTAssertTrue(reinstalled.prefs.snapshot.pendingFullPull)
        XCTAssertNil(reinstalled.repo.recoveryPrompt)

        // 3b. Deferred vault read while writable on Mac with copied session never writes vault, stamps hardwareId, or syncs old deviceId
        MacRecoveryMockProtocol.reset(pairUserId: "u-mac-copied", pairDeviceId: "d-mac-new-after-defer")
        let deferredMacVault = InMemoryRecoveryVaultStore()
        deferredMacVault.deviceLocalOverride = .temporarilyUnreadable(-25308)
        let deferredMac = launchMacInstall(
            vault: deferredMacVault,
            hardwareId: "mac-hw-dest",
            protocolClass: MacRecoveryMockProtocol.self,
            seedDb: { db in
                db.upsertTitle(title, updatedAt: "2026-12-01T00:00:00Z")
                db.upsertWatchLog(syncedLog, updatedAt: "2026-12-01T00:00:00Z", syncStatus: "SYNCED")
                db.upsertTitle(pendingTitle, updatedAt: "2026-12-02T00:00:00Z")
                db.upsertWatchLog(pendingLog, updatedAt: "2026-12-02T00:00:00Z", syncStatus: "PENDING")
                _ = db.enqueueOutbox(entityType: "LOG", entityId: pendingLog.id, op: "UPSERT", payloadJson: pendingPayload, updatedAt: "2026-12-02T00:00:00Z")
            },
            seed: { d in
                d.set("u-mac-copied", forKey: "ottline.v2.user_id")
                d.set("d-mac-copied", forKey: "ottline.v2.device_id")
                d.set("MACCODE1", forKey: "ottline.v2.pairing_code")
                d.set(true, forKey: "ottline.v2.vault_device_local_pending_v1")
                d.set(false, forKey: "ottline.v2.vault_backfill_completed_v1")
            }
        )
        defer { deferredMac.cleanUp() }
        XCTAssertTrue(deferredMac.prefs.snapshot.vaultReadDeferred)
        deferredMac.prefs.retryPendingVaultOperationsIfNeeded()
        let deferredSync1 = await deferredMac.repo.syncOutbox()
        XCTAssertFalse(deferredSync1)
        await deferredMac.repo.refreshRecoveryHealthIfNeeded()
        XCTAssertEqual(deferredMacVault.deviceLocalWriteCount, 0)
        XCTAssertNil(deferredMacVault.storedDeviceLocal)
        XCTAssertNil(deferredMac.prefs.snapshot.boundHardwareId)
        XCTAssertEqual(deferredMac.repo.logs.count, 2)
        XCTAssertEqual(deferredMac.repo.outboxCount, 1)
        XCTAssertTrue(MacRecoveryMockProtocol.recorded.allSatisfy { $0.headers["X-Device-Id"] != "d-mac-copied" })

        // When reading recovers, the copied session is quarantined (never synced under d-mac-copied)
        deferredMacVault.deviceLocalOverride = nil
        let deferredSync2 = await deferredMac.repo.syncOutbox()
        XCTAssertFalse(deferredSync2)
        XCTAssertFalse(deferredMac.prefs.snapshot.vaultReadDeferred)
        XCTAssertNil(deferredMac.prefs.snapshot.userId)
        XCTAssertNil(deferredMac.prefs.snapshot.deviceId)
        XCTAssertEqual(deferredMacVault.deviceLocalWriteCount, 0)
        XCTAssertNil(deferredMacVault.storedDeviceLocal)
        XCTAssertEqual(deferredMac.repo.logs.count, 2)
        XCTAssertEqual(deferredMac.repo.outboxCount, 1)
        XCTAssertEqual(deferredMac.repo.recoveryPrompt?.source, .cloudNewDevice)
        XCTAssertEqual(deferredMac.repo.recoveryPrompt?.candidateUserId, "u-mac-copied")
        XCTAssertTrue(MacRecoveryMockProtocol.recorded.allSatisfy { $0.headers["X-Device-Id"] != "d-mac-copied" })

        // 4. Unsigned builds without keychain access keep the existing local-only behavior
        let unavailable = launchMacInstall(vault: InMemoryRecoveryVaultStore(isAvailable: false)) { d in
            d.set("u-local", forKey: "ottline.v2.user_id")
            d.set("d-local", forKey: "ottline.v2.device_id")
        }
        defer { unavailable.cleanUp() }
        XCTAssertEqual(unavailable.prefs.snapshot.userId, "u-local")
        XCTAssertTrue(unavailable.repo.isVaultUnavailable)
        XCTAssertNil(unavailable.repo.recoveryPrompt)
    }

    @MainActor
    func testMacCopyAlignmentAndRecoveryCardRendering() {
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .book, locale: "ko"), "나도 읽었어요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .book, locale: "en"), "Read it too")
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .movie, locale: "ko"), "나도 봤어요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .movie, locale: "en"), "Watched it too")
        XCTAssertEqual(OttlineStrings.reactionLabel(.save, titleType: .book, locale: "ko"), "저장해둘래요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.save, titleType: .book, locale: "en"), "Save for later")

        for locale in ["ko", "en"] {
            let img = MacImageExportHelper.renderRecoveryCardImage(pairingCode: "TESTCODE", nickname: "MacTester", locale: locale)
            XCTAssertEqual(Int(img.size.width), 520)
            XCTAssertEqual(Int(img.size.height), 300)
            let tiff = img.tiffRepresentation
            let rep = tiff.flatMap { NSBitmapImageRep(data: $0) }
            let png = rep?.representation(using: .png, properties: [:])
            XCTAssertGreaterThan(png?.count ?? 0, 1000)
        }
    }

    @MainActor
    func testMacFeelingBoundariesClearSyncAnd11ColumnCsv() async throws {
        // 1. Unified 4.5 / 3.0 read boundaries + fallback share card rendering
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 4.5, isBook: false, locale: "ko")?.label, "최고예요")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 4.49, isBook: false, locale: "ko")?.label, "볼만해요")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 3.0, isBook: true, locale: "en")?.label, "Not bad")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 2.99, isBook: true, locale: "en")?.label, "Disappointing")
        XCTAssertNil(RecordFeelings.resolveFeeling(rating: 0.0, isBook: false, locale: "ko"))
        XCTAssertNil(RecordFeelings.resolveFeeling(rating: 5.01, isBook: false, locale: "ko"))

        let macLog = WatchLog(
            id: "mac-feel-1",
            title: Title(id: "t-mac-feel", provider: .tmdb, providerId: "tm-f", type: .movie, name: "=Mac Formula", year: 2025),
            status: .done,
            rating: 4.5,
            note: "+good movie",
            ott: "Netflix",
            watchedAt: "2026-12-09T12:00:00Z",
            place: .theater,
            occasion: .friend
        )
        let cardImg = MacImageExportHelper.renderFallbackShareCard(log: macLog, ratioKey: "4:5", locale: "ko")
        XCTAssertEqual(Int(cardImg.size.width), 1080)
        XCTAssertEqual(Int(cardImg.size.height), 1350)

        // 2. KO/EN 11-column CSV export contract on Mac
        let koCsv = CsvExporter.buildCsv([macLog], locale: "ko")
        XCTAssertTrue(koCsv.hasPrefix("\u{FEFF}제목,유형,연도,상태,평점,플랫폼,장소,상황,메모,기록일,느낌\r\n"))
        XCTAssertTrue(koCsv.contains("'=Mac Formula,영화,2025,봤어요,4.5,Netflix,극장,친구,'+good movie,2026-12-09,최고예요"))

        let enCsv = CsvExporter.buildCsv([macLog], locale: "en")
        XCTAssertTrue(enCsv.hasPrefix("\u{FEFF}Title,Type,Year,Status,Rating,Platform,Place,Occasion,Note,Date,Feeling\r\n"))
        XCTAssertTrue(enCsv.contains("'=Mac Formula,Movie,2025,Watched,4.5,Netflix,Theater,Friends,'+good movie,2026-12-09,Excellent"))

        // 3. Offline clearRating + follow-up `.preserveExisting` edit + quick-done preservation
        MacRecoveryMockProtocol.reset(pairUserId: "u-mac-feel", pairDeviceId: "d-mac-feel")
        MacRecoveryMockProtocol.offline = true
        let vault = InMemoryRecoveryVaultStore(
            deviceLocal: DeviceLocalVaultPayload(userId: "u-mac-feel", deviceId: "d-mac-feel", pairingCode: "MACCODE1")
        )
        let install = launchMacInstall(vault: vault, protocolClass: MacRecoveryMockProtocol.self)
        defer { install.cleanUp() }

        _ = await install.repo.saveLogForTitle(
            candidateTitle: macLog.title,
            draft: LogDraft(status: .done, rating: 4.5, note: "seeded 4.5", watchedAt: "2026-12-09T12:00:00Z", ratingIntent: .explicit),
            existingLogId: macLog.id
        )
        // Simulate quick menu-bar Done action with `.preserveExisting`: keeps raw 4.5 untouched
        _ = await install.repo.saveLogForTitle(
            candidateTitle: macLog.title,
            draft: LogDraft(status: .done, rating: 4.5, note: "quick done", watchedAt: "2026-12-09T12:00:00Z", ratingIntent: .preserveExisting),
            existingLogId: macLog.id
        )
        XCTAssertEqual(install.repo.db.getWatchLogById(macLog.id)?.log.rating, 4.5)

        // Offline explicit clear + follow-up `.preserveExisting` note edit keeps `clearRating: true`
        _ = await install.repo.saveLogForTitle(
            candidateTitle: macLog.title,
            draft: LogDraft(status: .done, rating: nil, note: "cleared", watchedAt: "2026-12-09T12:00:00Z", ratingIntent: .explicit),
            existingLogId: macLog.id
        )
        _ = await install.repo.saveLogForTitle(
            candidateTitle: macLog.title,
            draft: LogDraft(status: .done, rating: nil, note: "follow-up note", watchedAt: "2026-12-09T12:00:00Z", ratingIntent: .preserveExisting),
            existingLogId: macLog.id
        )
        let outboxRow = try XCTUnwrap(install.repo.db.getOutboxById("LOG:\(macLog.id)"))
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(outboxRow.payloadJson.utf8)) as? [String: Any])
        let payload = try XCTUnwrap(json["payload"] as? [String: Any])
        XCTAssertNil(payload["rating"])
        XCTAssertEqual(payload["clearRating"] as? Bool, true)

        try? await Task.sleep(nanoseconds: 250_000_000)
        MacRecoveryMockProtocol.offline = false
        let synced = await install.repo.syncOutbox()
        XCTAssertTrue(synced)
        let push = try XCTUnwrap(MacRecoveryMockProtocol.recorded.last { $0.path == "/api/sync/push" })
        XCTAssertTrue(push.body.contains(#""clearRating":true"#))
        XCTAssertFalse(push.body.contains(#""rating":"#))
    }
}
