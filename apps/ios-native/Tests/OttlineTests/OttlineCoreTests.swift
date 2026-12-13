import XCTest
import SQLite3
@testable import OttlineCore
@testable import OttlineApp

private let TEST_SQLITE_TRANSIENT = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

final class OttlineCoreTests: XCTestCase {

    // MARK: - 1. 3-Level Feeling System (`RecordFeelings`)

    func testRecordFeelingsMapping() {
        // Unified read display boundary (#263): exact 4.5 and 3.0 in 0.0 < r <= 5.0
        XCTAssertNil(RecordFeelings.ratingToFeelingValue(nil))
        XCTAssertNil(RecordFeelings.ratingToFeelingValue(.nan))
        XCTAssertNil(RecordFeelings.ratingToFeelingValue(.infinity))
        XCTAssertNil(RecordFeelings.ratingToFeelingValue(-.infinity))
        XCTAssertNil(RecordFeelings.ratingToFeelingValue(-1.0))
        XCTAssertNil(RecordFeelings.ratingToFeelingValue(0.0))
        XCTAssertNil(RecordFeelings.ratingToFeelingValue(5.01))
        XCTAssertNil(RecordFeelings.ratingToFeelingValue(6.0))

        for lower in [0.1, 0.5, 1.0, 1.5, 2.0, 2.5, 2.9, 2.99] {
            XCTAssertEqual(RecordFeelings.ratingToFeelingValue(lower), 1, "Expected 1 for \(lower)")
        }
        for mid in [3.0, 3.5, 4.0, 4.4, 4.49] {
            XCTAssertEqual(RecordFeelings.ratingToFeelingValue(mid), 2, "Expected 2 for \(mid)")
        }
        for top in [4.5, 4.8, 5.0] {
            XCTAssertEqual(RecordFeelings.ratingToFeelingValue(top), 3, "Expected 3 for \(top)")
        }

        // Write scores standardized to 5.0 / 3.0 / 1.0
        XCTAssertEqual(RecordFeelings.options(isBook: false, locale: "ko").map(\.score), [5.0, 3.0, 1.0])
        XCTAssertEqual(RecordFeelings.options(isBook: true, locale: "en").map(\.score), [5.0, 3.0, 1.0])

        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 4.5, isBook: false, locale: "ko")?.label, "최고예요")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 4.5, isBook: false, locale: "en")?.label, "Excellent")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 4.5, isBook: true, locale: "ko")?.label, "인생책")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 4.5, isBook: true, locale: "en")?.label, "Life-changing")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 4.49, isBook: false, locale: "ko")?.label, "볼만해요")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 4.49, isBook: true, locale: "en")?.label, "Not bad")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 3.0, isBook: true, locale: "ko")?.label, "무난해요")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 2.99, isBook: false, locale: "ko")?.label, "아쉬워요")
        XCTAssertEqual(RecordFeelings.resolveFeeling(rating: 1.5, isBook: true, locale: "en")?.label, "Disappointing")
        XCTAssertNil(RecordFeelings.resolveFeeling(rating: 0.0, isBook: false, locale: "ko"))
        XCTAssertNil(RecordFeelings.resolveFeeling(rating: 5.01, isBook: true, locale: "en"))
    }

    // MARK: - 2. KST Date & Month Formatting (`RecordDate`)

    func testRecordDateFormattingAndResolution() {
        let iso = "2026-08-18T14:30:00Z"
        XCTAssertEqual(RecordDate.monthKey(iso), "2026-08")
        XCTAssertEqual(RecordDate.formatMonthLabel("2026-08", locale: "ko"), "2026년 8월")
        XCTAssertEqual(RecordDate.formatMonthShortPart("2026-08", locale: "en"), "Aug")

        // Preserves existing timestamp when date string matches
        let resolvedSame = RecordDate.resolveWatchedAt(RecordDate.recordDateInput(iso), existingIso: iso)
        XCTAssertEqual(resolvedSame, iso)

        // Produces valid ISO when date changes
        let resolvedNew = RecordDate.resolveWatchedAt("2026-09-01", existingIso: iso)
        XCTAssertTrue(resolvedNew.hasPrefix("2026-09-01"))
    }

    // MARK: - 3. KDC Bookshelf Builder (`000`..`900` ordering & ISBN-13 deduplication)

    func testBookshelfBuilderNumericOrderingAndIsbnDeduplication() {
        let book800a = Title(id: "b1", provider: .kakao, providerId: "9788936434120", type: .book, name: "채식주의자", isbn13: "9788936434120")
        let book800b = Title(id: "b2", provider: .google, providerId: "vol2", type: .book, name: "채식주의자 (개정판)", isbn13: "8936434128 9788936434120")
        let book100 = Title(id: "b3", provider: .kakao, providerId: "9788937480010", type: .book, name: "차라투스트라는 이렇게 말했다", isbn13: "9788937480010")
        let bookUnclassified = Title(id: "b4", provider: .local, type: .book, name: "독립출판 에세이")

        let logs = [
            WatchLog(id: "l1", title: book800a, status: .done, watchedAt: "2026-08-10T10:00:00Z"),
            WatchLog(id: "l2", title: book800b, status: .done, watchedAt: "2026-08-12T10:00:00Z"),
            WatchLog(id: "l3", title: book100, status: .inProgress, watchedAt: "2026-08-11T10:00:00Z"),
            WatchLog(id: "l4", title: bookUnclassified, status: .wishlist, watchedAt: "2026-08-09T10:00:00Z")
        ]

        let classifications: [String: BookClassificationItemDto] = [
            "9788936434120": BookClassificationItemDto(isbn13: "9788936434120", status: "RESOLVED", kdcCode: "813.7", kdcMajor: 8),
            "9788937480010": BookClassificationItemDto(isbn13: "9788937480010", status: "RESOLVED", kdcCode: "165", kdcMajor: 1)
        ]

        let sections = BookshelfBuilder.buildBookshelf(logs: logs, classificationsByIsbn: classifications)
        XCTAssertEqual(sections.map(\.codeLabel), ["100", "800", "..."])
        XCTAssertEqual(sections[1].books.count, 1)
        XCTAssertEqual(sections[1].books[0].logCount, 2)
        XCTAssertEqual(sections[1].books[0].representativeLog.id, "l2")
    }

    // MARK: - 4. ShareIntentParser & CsvExporter

    func testShareIntentParserAndCsvExporter() {
        let parsed = ShareIntentParser.parse(
            sharedText: "넷플릭스에서 「더 베어」 같이 봐요! https://www.netflix.com/title/81605827"
        )
        XCTAssertEqual(parsed.query, "더 베어")
        XCTAssertEqual(parsed.suggestedPlatform, "Netflix")

        let log = WatchLog(
            id: "csv1",
            title: Title(id: "t1", type: .movie, name: "듄, 파트 2"),
            status: .done,
            rating: 5.0,
            note: "극장 사운드가 \"압도적\"이었어요",
            watchedAt: "2026-08-18T12:00:00Z"
        )
        let csvKo = CsvExporter.buildCsv([log], locale: "ko")
        XCTAssertTrue(csvKo.hasPrefix("\u{FEFF}제목,유형,연도,상태,평점,플랫폼,장소,상황,메모,기록일,느낌"))
        XCTAssertTrue(csvKo.contains("\"듄, 파트 2\""))
        XCTAssertTrue(csvKo.contains("\"극장 사운드가 \"\"압도적\"\"이었어요\""))
        XCTAssertTrue(csvKo.contains(",5,,,,\"극장 사운드가 \"\"압도적\"\"이었어요\",2026-08-18,최고예요"))

        let csvEn = CsvExporter.buildCsv([log], locale: "en")
        XCTAssertTrue(csvEn.hasPrefix("\u{FEFF}Title,Type,Year,Status,Rating,Platform,Place,Occasion,Note,Date,Feeling"))
        XCTAssertTrue(csvEn.contains(",5,,,,\"극장 사운드가 \"\"압도적\"\"이었어요\",2026-08-18,Excellent"))
    }

    // MARK: - 5. OttlineDatabase & Monotonic Outbox Revision Check

    func testDatabaseMonotonicOutboxRevisionPreventsRaceLoss() {
        let tempPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("test_db_\(UUID().uuidString).db").path
        let db = OttlineDatabase(path: tempPath)
        defer {
            db.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: tempPath + suffix)
            }
        }
        let rev1 = db.enqueueOutbox(entityType: "LOG", entityId: "log-1", op: "UPSERT", payloadJson: "{\"v\":1}")
        let rev2 = db.enqueueOutbox(entityType: "LOG", entityId: "log-1", op: "UPSERT", payloadJson: "{\"v\":2}")
        XCTAssertGreaterThan(rev2, rev1)

        // Attempting to delete with stale rev1 must not remove the newer rev2 row
        let deletedStale = db.deleteOutboxIfRevisionMatches(id: "LOG:log-1", revision: rev1)
        XCTAssertEqual(deletedStale, 0)
        XCTAssertEqual(db.outboxCount(), 1)

        // Deleting with matching rev2 succeeds
        let deletedCurrent = db.deleteOutboxIfRevisionMatches(id: "LOG:log-1", revision: rev2)
        XCTAssertEqual(deletedCurrent, 1)
        XCTAssertEqual(db.outboxCount(), 0)
    }

    // MARK: - 6. Seamless Legacy v1 (Expo Keychain + SQLite) -> v2 Migration

    func testLegacyIosMigratorPreservesAuthLogsHistoryAndOutbox() throws {
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("legacy_mig_\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let legacyDbPath = tempDir.appendingPathComponent("ottline-native.db").path
        let v2DbPath = tempDir.appendingPathComponent("ottline_v2.db").path

        // Build a real legacy v1 SQLite database matching `archive/ios-expo/lib/localDb.ts`
        var legacyConn: OpaquePointer?
        XCTAssertEqual(sqlite3_open(legacyDbPath, &legacyConn), SQLITE_OK)
        let setupSql = """
        CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
        CREATE TABLE titles (
            id TEXT PRIMARY KEY NOT NULL,
            provider TEXT NOT NULL,
            provider_id TEXT NOT NULL,
            type TEXT NOT NULL,
            name TEXT NOT NULL,
            updated_at TEXT NOT NULL,
            deleted_at TEXT,
            json TEXT NOT NULL
        );
        CREATE TABLE logs (
            id TEXT PRIMARY KEY NOT NULL,
            title_id TEXT NOT NULL,
            title_json TEXT NOT NULL,
            status TEXT NOT NULL,
            rating REAL,
            note TEXT,
            spoiler INTEGER NOT NULL,
            ott TEXT,
            season_number INTEGER,
            episode_number INTEGER,
            season_poster_url TEXT,
            season_year INTEGER,
            origin TEXT NOT NULL,
            watched_at TEXT NOT NULL,
            place TEXT,
            occasion TEXT,
            created_at TEXT NOT NULL,
            updated_at TEXT NOT NULL,
            deleted_at TEXT,
            sync_status TEXT NOT NULL
        );
        CREATE TABLE outbox (
            id TEXT PRIMARY KEY NOT NULL,
            log_id TEXT NOT NULL,
            payload_json TEXT NOT NULL,
            created_at TEXT NOT NULL,
            attempts INTEGER NOT NULL DEFAULT 0,
            last_error TEXT
        );
        CREATE TABLE history (
            id TEXT PRIMARY KEY NOT NULL,
            log_id TEXT NOT NULL,
            recorded_at TEXT NOT NULL,
            status TEXT NOT NULL,
            rating REAL,
            note TEXT,
            spoiler INTEGER NOT NULL,
            ott TEXT,
            season_number INTEGER,
            episode_number INTEGER,
            season_poster_url TEXT,
            season_year INTEGER,
            origin TEXT NOT NULL,
            watched_at TEXT NOT NULL,
            place TEXT,
            occasion TEXT
        );
        INSERT INTO settings(key, value) VALUES ('lastSyncAt', '2026-08-01T00:00:00Z');
        INSERT INTO settings(key, value) VALUES ('iosRecapNotifications.enabled', '1');
        INSERT INTO titles(id, provider, provider_id, type, name, updated_at, deleted_at, json)
        VALUES ('title-100', 'TMDB', '1399', 'series', '더 베어', '2026-08-15T10:00:00Z', NULL,
                '{"id":"title-100","provider":"TMDB","providerId":"1399","type":"series","name":"더 베어","year":2022}');
        INSERT INTO logs(id, title_id, title_json, status, rating, note, spoiler, ott, season_number, episode_number, season_poster_url, season_year, origin, watched_at, place, occasion, created_at, updated_at, deleted_at, sync_status)
        VALUES ('log-200', 'title-100', '{"id":"title-100","provider":"TMDB","providerId":"1399","type":"series","name":"더 베어"}',
                'DONE', 4.5, '주방의 열기가 대단했어요', 0, 'Disney+', 2, 10, NULL, 2023, 'LOG',
                '2026-08-15T10:00:00Z', 'HOME', 'ALONE', '2026-08-15T10:00:00Z', '2026-08-15T10:00:00Z', NULL, 'PENDING');
        INSERT INTO history(id, log_id, recorded_at, status, rating, note, spoiler, ott, season_number, episode_number, season_poster_url, season_year, origin, watched_at, place, occasion)
        VALUES ('hist-300', 'log-200', '2026-08-15T10:00:00Z', 'DONE', 4.5, '주방의 열기가 대단했어요', 0, 'Disney+', 2, 10, NULL, 2023, 'LOG', '2026-08-15T10:00:00Z', 'HOME', 'ALONE');
        INSERT INTO outbox(id, log_id, payload_json, created_at, attempts)
        VALUES ('outbox-400', 'log-200',
                '{"title":{"id":"title-100","op":"UPSERT","updatedAt":"2026-08-15T10:00:00Z","payload":{"provider":"TMDB","providerId":"1399","type":"series","name":"더 베어"}},"log":{"id":"log-200","op":"UPSERT","updatedAt":"2026-08-15T10:00:00Z","payload":{"titleId":"title-100","status":"DONE","rating":4.5,"note":"주방의 열기가 대단했어요","spoiler":false,"ott":"Disney+","origin":"LOG","watchedAt":"2026-08-15T10:00:00Z","createdAt":"2026-08-15T10:00:00Z"}}}',
                '2026-08-15T10:00:00Z', 0);
        """
        sqlite3_exec(legacyConn, setupSql, nil, nil, nil)
        sqlite3_close(legacyConn)

        let suiteName = "ottline.test.prefs.\(UUID().uuidString)"
        let testDefaults = UserDefaults(suiteName: suiteName)!
        defer { testDefaults.removePersistentDomain(forName: suiteName) }

        let prefs = AppPreferences(
            defaults: testDefaults,
            groupDefaults: nil,
            keychainService: "app.ottline.test.\(UUID().uuidString)"
        )
        let v2Db = OttlineDatabase(path: v2DbPath)
        defer { v2Db.close() }

        let fakeLegacyKeychain: [String: String] = [
            "ottline.native.userId": "legacy-user-999",
            "ottline.native.deviceId": "legacy-device-888",
            "ottline.native.pairingCode": "ABCD-1234",
            "ottline.native.analyticsClientId": "legacy-client-777",
            "ottline.native.localePreference": "ko",
            "ottline.native.themePreference": "dark"
        ]

        let summary = LegacyIosMigrator.runMigrationIfNeeded(
            prefs: prefs,
            db: v2Db,
            legacySqlitePathOverride: legacyDbPath,
            legacyKeychainReaderOverride: { key in fakeLegacyKeychain[key] }
        )

        XCTAssertTrue(summary.migratedAuth)
        XCTAssertEqual(summary.migratedTitlesCount, 1)
        XCTAssertEqual(summary.migratedLogsCount, 1)
        XCTAssertEqual(summary.migratedHistoryCount, 1)
        XCTAssertEqual(summary.migratedOutboxCount, 1)

        XCTAssertEqual(prefs.snapshot.userId, "legacy-user-999")
        XCTAssertEqual(prefs.snapshot.deviceId, "legacy-device-888")
        XCTAssertEqual(prefs.snapshot.pairingCode, "ABCD-1234")
        XCTAssertEqual(prefs.snapshot.themeMode, .dark)
        XCTAssertEqual(prefs.snapshot.lastSyncSince, "2026-08-01T00:00:00Z")
        XCTAssertTrue(prefs.snapshot.recapNotificationsEnabled)

        let migratedLogs = v2Db.getActiveLogs()
        XCTAssertEqual(migratedLogs.count, 1)
        XCTAssertEqual(migratedLogs[0].id, "log-200")
        XCTAssertEqual(migratedLogs[0].title.name, "더 베어")
        XCTAssertEqual(migratedLogs[0].note, "주방의 열기가 대단했어요")
        XCTAssertEqual(v2Db.outboxCount(), 2) // 1 title + 1 log outbox entry
    }

    // MARK: - 7. API Search (`type=tv` for Series) & Catalog Route Parity

    func testApiClientSeriesSearchAndTmdbCatalogRoutes() async throws {
        final class MockProtocol: URLProtocol {
            nonisolated(unsafe) static var capturedRequests: [URLRequest] = []
            override class func canInit(with request: URLRequest) -> Bool { true }
            override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
            override func startLoading() {
                Self.capturedRequests.append(request)
                let path = request.url?.path ?? ""
                let json: String
                if path.contains("/tmdb/series/") || path.contains("/tmdb/movie/") {
                    json = #"{"genres":["드라마"],"directors":[],"cast":[],"overview":"요약"}"#
                } else {
                    json = "[]"
                }
                let resp = HTTPURLResponse(
                    url: request.url!,
                    statusCode: 200,
                    httpVersion: nil,
                    headerFields: ["Content-Type": "application/json"]
                )!
                client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: Data(json.utf8))
                client?.urlProtocolDidFinishLoading(self)
            }
            override func stopLoading() {}
        }

        MockProtocol.capturedRequests = []
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MockProtocol.self]
        let session = URLSession(configuration: config)

        let suiteName = "ottline.test.api.\(UUID().uuidString)"
        let testDefaults = UserDefaults(suiteName: suiteName)!
        defer { testDefaults.removePersistentDomain(forName: suiteName) }
        let prefs = AppPreferences(
            defaults: testDefaults,
            groupDefaults: nil,
            keychainService: "app.ottline.test.api.\(UUID().uuidString)"
        )
        let api = OttlineApiClient(prefs: prefs, session: session)

        _ = try await api.searchTitles(query: "데블스", typeFilter: "series")
        _ = try await api.getTvSeasons(providerId: "214582")
        _ = try await api.getTvEpisodes(providerId: "214582", seasonNumber: 1)
        _ = try await api.getTmdbMetadata(type: .series, providerId: "214582")

        XCTAssertEqual(MockProtocol.capturedRequests.count, 4)
        XCTAssertEqual(
            MockProtocol.capturedRequests[0].url?.absoluteString,
            "https://ottline.app/api/titles/search?q=%EB%8D%B0%EB%B8%94%EC%8A%A4&type=tv"
        )
        XCTAssertEqual(
            MockProtocol.capturedRequests[1].url?.path,
            "/api/tmdb/tv/214582/seasons"
        )
        XCTAssertEqual(
            MockProtocol.capturedRequests[2].url?.path,
            "/api/tmdb/tv/214582/seasons/1"
        )
        XCTAssertEqual(
            MockProtocol.capturedRequests[3].url?.path,
            "/api/tmdb/series/214582"
        )

        // Verify GOOGLE_BOOKS wire decoding and DiscussionListItem DTO fields
        XCTAssertEqual(Provider.fromWire("GOOGLE_BOOKS"), .google)
        let discData = Data(#"""
        {
          "id": "d1",
          "titleId": "t1",
          "titleProvider": "TMDB",
          "titleProviderId": "214582",
          "titleName": "데블스 플랜",
          "titleType": "series",
          "titleYear": 2023,
          "posterUrl": null,
          "commentCount": 5,
          "createdAt": "2026-11-10T12:00:00Z"
        }
        """#.utf8)
        let decodedDisc = try JSONDecoder().decode(DiscussionListItem.self, from: discData)
        XCTAssertEqual(decodedDisc.titleProvider, .tmdb)
        XCTAssertEqual(decodedDisc.titleProviderId, "214582")
        XCTAssertEqual(decodedDisc.titleYear, 2023)
        XCTAssertEqual(decodedDisc.commentCount, 5)
    }

    // MARK: - 8. v2 Wire Contracts & Completed-Only Home Month Grouping

    func testV2WireContractsAndHomeCompletedMonthGrouping() throws {
        let decoder = JSONDecoder()

        let pageJson = Data(#"""
        {
          "items": [],
          "nextCursor": "cur-next-1"
        }
        """#.utf8)
        let page = try decoder.decode(WatchLogPageResponse.self, from: pageJson)
        XCTAssertEqual(page.nextCursor, "cur-next-1")
        XCTAssertTrue(page.items.isEmpty)

        let pullJson = Data(#"""
        {
          "serverTime": "2026-11-13T10:00:00Z",
          "changes": { "logs": [], "titles": [] }
        }
        """#.utf8)
        let pull = try decoder.decode(SyncPullResponse.self, from: pullJson)
        XCTAssertEqual(pull.serverTime, "2026-11-13T10:00:00Z")

        let pushJson = Data(#"""
        {
          "accepted": ["outbox-1", "outbox-2"],
          "rejected": []
        }
        """#.utf8)
        let push = try decoder.decode(SyncPushResponse.self, from: pushJson)
        XCTAssertEqual(push.accepted, ["outbox-1", "outbox-2"])
        XCTAssertTrue(push.rejected.isEmpty)

        let pairReqData = try JSONEncoder().encode(PairWithCodeRequest(code: "ABCD-9999", oldUserId: "old-u1"))
        let pairObj = try JSONSerialization.jsonObject(with: pairReqData) as? [String: Any]
        XCTAssertEqual(pairObj?["code"] as? String, "ABCD-9999")
        XCTAssertEqual(pairObj?["oldUserId"] as? String, "old-u1")

        let persona = try decoder.decode(PersonaKey.self, from: Data(#""cinema_keeper""#.utf8))
        XCTAssertEqual(persona, .cinemaKeeper)

        XCTAssertEqual(try decoder.decode(DiscussionReactionType.self, from: Data(#""DONE""#.utf8)), .done)
        XCTAssertEqual(try decoder.decode(DiscussionReactionType.self, from: Data(#""CURIOUS""#.utf8)), .curious)
        XCTAssertEqual(try decoder.decode(DiscussionReactionType.self, from: Data(#""SAVE""#.utf8)), .save)

        let commentData = try JSONEncoder().encode(CreateCommentRequest(body: "좋았어요", syncLog: true))
        let commentObj = try JSONSerialization.jsonObject(with: commentData) as? [String: Any]
        XCTAssertEqual(commentObj?["body"] as? String, "좋았어요")
        XCTAssertEqual(commentObj?["syncLog"] as? Bool, true)

        let recStateJson = Data(#"""
        {
          "items": [{ "name": "패스트 라이브즈", "type": "movie", "reason": "잔잔한 여운", "genres": ["드라마"], "year": 2023 }],
          "exclusions": [],
          "quota": { "date": "2026-11-13", "timezone": "Asia/Seoul", "limit": 3, "used": 1, "remaining": 2, "resetsAt": "2026-11-14T00:00:00+09:00" },
          "generating": false,
          "hasBatch": true,
          "eligible": true
        }
        """#.utf8)
        let recState = try decoder.decode(RecommendationState.self, from: recStateJson)
        XCTAssertEqual(recState.items.first?.name, "패스트 라이브즈")
        XCTAssertEqual(recState.quota.remaining, 2)

        // Completed-only monthly grouping for Home
        let mDone = WatchLog(id: "d1", title: Title(id: "t1", type: .movie, name: "완료작"), status: .done, watchedAt: "2026-11-05T10:00:00Z")
        let mInProg = WatchLog(id: "p1", title: Title(id: "t2", type: .series, name: "보는중"), status: .inProgress, watchedAt: "2026-11-06T10:00:00Z")
        let mWish = WatchLog(id: "w1", title: Title(id: "t3", type: .book, name: "위시"), status: .wishlist, watchedAt: "2026-11-07T10:00:00Z")
        let groups = TimelineMoments.groupCompletedLogsByWatchedMonth([mDone, mInProg, mWish])
        XCTAssertEqual(groups.count, 1)
        XCTAssertEqual(groups[0].monthKey, "2026-11")
        XCTAssertEqual(groups[0].logs.map(\.id), ["d1"])
    }

    // MARK: - 9. History Replacement, Canonical Log Reconciliation & Self-Healing Deduplication

    func testHistoryReplacementAndCanonicalLogDeduplication() async throws {
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("test_dedup_\(UUID().uuidString).db")
            .path

        let suiteName = "ottline.test.dedup.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.test.dedup.\(UUID().uuidString)"
        )
        let db = OttlineDatabase(path: dbPath)
        defer {
            db.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: dbPath + suffix)
            }
        }
        let api = OttlineApiClient(prefs: prefs)
        let repo = OttlineRepository(db: db, prefs: prefs, api: api)

        // 1. Replace optimistic client history UUID with canonical server history UUID
        let logId = "log-devils-plan"
        let clientHist = WatchLogHistoryItem(
            id: "client-hist-1",
            logId: logId,
            recordedAt: "2026-11-13T13:10:15.436Z",
            status: .inProgress,
            note: "첫 메모",
            watchedAt: "2026-11-13T03:00:00Z"
        )
        let serverHist = WatchLogHistoryItem(
            id: "server-hist-1",
            logId: logId,
            recordedAt: "2026-11-13T13:10:15.735Z",
            status: .inProgress,
            note: "첫 메모",
            watchedAt: "2026-11-13T03:00:00Z"
        )
        db.insertHistory(clientHist)
        db.replaceHistoryForLog(logId: logId, remoteItems: [serverHist], unpushedSinceIso: nil)
        let replaced = db.getHistoryForLog(logId)
        XCTAssertEqual(replaced.count, 1)
        XCTAssertEqual(replaced[0].id, "server-hist-1")

        // 2. When an unpushed offline edit exists, keep the newer unpushed snapshot while replacing earlier synced duplicates
        let unpushedHist = WatchLogHistoryItem(
            id: "client-hist-unpushed",
            logId: logId,
            recordedAt: "2026-11-13T13:20:00.000Z",
            status: .done,
            note: "오프라인 수정",
            watchedAt: "2026-11-13T03:00:00Z"
        )
        db.insertHistory(clientHist)
        db.insertHistory(unpushedHist)
        db.replaceHistoryForLog(logId: logId, remoteItems: [serverHist], unpushedSinceIso: "2026-11-13T13:20:00.000Z")
        let withUnpushed = db.getHistoryForLog(logId)
        XCTAssertEqual(withUnpushed.map(\.id), ["client-hist-unpushed", "server-hist-1"])

        // 3. Reconcile temporary client Title ID with canonical server Title ID during server page upsert
        let tempTitle = Title(
            id: "temp-title-uuid",
            provider: .tmdb,
            providerId: "214582",
            type: .series,
            name: "데블스 플랜"
        )
        let savedLocal = await repo.saveLogForTitle(
            candidateTitle: tempTitle,
            draft: LogDraft(status: .inProgress, note: "로컬 저장", watchedAt: "2026-11-13T03:00:00Z")
        )
        // Clear pending outbox to simulate push completion before page pull arrives
        for row in db.getAllOutbox() {
            _ = db.deleteOutboxIfRevisionMatches(id: row.id, revision: row.revision)
        }

        let canonicalTitle = Title(
            id: "29155f92-b741-46b7-9931-42a701222648",
            provider: .tmdb,
            providerId: "214582",
            type: .series,
            name: "데블스 플랜"
        )
        let serverLog = WatchLog(
            id: "canonical-log-uuid",
            title: canonicalTitle,
            status: .inProgress,
            note: "서버 정규화 완료",
            origin: .log,
            createdAt: "2026-11-13T13:10:15Z",
            watchedAt: "2026-11-13T03:00:00Z",
            updatedAt: "2026-11-13T13:11:00Z"
        )
        XCTAssertNotEqual(savedLocal.id, serverLog.id)
        repo.upsertLogsFromServerPage([serverLog])

        XCTAssertEqual(repo.logs.count, 1)
        XCTAssertEqual(repo.logs[0].id, "canonical-log-uuid")
        XCTAssertEqual(repo.logs[0].title.id, "29155f92-b741-46b7-9931-42a701222648")
        // History rows from superseded local log should be remapped to canonical log ID
        let remappedHist = db.getHistoryForLog("canonical-log-uuid")
        XCTAssertEqual(remappedHist.count, 1)

        // 4. Verify deduplicateCanonicalLogsOnOpen() cleans up pre-existing 5s-window duplicate history rows on DB reopen
        db.insertHistory(WatchLogHistoryItem(
            id: "dup-client",
            logId: "canonical-log-uuid",
            recordedAt: "2026-11-13T13:10:55.621Z",
            status: .inProgress,
            note: "서버 정규화 완료",
            watchedAt: "2026-11-13T03:00:00Z"
        ))
        db.insertHistory(WatchLogHistoryItem(
            id: "dup-server",
            logId: "canonical-log-uuid",
            recordedAt: "2026-11-13T13:10:55.907316Z",
            status: .inProgress,
            note: "서버 정규화 완료",
            watchedAt: "2026-11-13T03:00:00Z"
        ))
        db.close()
        let reopenedDb = OttlineDatabase(path: dbPath)
        defer { reopenedDb.close() }
        let cleaned = reopenedDb.getHistoryForLog("canonical-log-uuid")
        XCTAssertEqual(cleaned.filter { $0.id == "dup-client" }.count, 0)
        XCTAssertEqual(cleaned.filter { $0.id == "dup-server" }.count, 1)
    }

    // MARK: - 10. iOS Native Features (Spotlight, Evening Reminder, Shortcuts Platform, Widget Snapshot)

    func testIosNativeSpotlightRemindersAndWidgetSnapshot() async throws {
        // 1. Spotlight payload indexing & spoiler note masking
        let normalLog = WatchLog(
            id: "spot-1",
            title: Title(id: "title-spot-1", type: .book, name: "천년을 훔치다", author: "정명섭", publisher: "문학동네"),
            status: .done,
            rating: 5.0,
            note: "역사적 배경과 미스터리가 잘 어우러진 소설",
            spoiler: false,
            ott: "교보문고",
            watchedAt: "2026-11-10T10:00:00Z"
        )
        let payloadKo = SpotlightIndexManager.makePayload(for: normalLog, locale: "ko")
        XCTAssertEqual(payloadKo.uniqueIdentifier, "ottline-title:title-spot-1")
        XCTAssertEqual(SpotlightIndexManager.parseTitleId(from: payloadKo.uniqueIdentifier), "title-spot-1")
        XCTAssertEqual(payloadKo.title, "천년을 훔치다")
        XCTAssertTrue(payloadKo.contentDescription.contains("교보문고"))
        XCTAssertTrue(payloadKo.contentDescription.contains("역사적 배경"))
        XCTAssertTrue(payloadKo.keywords.contains("정명섭"))
        XCTAssertTrue(payloadKo.keywords.contains("ottline"))
        XCTAssertTrue(payloadKo.keywords.contains("오티티라인"))
        XCTAssertTrue(payloadKo.keywords.contains("오티티 라인"))
        XCTAssertTrue(payloadKo.keywords.contains("오트라인"))
        let ottlineIdx = try XCTUnwrap(payloadKo.keywords.firstIndex(of: "오티티라인"))
        let legacyIdx = try XCTUnwrap(payloadKo.keywords.firstIndex(of: "오트라인"))
        XCTAssertLessThan(ottlineIdx, legacyIdx)

        let payloadEn = SpotlightIndexManager.makePayload(for: normalLog, locale: "en")
        XCTAssertTrue(payloadEn.keywords.contains("ottline"))
        XCTAssertTrue(payloadEn.keywords.contains("오티티라인"))
        XCTAssertTrue(payloadEn.keywords.contains("오티티 라인"))

        let brandKo = SpotlightIndexManager.makeBrandEntryPayload(locale: "ko")
        XCTAssertEqual(brandKo.uniqueIdentifier, SpotlightIndexManager.brandUniqueIdentifier)
        XCTAssertNil(SpotlightIndexManager.parseTitleId(from: brandKo.uniqueIdentifier))
        XCTAssertEqual(brandKo.title, "ottline")
        XCTAssertTrue(brandKo.contentDescription.contains("오티티라인"))
        XCTAssertTrue(brandKo.keywords.contains("오티티라인"))
        XCTAssertTrue(brandKo.keywords.contains("오티티 라인"))

        let brandEn = SpotlightIndexManager.makeBrandEntryPayload(locale: "en")
        XCTAssertEqual(brandEn.title, "ottline")
        XCTAssertTrue(brandEn.keywords.contains("오티티라인"))
        XCTAssertTrue(brandEn.keywords.contains("movie log"))

        // Validate approved App Store Connect KR/US keyword UTF-8 byte limits (<= 100 bytes each, #187)
        let ascKeywordsKo = "오티티라인,오티티,시청기록,감상기록,독서노트,북로그,시리즈,타임라인"
        let ascKeywordsEn = "diary,tracker,reading,journal,series,episode,watchlist,film,bookshelf,timeline,widget,notes,media"
        XCTAssertEqual(ascKeywordsKo.utf8.count, 97)
        XCTAssertLessThanOrEqual(ascKeywordsKo.utf8.count, 100)
        XCTAssertEqual(ascKeywordsEn.utf8.count, 97)
        XCTAssertLessThanOrEqual(ascKeywordsEn.utf8.count, 100)
        XCTAssertFalse(ascKeywordsEn.split(separator: ",").contains("watch"))

        let spoilerLog = WatchLog(
            id: "spot-2",
            title: Title(id: "title-spot-2", type: .movie, name: "반전 영화"),
            status: .done,
            note: "범인은 사실 주인공",
            spoiler: true,
            watchedAt: "2026-11-11T10:00:00Z"
        )
        let spoilerPayload = SpotlightIndexManager.makePayload(for: spoilerLog, locale: "ko")
        XCTAssertFalse(spoilerPayload.contentDescription.contains("범인은"))
        XCTAssertTrue(spoilerPayload.contentDescription.contains("스포일러 포함"))

        // 2. Evening memory reminder content generation (KO & EN, with & without in-progress log)
        let inProgSeries = WatchLog(
            id: "ev-1",
            title: Title(id: "title-ev-1", type: .series, name: "슬로 호시스"),
            status: .inProgress,
            ott: "애플티비",
            watchedAt: "2026-11-12T10:00:00Z"
        )
        let builtInProgKo = RecapNotificationManager.buildEveningReminderContent(logs: [inProgSeries, normalLog], locale: "ko")
        XCTAssertTrue(builtInProgKo.title.contains("슬로 호시스"))
        XCTAssertEqual(builtInProgKo.urlString, "ottline://quick-record?quick=1&title_id=title-ev-1")

        let builtInProgEn = RecapNotificationManager.buildEveningReminderContent(logs: [inProgSeries], locale: "en")
        XCTAssertTrue(builtInProgEn.title.contains("슬로 호시스"))

        let builtEmptyKo = RecapNotificationManager.buildEveningReminderContent(logs: [normalLog], locale: "ko")
        XCTAssertEqual(builtEmptyKo.urlString, "ottline://quick-record?quick=1")

        // 3. App Intents platform mapping
        #if canImport(AppIntents)
        XCTAssertEqual(OttShortcutPlatform.disneyPlus.resolvedPlatformName(locale: "ko"), "디즈니플러스")
        XCTAssertEqual(OttShortcutPlatform.disneyPlus.resolvedPlatformName(locale: "en"), "Disney+")
        XCTAssertEqual(OttShortcutPlatform.millie.resolvedPlatformName(locale: "ko"), "밀리의서재")
        XCTAssertEqual(OttShortcutPlatform.millie.defaultTypeTab, "book")
        XCTAssertEqual(OttShortcutPlatform.netflix.defaultTypeTab, "all")
        XCTAssertNil(OttShortcutPlatform.unspecified.resolvedPlatformName(locale: "ko"))
        #endif

        // 4. AppPreferences evening reminder & enriched SharedWidgetSnapshot persistence
        let suiteName = "ottline.test.nativefeatures.\(UUID().uuidString)"
        let testDefaults = UserDefaults(suiteName: suiteName)!
        let groupSuiteName = "ottline.test.nativegroup.\(UUID().uuidString)"
        let groupDefaults = UserDefaults(suiteName: groupSuiteName)!
        defer {
            testDefaults.removePersistentDomain(forName: suiteName)
            groupDefaults.removePersistentDomain(forName: groupSuiteName)
        }

        let prefs = AppPreferences(
            defaults: testDefaults,
            groupDefaults: groupDefaults,
            keychainService: "app.ottline.test.nf.\(UUID().uuidString)"
        )
        prefs.setLocale("ko")
        prefs.setEveningReminder(enabled: true, hour: 21, minute: 45)
        XCTAssertTrue(prefs.snapshot.eveningReminderEnabled)
        XCTAssertEqual(prefs.snapshot.eveningReminderHour, 21)
        XCTAssertEqual(prefs.snapshot.eveningReminderMinute, 45)

        let thisMonthDone = WatchLog(
            id: "w-done",
            title: Title(id: "t-done", type: .movie, name: "이번 달 완주작"),
            status: .done,
            watchedAt: RecordDate.nowIso()
        )
        prefs.updateWidgetSnapshot(from: [inProgSeries, thisMonthDone])

        let encodedData = try XCTUnwrap(groupDefaults.data(forKey: AppPreferences.widgetSnapshotKey))
        let decodedSnap = try JSONDecoder().decode(SharedWidgetSnapshot.self, from: encodedData)
        XCTAssertEqual(decodedSnap.inProgressCount, 1)
        XCTAssertEqual(decodedSnap.thisMonthDoneCount, 1)
        XCTAssertEqual(decodedSnap.totalLogCount, 2)
        XCTAssertEqual(decodedSnap.continueItem?.titleId, "title-ev-1")
        XCTAssertEqual(decodedSnap.continueItem?.statusBadge, "보는 중")

        prefs.setLocale("en")
        prefs.updateWidgetSnapshot(from: [inProgSeries, thisMonthDone])
        let enData = try XCTUnwrap(groupDefaults.data(forKey: AppPreferences.widgetSnapshotKey))
        let enSnap = try JSONDecoder().decode(SharedWidgetSnapshot.self, from: enData)
        XCTAssertEqual(enSnap.continueItem?.statusBadge, "Watching")

        // 5. ShareIntentParser site suffix cleanup & YouTube/Apple Books detection + Share Extension queue drain
        let ytParsed = ShareIntentParser.parse(sharedText: "올드보이 예고편 - YouTube\nhttps://youtu.be/abc123")
        XCTAssertEqual(ytParsed.query, "올드보이 예고편")
        XCTAssertEqual(ytParsed.suggestedPlatform, "YouTube")

        let kyoboParsed = ShareIntentParser.parse(sharedText: "소년이 온다 | 교보문고 https://product.kyobobook.co.kr/detail/S000000610612")
        XCTAssertEqual(kyoboParsed.query, "소년이 온다")
        XCTAssertEqual(kyoboParsed.suggestedPlatform, "교보문고")
        XCTAssertEqual(kyoboParsed.suggestedTypeTab, "book")

        let appleBooksParsed = ShareIntentParser.parse(sharedText: "Dune - Apple Books https://books.apple.com/us/book/id123")
        XCTAssertEqual(appleBooksParsed.query, "Dune")
        XCTAssertEqual(appleBooksParsed.suggestedPlatform, "Apple Books")
        XCTAssertEqual(appleBooksParsed.suggestedTypeTab, "book")

        let sharedEntry = SharedExtensionLogEntry(
            id: "share-ext-fixed-id-1",
            title: Title(id: "shared-title-1", provider: .tmdb, providerId: "12345", type: .movie, name: "공유 테스트 영화"),
            status: .done,
            rating: 5.0,
            note: "사파리에서 바로 남김",
            ott: "넷플릭스",
            watchedAt: "2026-11-17T10:00:00Z",
            createdAt: "2026-11-17T10:00:00Z"
        )
        prefs.enqueueSharedExtensionLog(sharedEntry)
        let dbPath2 = FileManager.default.temporaryDirectory
            .appendingPathComponent("test_share_drain_\(UUID().uuidString).db")
            .path
        let drainDb = OttlineDatabase(path: dbPath2)
        defer {
            drainDb.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: dbPath2 + suffix)
            }
        }
        let drainRepo = OttlineRepository(db: drainDb, prefs: prefs, api: OttlineApiClient(prefs: prefs))
        let drainedCount = await drainRepo.drainSharedExtensionQueue()
        XCTAssertEqual(drainedCount, 1)
        XCTAssertEqual(drainRepo.logs.count, 1)
        XCTAssertEqual(drainRepo.logs[0].id, "share-ext-fixed-id-1")
        XCTAssertEqual(drainRepo.logs[0].ott, "넷플릭스")
        XCTAssertEqual(prefs.consumeSharedExtensionLogs().count, 0)

        let deepQuick = OttlineDeepLinkParser.parse(
            URL(string: "ottline://quick?quick=1&title=Inception&platform=Netflix&type=video")!
        )
        XCTAssertEqual(
            deepQuick,
            .quickRecord(ParsedQuickRecordLink(query: "Inception", typeTab: "video", platform: "Netflix", titleId: nil))
        )
        let deepHandoff = OttlineDeepLinkParser.parse(
            URL(string: "ottline://open?handoff=1&status=ok&user_id=u1&device_id=d1&pairing_code=abcd2345")!
        )
        XCTAssertEqual(
            deepHandoff,
            .browserHandoff(ParsedBrowserHandoff(status: "ok", userId: "u1", deviceId: "d1", pairingCode: "ABCD2345"))
        )
    }

    // MARK: - 11. iPad Adaptive Spread Metrics & High-Res Poster Resolution

    func testPadAdaptiveLayoutMetricsAndBookCoverResolution() {
        let phoneCompact = PadLayoutMetrics.resolve(isRegularHorizontalClass: false, viewportWidth: 390)
        XCTAssertEqual(phoneCompact.mode, .compact)
        XCTAssertFalse(phoneCompact.isSpread)
        XCTAssertFalse(phoneCompact.isWideThreeColumnHome)
        XCTAssertEqual(phoneCompact.togetherColumns, 1)
        XCTAssertEqual(phoneCompact.kdcOverviewColumns, 2)

        let splitViewCompact = PadLayoutMetrics.resolve(isRegularHorizontalClass: true, viewportWidth: 500)
        XCTAssertEqual(splitViewCompact.mode, .compact)
        XCTAssertFalse(splitViewCompact.isSpread)
        XCTAssertFalse(splitViewCompact.isWideThreeColumnHome)
        XCTAssertEqual(splitViewCompact.togetherColumns, 1)

        let splitViewNarrowSpread = PadLayoutMetrics.resolve(isRegularHorizontalClass: true, viewportWidth: 740)
        XCTAssertEqual(splitViewNarrowSpread.mode, .tabletPortrait)
        XCTAssertTrue(splitViewNarrowSpread.isSpread)
        XCTAssertFalse(splitViewNarrowSpread.isWideThreeColumnHome)

        let tabletPortrait = PadLayoutMetrics.resolve(isRegularHorizontalClass: true, viewportWidth: 834)
        XCTAssertEqual(tabletPortrait.mode, .tabletPortrait)
        XCTAssertTrue(tabletPortrait.isSpread)
        XCTAssertTrue(tabletPortrait.isWideThreeColumnHome)
        XCTAssertEqual(tabletPortrait.togetherColumns, 2)
        XCTAssertEqual(tabletPortrait.activationPosterColumns, 4)
        XCTAssertEqual(tabletPortrait.reportMetricColumns, 3)
        XCTAssertEqual(tabletPortrait.kdcOverviewColumns, 3)

        let tabletWide = PadLayoutMetrics.resolve(isRegularHorizontalClass: true, viewportWidth: 1366)
        XCTAssertEqual(tabletWide.mode, .tabletWide)
        XCTAssertTrue(tabletWide.isSpread)
        XCTAssertTrue(tabletWide.isWideThreeColumnHome)
        XCTAssertEqual(tabletWide.togetherColumns, 2)
        XCTAssertEqual(tabletWide.activationPosterColumns, 6)
        XCTAssertEqual(tabletWide.reportMetricColumns, 3)
        XCTAssertEqual(tabletWide.kdcOverviewColumns, 5)
        XCTAssertTrue(tabletWide.detailTwoColumns)
        XCTAssertTrue(tabletWide.mySpaceTwoColumns)

        let featuredMetrics = PadFeaturedBodyLayout.metrics(forTotalWidth: 620, spacing: 26)
        XCTAssertGreaterThanOrEqual(featuredMetrics.posterWidth, 135)
        XCTAssertEqual(featuredMetrics.posterHeight, round(featuredMetrics.posterWidth * 1.5))
        XCTAssertEqual(featuredMetrics.posterWidth + featuredMetrics.spacing + featuredMetrics.storyWidth, 620)

        let shortSticky = OttlineStickyFooterLayout.computeMetrics(
            minHeight: 1200,
            topPadding: 24,
            contentHeight: 320,
            minSpacing: 20,
            footerHeight: 110,
            bottomPadding: 24
        )
        XCTAssertEqual(shortSticky.totalHeight, 1200)
        XCTAssertEqual(shortSticky.footerY, 1066)

        let tallSticky = OttlineStickyFooterLayout.computeMetrics(
            minHeight: 1200,
            topPadding: 24,
            contentHeight: 1800,
            minSpacing: 20,
            footerHeight: 110,
            bottomPadding: 24
        )
        XCTAssertEqual(tallSticky.totalHeight, 1978)
        XCTAssertEqual(tallSticky.footerY, 1844)

        XCTAssertEqual(PadLayoutMetrics.deviceLabel(isPadIdiom: true, locale: "ko"), "아이패드")
        XCTAssertEqual(PadLayoutMetrics.deviceLabel(isPadIdiom: false, locale: "ko"), "아이폰")
        XCTAssertEqual(PadLayoutMetrics.deviceLabel(isPadIdiom: true, locale: "en"), "iPad")
        XCTAssertEqual(PadLayoutMetrics.deviceLabel(isPadIdiom: false, locale: "en"), "iPhone")

        let kakaoThumb = "https://search1.kakaocdn.net/thumb/R120x174.q85/?fname=http%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F542617"
        XCTAssertEqual(
            PadLayoutMetrics.resolveFeaturedPosterUrl(kakaoThumb, isBook: true),
            "https://t1.daumcdn.net/lbook/image/542617"
        )
        XCTAssertEqual(
            PadLayoutMetrics.resolveFeaturedPosterUrl("https://image.tmdb.org/t/p/w342/abc.jpg", isBook: false),
            "https://image.tmdb.org/t/p/w780/abc.jpg"
        )
    }

    // MARK: - 12. Future Timeline Generation, Timeout/Drop Recovery, 202 Polling, Idempotency & Cross-Locale Isolation

    private final class ScriptedRecommendationTransport: RecommendationTransport, @unchecked Sendable {
        private let lock = NSLock()
        private var stateQueue: [Result<RecommendationState, Error>] = []
        private var fallbackState: RecommendationState
        private var generateHandler: ((String) async throws -> (Int, RecommendationState))?
        private var excludeHandler: ((RecommendationItem) async throws -> RecommendationExclusion)?
        private(set) var sentRequestIds: [String] = []
        private(set) var stateCallCount: Int = 0
        private(set) var restoredKeys: [String] = []

        init(initialState: RecommendationState) {
            self.fallbackState = initialState
        }

        func setFallbackState(_ state: RecommendationState) {
            lock.withLock { fallbackState = state }
        }

        func enqueueState(_ results: [Result<RecommendationState, Error>]) {
            lock.withLock { stateQueue.append(contentsOf: results) }
        }

        func setGenerateHandler(_ handler: @escaping (String) async throws -> (Int, RecommendationState)) {
            lock.withLock { generateHandler = handler }
        }

        func setExcludeHandler(_ handler: @escaping (RecommendationItem) async throws -> RecommendationExclusion) {
            lock.withLock { excludeHandler = handler }
        }

        func getRecommendationState() async throws -> RecommendationState {
            let next: Result<RecommendationState, Error> = lock.withLock {
                stateCallCount += 1
                if !stateQueue.isEmpty {
                    return stateQueue.removeFirst()
                }
                return .success(fallbackState)
            }
            return try next.get()
        }

        func generateRecommendations(requestId: String) async throws -> (statusCode: Int, state: RecommendationState) {
            let handler: ((String) async throws -> (Int, RecommendationState))? = lock.withLock {
                sentRequestIds.append(requestId)
                return generateHandler
            }
            guard let handler else {
                return (200, lock.withLock { fallbackState })
            }
            return try await handler(requestId)
        }

        func excludeRecommendation(_ item: RecommendationItem) async throws -> RecommendationExclusion {
            let handler = lock.withLock { excludeHandler }
            if let handler {
                return try await handler(item)
            }
            return RecommendationExclusion(key: "ex-\(item.name)", name: item.name, type: item.type)
        }

        func restoreRecommendationExclusion(key: String) async throws {
            lock.withLock { restoredKeys.append(key) }
        }
    }

    private func makeTestRecState(
        items: [RecommendationItem],
        used: Int,
        limit: Int = 3,
        generationId: String? = nil,
        generating: Bool = false,
        hasBatch: Bool? = nil,
        eligible: Bool = true
    ) -> RecommendationState {
        RecommendationState(
            items: items,
            exclusions: [],
            quota: RecommendationQuota(
                date: "2026-11-21",
                timezone: "Asia/Seoul",
                limit: limit,
                used: used,
                remaining: max(0, limit - used),
                resetsAt: "2026-11-22T00:00:00+09:00"
            ),
            generatedAt: (hasBatch ?? !items.isEmpty) ? "2026-11-21T15:00:00+09:00" : nil,
            generationId: generationId,
            generating: generating,
            hasBatch: hasBatch ?? !items.isEmpty,
            eligible: eligible
        )
    }

    private func makeTestPrefs(_ tag: String) -> (AppPreferences, () -> Void) {
        let suiteName = "ottline.test.future.\(tag).\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.test.future.\(tag).\(UUID().uuidString)"
        )
        return (prefs, { defaults.removePersistentDomain(forName: suiteName) })
    }

    func testFutureTimelineGenerateTimeoutHeaderAndUserAgent() async throws {
        final class GenerateProbeProtocol: URLProtocol {
            nonisolated(unsafe) static var capturedRequest: URLRequest?
            override class func canInit(with request: URLRequest) -> Bool { true }
            override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
            override func startLoading() {
                Self.capturedRequest = request
                let json = #"""
                {
                  "items": [{"name":"헤어질 결심","type":"movie","reason":"여운이 깊은 멜로","genres":["드라마"],"year":2022}],
                  "exclusions": [],
                  "quota": {"date":"2026-11-21","timezone":"Asia/Seoul","limit":3,"used":1,"remaining":2,"resetsAt":"2026-11-22T00:00:00+09:00"},
                  "generatedAt": "2026-11-21T15:00:00+09:00",
                  "generationId": "11111111-1111-4111-8111-111111111111",
                  "generating": false,
                  "hasBatch": true,
                  "eligible": true
                }
                """#
                let resp = HTTPURLResponse(
                    url: request.url!,
                    statusCode: 200,
                    httpVersion: nil,
                    headerFields: ["Content-Type": "application/json"]
                )!
                client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: Data(json.utf8))
                client?.urlProtocolDidFinishLoading(self)
            }
            override func stopLoading() {}
        }

        XCTAssertGreaterThanOrEqual(OttlineApiClient.recommendationGenerateTimeoutSeconds, 60)
        XCTAssertEqual(OttlineApiClient.recommendationGenerateTimeoutSeconds, 90)
        let ua = OttlineApiClient.defaultUserAgent
        XCTAssertTrue(ua.contains("iPhone; iOS") || ua.contains("iPad; iPadOS"))

        let (prefs, cleanup) = makeTestPrefs("timeout")
        defer { cleanup() }
        prefs.saveAuth(userId: "u-1", deviceId: "d-1", pairingCode: "ABCD1234")

        GenerateProbeProtocol.capturedRequest = nil
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [GenerateProbeProtocol.self]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))

        let (code, state) = try await api.generateRecommendations(requestId: "11111111-1111-4111-8111-111111111111")
        XCTAssertEqual(code, 200)
        XCTAssertEqual(state.generationId, "11111111-1111-4111-8111-111111111111")
        XCTAssertEqual(GenerateProbeProtocol.capturedRequest?.timeoutInterval, 90)
        XCTAssertEqual(GenerateProbeProtocol.capturedRequest?.value(forHTTPHeaderField: "User-Agent"), ua)
    }

    func testFutureTimelineFirstGenerationExplicitRegenAndUndoExclusion() async {
        let (prefs, cleanup) = makeTestPrefs("firstgen")
        defer { cleanup() }

        let emptyState = makeTestRecState(items: [], used: 0, generationId: nil, hasBatch: false)
        let transport = ScriptedRecommendationTransport(initialState: emptyState)
        var generatedIds = ["req-first-1", "req-regen-2"]
        var serverQuotaUsed = 0

        transport.setGenerateHandler { requestId in
            serverQuotaUsed += 1
            let item = RecommendationItem(
                name: serverQuotaUsed == 1 ? "패스트 라이브즈" : "애프터썬",
                type: .movie,
                reason: "조용한 여운"
            )
            let next = self.makeTestRecState(items: [item], used: serverQuotaUsed, generationId: requestId)
            transport.setFallbackState(next)
            return (200, next)
        }

        let coordinator = FutureTimelineCoordinator(
            transport: transport,
            attemptStore: prefs,
            ensureUserId: { "user-a" },
            pollIntervalNanoseconds: 1_000_000,
            maxPollAttempts: 10,
            uuidGenerator: { generatedIds.removeFirst() }
        )

        await coordinator.loadState(locale: "ko")
        XCTAssertEqual(coordinator.state.quota.used, 0)
        XCTAssertFalse(coordinator.state.hasBatch)

        // 1. First generation increments quota by 1
        await coordinator.requestGeneration(locale: "ko")
        XCTAssertEqual(coordinator.state.items.map(\.name), ["패스트 라이브즈"])
        XCTAssertEqual(coordinator.state.quota.used, 1)
        XCTAssertNil(coordinator.errorMessage)
        XCTAssertFalse(coordinator.hasPendingAttempt)

        // 2. Explicit regeneration increments quota by 1 again with a fresh requestId
        await coordinator.requestGeneration(locale: "ko")
        XCTAssertEqual(coordinator.state.items.map(\.name), ["애프터썬"])
        XCTAssertEqual(coordinator.state.quota.used, 2)
        XCTAssertEqual(transport.sentRequestIds, ["req-first-1", "req-regen-2"])
        XCTAssertNil(coordinator.errorMessage)

        // 3. Exclude + Undo restore
        let target = coordinator.state.items[0]
        await coordinator.excludeItem(target, locale: "ko")
        XCTAssertEqual(coordinator.lastExcludedItem?.name, "애프터썬")
        await coordinator.restoreExclusion(key: coordinator.lastExcludedItem!.key, locale: "ko")
        XCTAssertNil(coordinator.lastExcludedItem)
        XCTAssertEqual(transport.restoredKeys, ["ex-애프터썬"])
    }

    func testFutureTimelineDroppedResponsePreservesPreviousBatchAndRecoversAcrossRestartAndDoubleTap() async {
        let (prefs, cleanup) = makeTestPrefs("drop-recover")
        defer { cleanup() }

        let oldItem = RecommendationItem(name: "기존 추천작", type: .movie, reason: "이전 배치")
        let newItem = RecommendationItem(name: "새 추천작", type: .series, reason: "복구된 배치")
        let initialBatch = makeTestRecState(items: [oldItem], used: 1, generationId: "gen-old")

        // Scenario A: POST drops with timeout, server already finished -> immediate `/state` recovery succeeds (+1 total quota)
        let transportA = ScriptedRecommendationTransport(initialState: initialBatch)
        let completedBatchA = makeTestRecState(items: [newItem], used: 2, generationId: "req-drop-a")
        transportA.setGenerateHandler { _ in
            transportA.setFallbackState(completedBatchA)
            throw URLError(.timedOut)
        }

        let coordA = FutureTimelineCoordinator(
            transport: transportA,
            attemptStore: prefs,
            ensureUserId: { "user-drop" },
            pollIntervalNanoseconds: 1_000_000,
            maxPollAttempts: 10,
            uuidGenerator: { "req-drop-a" }
        )
        await coordA.loadState(locale: "ko")
        await coordA.requestGeneration(locale: "ko")
        XCTAssertEqual(coordA.state.items.map(\.name), ["새 추천작"])
        XCTAssertEqual(coordA.state.quota.used, 2)
        XCTAssertNil(coordA.errorMessage)
        XCTAssertFalse(coordA.hasPendingAttempt)

        // Scenario B: Offline drop (both POST and immediate `/state` fail) -> previous items stay visible,
        // app restarts (new coordinator sharing same AppPreferences), `/state` still shows old batch,
        // double-tap retry fires ONLY ONE POST with the EXACT SAME `requestId`, total quota increment = 1!
        let transportB = ScriptedRecommendationTransport(initialState: initialBatch)
        var serverCompletedIds: Set<String> = []
        var serverQuotaB = 1
        var failFirstPost = true

        transportB.enqueueState([
            .success(initialBatch),          // initial loadState
            .failure(URLError(.notConnectedToInternet)), // immediate recovery after dropped POST
            .success(initialBatch),          // after app restart: loadState still sees old batch
            .success(initialBatch)           // retry pre-check `/state` before idempotent POST
        ])
        transportB.setGenerateHandler { requestId in
            if failFirstPost {
                failFirstPost = false
                throw URLError(.networkConnectionLost)
            }
            try? await Task.sleep(nanoseconds: 40_000_000)
            if !serverCompletedIds.contains(requestId) {
                serverCompletedIds.insert(requestId)
                serverQuotaB += 1
            }
            let done = self.makeTestRecState(items: [newItem], used: serverQuotaB, generationId: requestId)
            transportB.setFallbackState(done)
            return (200, done)
        }

        let coordBeforeRestart = FutureTimelineCoordinator(
            transport: transportB,
            attemptStore: prefs,
            ensureUserId: { "user-restart" },
            pollIntervalNanoseconds: 1_000_000,
            maxPollAttempts: 10,
            uuidGenerator: { "req-same-id-1" }
        )
        await coordBeforeRestart.loadState(locale: "ko")
        await coordBeforeRestart.requestGeneration(locale: "ko")

        // Previous batch preserved & pending requestId persisted
        XCTAssertEqual(coordBeforeRestart.state.items.map(\.name), ["기존 추천작"])
        XCTAssertTrue(coordBeforeRestart.hasPendingAttempt)
        XCTAssertNotNil(coordBeforeRestart.errorMessage)
        XCTAssertEqual(prefs.pendingRecommendationRequestId(userId: "user-restart", locale: "ko"), "req-same-id-1")

        // Simulate app restart with a brand-new coordinator instance sharing `prefs`
        let coordAfterRestart = FutureTimelineCoordinator(
            transport: transportB,
            attemptStore: prefs,
            ensureUserId: { "user-restart" },
            pollIntervalNanoseconds: 1_000_000,
            maxPollAttempts: 10,
            uuidGenerator: { "req-must-not-be-used" }
        )
        await coordAfterRestart.loadState(locale: "ko")
        XCTAssertEqual(coordAfterRestart.state.items.map(\.name), ["기존 추천작"])
        XCTAssertTrue(coordAfterRestart.hasPendingAttempt)

        // Double-tap retry concurrently
        async let tap1: Void = coordAfterRestart.requestGeneration(locale: "ko")
        async let tap2: Void = coordAfterRestart.requestGeneration(locale: "ko")
        _ = await (tap1, tap2)

        XCTAssertEqual(transportB.sentRequestIds, ["req-same-id-1", "req-same-id-1"])
        XCTAssertEqual(coordAfterRestart.state.items.map(\.name), ["새 추천작"])
        XCTAssertEqual(coordAfterRestart.state.quota.used, 2) // +1 total increment!
        XCTAssertFalse(coordAfterRestart.hasPendingAttempt)
        XCTAssertNil(coordAfterRestart.errorMessage)
    }

    func testFutureTimeline202PollingSurvivesTransientErrorsAndResumes() async {
        let (prefs, cleanup) = makeTestPrefs("polling")
        defer { cleanup() }

        let oldItem = RecommendationItem(name: "이전 작품", type: .movie, reason: "이전")
        let polledItem = RecommendationItem(name: "폴링 완료 작품", type: .book, reason: "차분한 산문")
        let initial = makeTestRecState(items: [oldItem], used: 1, generationId: "gen-1")
        let running = makeTestRecState(items: [oldItem], used: 1, generationId: "gen-1", generating: true)
        let finished = makeTestRecState(items: [polledItem], used: 2, generationId: "req-poll-2", generating: false)

        let transport = ScriptedRecommendationTransport(initialState: initial)
        transport.setGenerateHandler { _ in (202, running) }
        transport.enqueueState([
            .success(initial),
            .success(running),
            .failure(URLError(.networkConnectionLost)),
            .failure(URLError(.timedOut)),
            .success(running),
            .success(finished)
        ])

        let coordinator = FutureTimelineCoordinator(
            transport: transport,
            attemptStore: prefs,
            ensureUserId: { "user-poll" },
            pollIntervalNanoseconds: 1_000_000,
            maxPollAttempts: 10,
            maxConsecutivePollErrors: 4,
            uuidGenerator: { "req-poll-2" }
        )

        await coordinator.loadState(locale: "ko")
        await coordinator.requestGeneration(locale: "ko")

        XCTAssertEqual(coordinator.state.items.map(\.name), ["폴링 완료 작품"])
        XCTAssertEqual(coordinator.state.quota.used, 2)
        XCTAssertFalse(coordinator.isGenerating)
        XCTAssertFalse(coordinator.hasPendingAttempt)
        XCTAssertNil(coordinator.errorMessage)
    }

    func testFutureTimelineFailureAnd429PreservePreviousBatchWithZeroExtraQuota() async {
        let (prefs, cleanup) = makeTestPrefs("fail429")
        defer { cleanup() }

        let oldItem = RecommendationItem(name: "유지되어야 할 작품", type: .movie, reason: "이전 배치")
        let initial = makeTestRecState(items: [oldItem], used: 1, generationId: "gen-prev")
        let transport = ScriptedRecommendationTransport(initialState: initial)
        transport.setGenerateHandler { _ in
            throw ApiError(statusCode: 503, code: "unavailable", message: "Temporarily unavailable")
        }

        let coordinator = FutureTimelineCoordinator(
            transport: transport,
            attemptStore: prefs,
            ensureUserId: { "user-err" },
            pollIntervalNanoseconds: 1_000_000,
            maxPollAttempts: 5,
            uuidGenerator: { "req-fail-1" }
        )

        await coordinator.loadState(locale: "ko")
        await coordinator.requestGeneration(locale: "ko")

        // 503 failure: 0 extra quota, previous batch still visible, requestId kept for retry
        XCTAssertEqual(coordinator.state.items.map(\.name), ["유지되어야 할 작품"])
        XCTAssertEqual(coordinator.state.quota.used, 1)
        XCTAssertTrue(coordinator.hasPendingAttempt)
        XCTAssertNotNil(coordinator.errorMessage)

        // Now server returns 429 LIMIT_REACHED (with previous items intact and quota 3/3)
        let exhausted = makeTestRecState(items: [oldItem], used: 3, generationId: "gen-prev")
        transport.setFallbackState(exhausted)
        transport.setGenerateHandler { _ in (429, exhausted) }

        await coordinator.requestGeneration(locale: "ko")
        XCTAssertEqual(coordinator.state.items.map(\.name), ["유지되어야 할 작품"])
        XCTAssertEqual(coordinator.state.quota.used, 3)
        XCTAssertEqual(coordinator.state.quota.remaining, 0)
        XCTAssertFalse(coordinator.hasPendingAttempt)
        XCTAssertNotNil(coordinator.errorMessage)
    }

    func testFutureTimelineCrossLocaleQuotaIsolationNeverMarksOtherLanguageSuccess() async {
        let (prefs, cleanup) = makeTestPrefs("cross-locale")
        defer { cleanup() }

        let koOld = RecommendationItem(name: "한국어 기존 배치", type: .movie, reason: "ko")
        let koInitial = makeTestRecState(items: [koOld], used: 1, generationId: "ko-gen-1")
        let koRunning = makeTestRecState(items: [koOld], used: 1, generationId: "ko-gen-1", generating: true)
        // Another language (`en`) finished on the same account: `quota.used` rose from 1 -> 2,
        // `generating` became false, yet `ko`'s `generationId` stayed `ko-gen-1`!
        let koAfterEnFinished = makeTestRecState(items: [koOld], used: 2, generationId: "ko-gen-1", generating: false)

        let transport = ScriptedRecommendationTransport(initialState: koInitial)
        transport.setGenerateHandler { _ in (202, koRunning) }
        transport.enqueueState([
            .success(koInitial),
            .success(koAfterEnFinished)
        ])

        let coordinator = FutureTimelineCoordinator(
            transport: transport,
            attemptStore: prefs,
            ensureUserId: { "user-multi" },
            pollIntervalNanoseconds: 1_000_000,
            maxPollAttempts: 5,
            uuidGenerator: { "ko-req-2" }
        )

        await coordinator.loadState(locale: "ko")
        await coordinator.requestGeneration(locale: "ko")

        // MUST NOT treat `en`'s quota increment as `ko` generation success!
        XCTAssertEqual(coordinator.state.items.map(\.name), ["한국어 기존 배치"])
        XCTAssertEqual(coordinator.state.quota.used, 2)
        XCTAssertNotNil(coordinator.errorMessage)
        XCTAssertTrue(coordinator.hasPendingAttempt)
        XCTAssertEqual(prefs.pendingRecommendationRequestId(userId: "user-multi", locale: "ko"), "ko-req-2")
        XCTAssertNil(prefs.pendingRecommendationRequestId(userId: "user-multi", locale: "en"))

        // Verify per-locale storage isolation & cleanup on clearAccountSession
        prefs.setPendingRecommendationRequestId("en-req-9", userId: "user-multi", locale: "en")
        XCTAssertEqual(prefs.pendingRecommendationRequestId(userId: "user-multi", locale: "ko"), "ko-req-2")
        XCTAssertEqual(prefs.pendingRecommendationRequestId(userId: "user-multi", locale: "en"), "en-req-9")
        prefs.clearAccountSession()
        XCTAssertNil(prefs.pendingRecommendationRequestId(userId: "user-multi", locale: "ko"))
        XCTAssertNil(prefs.pendingRecommendationRequestId(userId: "user-multi", locale: "en"))
    }

    // MARK: - 13. Shared 2-Tier Poster Image Cache (Memory + Disk + In-Flight Deduplication)

    func testPosterImageCacheMemoryDiskAndInFlightDeduplication() async throws {
        final class PosterMockProtocol: URLProtocol {
            nonisolated(unsafe) static var requestCount = 0
            nonisolated(unsafe) static var pngData = Data()
            override class func canInit(with request: URLRequest) -> Bool { true }
            override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
            override func startLoading() {
                Self.requestCount += 1
                let resp = HTTPURLResponse(
                    url: request.url!,
                    statusCode: 200,
                    httpVersion: nil,
                    headerFields: ["Content-Type": "image/png"]
                )!
                let data = Self.pngData
                DispatchQueue.global().asyncAfter(deadline: .now() + 0.03) {
                    self.client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
                    self.client?.urlProtocol(self, didLoad: data)
                    self.client?.urlProtocolDidFinishLoading(self)
                }
            }
            override func stopLoading() {}
        }

        let renderer = UIGraphicsImageRenderer(size: CGSize(width: 16, height: 24))
        let samplePng = renderer.pngData { ctx in
            UIColor.systemOrange.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 16, height: 24))
        }
        PosterMockProtocol.requestCount = 0
        PosterMockProtocol.pngData = samplePng

        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [PosterMockProtocol.self]
        let mockSession = URLSession(configuration: config)

        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("poster_cache_test_\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let url = URL(string: "https://image.tmdb.org/t/p/w342/test_poster_1.jpg")!
        let cache1 = OttlinePosterImageCache(cacheDirectory: tempDir, session: mockSession)

        // 1. Concurrent requests deduplicate to 1 network fetch
        async let img1 = cache1.image(for: url)
        async let img2 = cache1.image(for: url)
        async let img3 = cache1.image(for: url)
        let (r1, r2, r3) = await (img1, img2, img3)
        XCTAssertNotNil(r1)
        XCTAssertNotNil(r2)
        XCTAssertNotNil(r3)
        XCTAssertEqual(PosterMockProtocol.requestCount, 1)

        // 2. Synchronous memory hit with 0 network calls
        XCTAssertNotNil(cache1.cachedImage(for: url))
        XCTAssertEqual(PosterMockProtocol.requestCount, 1)

        // 3. Simulated app restart (brand-new cache instance) hits persistent disk cache with 0 extra network calls
        let cache2 = OttlinePosterImageCache(cacheDirectory: tempDir, session: mockSession)
        XCTAssertNil(cache2.cachedImage(for: url))
        let diskHit = await cache2.image(for: url)
        XCTAssertNotNil(diskHit)
        XCTAssertEqual(PosterMockProtocol.requestCount, 1)
        XCTAssertNotNil(cache2.cachedImage(for: url))
    }

    // MARK: - 14. Server Account Deletion Failure Preservation & Success Clearing (`#163`)

    func testServerAccountDeletionPreservesDataOnErrorsAndClearsOn2xx() async throws {
        final class DeleteMockProtocol: URLProtocol {
            nonisolated(unsafe) static var mode: String = "http500"
            nonisolated(unsafe) static var deleteRequestCount: Int = 0
            nonisolated(unsafe) static var lastDeleteMethod: String?
            nonisolated(unsafe) static var lastDeletePath: String?

            override class func canInit(with request: URLRequest) -> Bool { true }
            override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

            override func startLoading() {
                let path = request.url?.path ?? ""
                if path == "/api/auth/account" {
                    Self.deleteRequestCount += 1
                    Self.lastDeleteMethod = request.httpMethod
                    Self.lastDeletePath = path
                }

                if Self.mode == "offline" {
                    client?.urlProtocol(self, didFailWithError: URLError(.notConnectedToInternet))
                    return
                }
                let status: Int
                let body: String
                if path != "/api/auth/account" {
                    status = 500
                    body = "{}"
                } else {
                    switch Self.mode {
                    case "http401":
                        status = 401
                        body = #"{"code":"unauthorized","message":"invalid device"}"#
                    case "http200":
                        status = 200
                        body = #"{"deleted":true}"#
                    case "http204":
                        status = 204
                        body = ""
                    default:
                        status = 500
                        body = #"{"code":"internal_error","message":"server failure"}"#
                    }
                }
                let resp = HTTPURLResponse(
                    url: request.url!,
                    statusCode: status,
                    httpVersion: nil,
                    headerFields: ["Content-Type": "application/json"]
                )!
                client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
                if !body.isEmpty {
                    client?.urlProtocol(self, didLoad: Data(body.utf8))
                }
                client?.urlProtocolDidFinishLoading(self)
            }

            override func stopLoading() {}
        }

        let suiteName = "ottline.test.delete.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }
        let tempDbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("test_delete_\(UUID().uuidString).db")
            .path

        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.test.delete.\(UUID().uuidString)"
        )
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [DeleteMockProtocol.self]
        let mockSession = URLSession(configuration: config)
        let deleteDb = OttlineDatabase(path: tempDbPath)
        defer {
            deleteDb.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: tempDbPath + suffix)
            }
        }
        let repo = OttlineRepository(
            db: deleteDb,
            prefs: prefs,
            api: OttlineApiClient(prefs: prefs, session: mockSession)
        )

        // Seed 1 local log while NOT connected to any server account
        _ = await repo.saveLogForTitle(
            candidateTitle: Title(id: "t-del-1", provider: .tmdb, providerId: "100", type: .movie, name: "보존되어야 할 영화"),
            draft: LogDraft(status: .done, note: "중요한 기록", watchedAt: "2026-11-22T10:00:00Z")
        )
        XCTAssertEqual(repo.logs.count, 1)

        // 1. Unlinked device -> `.notConnected`, 0 DELETE /api/auth/account calls, local log preserved
        DeleteMockProtocol.deleteRequestCount = 0
        let notConnectedKo = await repo.performServerAccountDeletion(locale: "ko")
        XCTAssertFalse(notConnectedKo.isSuccess)
        if case .notConnected(let msg) = notConnectedKo {
            XCTAssertTrue(msg.contains("연결된 서버 계정이 없어요"))
        } else {
            XCTFail("Expected .notConnected, got \(notConnectedKo)")
        }
        XCTAssertEqual(DeleteMockProtocol.deleteRequestCount, 0)
        XCTAssertEqual(repo.logs.count, 1)

        // Link mock server session
        prefs.saveAuth(
            userId: "u-del-1",
            deviceId: "d-del-1",
            pairingCode: "DEL12345",
            nickname: "밤산책",
            personaKey: .bookDrifter
        )

        // 2. HTTP 500 -> `.failed`, preserves local DB + auth + profile
        DeleteMockProtocol.mode = "http500"
        let err500Ko = await repo.performServerAccountDeletion(locale: "ko")
        XCTAssertFalse(err500Ko.isSuccess)
        XCTAssertTrue(err500Ko.message.contains("삭제하지 못했어요"))
        XCTAssertFalse(err500Ko.message.contains("모두 삭제했어요"))
        XCTAssertEqual(DeleteMockProtocol.lastDeleteMethod, "DELETE")
        XCTAssertEqual(DeleteMockProtocol.lastDeletePath, "/api/auth/account")
        XCTAssertEqual(DeleteMockProtocol.deleteRequestCount, 1)
        XCTAssertEqual(repo.logs.count, 1)
        XCTAssertEqual(prefs.snapshot.userId, "u-del-1")
        XCTAssertEqual(prefs.snapshot.deviceId, "d-del-1")
        XCTAssertEqual(prefs.snapshot.pairingCode, "DEL12345")
        XCTAssertEqual(prefs.snapshot.nickname, "밤산책")
        XCTAssertEqual(prefs.snapshot.personaKey, .bookDrifter)

        // 3. HTTP 401 -> `.failed` (EN), preserves local DB + auth
        DeleteMockProtocol.mode = "http401"
        let err401En = await repo.performServerAccountDeletion(locale: "en")
        XCTAssertFalse(err401En.isSuccess)
        XCTAssertTrue(err401En.message.contains("Couldn't delete server data"))
        XCTAssertEqual(repo.logs.count, 1)
        XCTAssertEqual(prefs.snapshot.userId, "u-del-1")

        // 4. Network offline -> `.failed`, preserves local DB + auth + outbox
        DeleteMockProtocol.mode = "offline"
        let errOffline = await repo.performServerAccountDeletion(locale: "ko")
        XCTAssertFalse(errOffline.isSuccess)
        XCTAssertEqual(repo.logs.count, 1)
        XCTAssertGreaterThan(repo.outboxCount, 0)
        XCTAssertEqual(prefs.snapshot.userId, "u-del-1")

        // 5. HTTP 200 -> `.deleted`, clears local DB, outbox, and auth session
        DeleteMockProtocol.mode = "http200"
        let ok200 = await repo.performServerAccountDeletion(locale: "ko")
        XCTAssertTrue(ok200.isSuccess)
        XCTAssertEqual(ok200.message, "서버 데이터를 모두 삭제했어요.")
        XCTAssertEqual(repo.logs.count, 0)
        XCTAssertEqual(repo.outboxCount, 0)
        XCTAssertNil(prefs.snapshot.userId)
        XCTAssertNil(prefs.snapshot.deviceId)
        XCTAssertNil(prefs.snapshot.pairingCode)
        XCTAssertNil(prefs.snapshot.nickname)
    }

    // MARK: - 15. Together Filter/Sort, Selection Continuity & Reaction Race Guard (`#22`, `#27`)

    func testTogetherFilterSortSelectionAndReactionRaceGuard() {
        let items = [
            DiscussionListItem(
                id: "d-movie-old",
                titleId: "t-1",
                titleName: "Interstellar",
                titleType: .movie,
                titleYear: 2014,
                commentCount: 12,
                createdAt: "2026-11-10T10:00:00Z"
            ),
            DiscussionListItem(
                id: "d-book-new",
                titleId: "t-2",
                titleName: "Project Hail Mary",
                titleType: .book,
                titleYear: 2021,
                commentCount: 3,
                createdAt: "2026-11-22T10:00:00Z"
            ),
            DiscussionListItem(
                id: "d-series-mid",
                titleId: "t-3",
                titleName: "The Bear",
                titleType: .series,
                titleYear: 2022,
                commentCount: 8,
                createdAt: "2026-11-18T10:00:00Z"
            )
        ]

        // Latest sort
        let latest = TogetherFilterSort.filterAndSort(items, selectedType: "all", searchQuery: "", sortBy: "latest")
        XCTAssertEqual(latest.map(\.id), ["d-book-new", "d-series-mid", "d-movie-old"])

        // Most comments sort
        let byComments = TogetherFilterSort.filterAndSort(items, selectedType: "all", searchQuery: "", sortBy: "comments")
        XCTAssertEqual(byComments.map(\.id), ["d-movie-old", "d-series-mid", "d-book-new"])

        // Type & search filter
        let bookOnly = TogetherFilterSort.filterAndSort(items, selectedType: "book", searchQuery: "hail", sortBy: "latest")
        XCTAssertEqual(bookOnly.map(\.id), ["d-book-new"])

        // Selection continuity
        XCTAssertEqual(
            TogetherFilterSort.resolveSelectedDiscussionId(currentId: "d-series-mid", initialId: nil, filtered: latest),
            "d-series-mid"
        )
        XCTAssertEqual(
            TogetherFilterSort.resolveSelectedDiscussionId(currentId: "d-series-mid", initialId: nil, filtered: bookOnly),
            "d-book-new"
        )
        XCTAssertEqual(
            TogetherFilterSort.resolveSelectedDiscussionId(currentId: "d-series-mid", initialId: "d-movie-old", filtered: latest),
            "d-movie-old"
        )

        // Reaction race guard: older fetch token invalidated by newer fetch or toggle mutation
        var guardState = TogetherReactionGuard()
        let load1 = guardState.beginLoad(for: "d-movie-old")
        let load2 = guardState.beginLoad(for: "d-movie-old")
        XCTAssertFalse(guardState.shouldApplyLoad(for: "d-movie-old", token: load1))
        XCTAssertTrue(guardState.shouldApplyLoad(for: "d-movie-old", token: load2))

        // Mutation (toggle) invalidates in-flight GET token
        guardState.markMutation(for: "d-movie-old")
        XCTAssertFalse(guardState.shouldApplyLoad(for: "d-movie-old", token: load2))
    }

    // MARK: - 16. 2026 Year-End Recap, Stateless Share Card & Continue-Series Deduplication (`#200`, `#207`)

    private final class YearEndMockURLProtocol: URLProtocol {
        struct CapturedRequest {
            let method: String
            let path: String
            let query: String?
            let headers: [String: String]
            let bodyText: String
            let httpShouldHandleCookies: Bool
        }

        nonisolated(unsafe) static var captured: [CapturedRequest] = []
        nonisolated(unsafe) static var reportStatus: (() -> Int)?

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        private static func readBody(from request: URLRequest) -> String {
            if let data = request.httpBody, let s = String(data: data, encoding: .utf8) {
                return s
            }
            if let stream = request.httpBodyStream {
                stream.open()
                defer { stream.close() }
                var data = Data()
                var buffer = [UInt8](repeating: 0, count: 4096)
                while stream.hasBytesAvailable {
                    let count = stream.read(&buffer, maxLength: buffer.count)
                    if count <= 0 { break }
                    data.append(buffer, count: count)
                }
                return String(data: data, encoding: .utf8) ?? ""
            }
            return ""
        }

        override func startLoading() {
            let url = request.url ?? URL(string: "https://ottline.app")!
            let headers = request.allHTTPHeaderFields ?? [:]
            let bodyText = Self.readBody(from: request)
            Self.captured.append(
                CapturedRequest(
                    method: request.httpMethod ?? "GET",
                    path: url.path,
                    query: url.query,
                    headers: headers,
                    bodyText: bodyText,
                    httpShouldHandleCookies: request.httpShouldHandleCookies
                )
            )

            if url.path.hasSuffix("/og/share-card") {
                let pngBytes = Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])
                let resp = HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: ["Content-Type": "image/png"])!
                client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: pngBytes)
                client?.urlProtocolDidFinishLoading(self)
                return
            }

            let reportJson = """
            {
              "totalLogs": 3,
              "thisMonthLogs": 1,
              "doneRatePct": 100,
              "ratingFillPct": 100,
              "noteFillPct": 33.3,
              "topType": "movie",
              "topPlace": "HOME",
              "topOccasion": "ALONE",
              "streakDays": 1,
              "longestStreakDays": 2,
              "previousWeekLogs": 1,
              "previousWeekPosters": [],
              "monthlyTopGenreCount": 0,
              "seasonalRecap": {
                "key": "2026-YEAR",
                "startDate": "2026-01-01",
                "endDate": "2026-12-03",
                "totalLogs": 3,
                "topType": "movie",
                "topPlace": "HOME",
                "topOccasion": "ALONE",
                "doneRatePct": 100,
                "noteFillPct": 33.3,
                "typeCounts": {"movie": 2, "series": 0, "book": 1},
                "posters": [
                  {
                    "titleId": "t-m1",
                    "title": "컨택트",
                    "titleType": "movie",
                    "posterUrl": "https://image.tmdb.org/t/p/w500/abc123.jpg",
                    "count": 2,
                    "lastLoggedAt": "2026-12-02T12:00:00Z"
                  }
                ]
              }
            }
            """.data(using: .utf8)!
            let statusCode = Self.reportStatus?() ?? 200
            let resp = HTTPURLResponse(url: url, statusCode: statusCode, httpVersion: nil, headerFields: ["Content-Type": "application/json"])!
            client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: reportJson)
            client?.urlProtocolDidFinishLoading(self)
        }

        override func stopLoading() {}
    }

    private func makeKstDate(_ year: Int, _ month: Int, _ day: Int, _ hour: Int = 0, _ minute: Int = 0, _ second: Int = 0) -> Date {
        var comps = DateComponents()
        comps.calendar = Calendar(identifier: .gregorian)
        comps.timeZone = RecordDate.kstTimeZone
        comps.year = year
        comps.month = month
        comps.day = day
        comps.hour = hour
        comps.minute = minute
        comps.second = second
        return Calendar(identifier: .gregorian).date(from: comps)!
    }

    func testYearEndRecapPeriodSummaryResolveAndSharePayload() throws {
        // 1. KST window boundaries
        XCTAssertNil(YearEndRecapBuilder.period(now: makeKstDate(2026, 11, 30, 23, 59, 59)))

        let dec1 = YearEndRecapBuilder.period(now: makeKstDate(2026, 12, 1, 0, 0, 0))
        XCTAssertEqual(dec1, YearEndRecapPeriod(startDate: "2026-01-01", endDate: "2026-12-01", isJanuary: false))

        let dec3 = YearEndRecapBuilder.period(now: makeKstDate(2026, 12, 3, 22, 30, 0))
        XCTAssertEqual(dec3, YearEndRecapPeriod(startDate: "2026-01-01", endDate: "2026-12-03", isJanuary: false))

        let jan5 = YearEndRecapBuilder.period(now: makeKstDate(2027, 1, 5, 12, 0, 0))
        XCTAssertEqual(jan5, YearEndRecapPeriod(startDate: "2026-01-01", endDate: "2026-12-31", isJanuary: true))

        XCTAssertNil(YearEndRecapBuilder.period(now: makeKstDate(2027, 1, 11, 0, 0, 0)))

        // 2. Empty & WISHLIST-only summary
        let period = try XCTUnwrap(dec3)
        let emptyResult = YearEndRecapBuilder.summarizeLogs([], period: period)
        XCTAssertNil(emptyResult.recap)
        XCTAssertFalse(emptyResult.hasWishlist)

        let wishlistLog = WatchLog(
            id: "log-wish",
            title: Title(id: "t-wish", type: .movie, name: "아직 안 본 영화"),
            status: .wishlist,
            watchedAt: "2026-12-02T10:00:00Z"
        )
        let wishOnly = YearEndRecapBuilder.summarizeLogs([wishlistLog], period: period)
        XCTAssertNil(wishOnly.recap)
        XCTAssertTrue(wishOnly.hasWishlist)
        XCTAssertEqual(YearEndRecapBuilder.recordIssue(for: wishlistLog, period: period), .wishlist)

        // 3. Record date issues (Jan 2027 vs 2025 vs valid 2026)
        let jan2027Log = WatchLog(
            id: "log-jan27",
            title: Title(id: "t-j27", type: .book, name: "새해 첫 책"),
            status: .done,
            watchedAt: "2027-01-02T09:00:00Z"
        )
        let y2025Log = WatchLog(
            id: "log-2025",
            title: Title(id: "t-2025", type: .movie, name: "작년 영화"),
            status: .done,
            watchedAt: "2025-12-20T09:00:00Z"
        )
        XCTAssertEqual(YearEndRecapBuilder.recordIssue(for: jan2027Log, period: try XCTUnwrap(jan5)), .newYear)
        XCTAssertEqual(YearEndRecapBuilder.recordIssue(for: y2025Log, period: period), .outsideYear)

        // 4. Multi-log ranking, dedup by titleId, status/year filtering, max 6 posters
        let logInProgress = WatchLog(
            id: "log-s1",
            title: Title(id: "t-series", type: .series, name: "더 베어", posterUrl: "https://image.tmdb.org/t/p/w500/bear.jpg"),
            status: .inProgress,
            rating: 5.0,
            watchedAt: "2026-12-01T10:00:00Z",
            place: .home,
            occasion: .alone
        )
        let logDoneHigh = WatchLog(
            id: "log-m1-a",
            title: Title(id: "t-m1", type: .movie, name: "컨택트", posterUrl: "https://image.tmdb.org/t/p/w342/arrival.jpg"),
            status: .done,
            rating: 4.5,
            note: "비공개 한줄평은 절대 공유 카드에 들어가면 안 된다",
            watchedAt: "2026-08-10T10:00:00Z",
            place: .home,
            occasion: .alone
        )
        let logDoneDuplicate = WatchLog(
            id: "log-m1-b",
            title: Title(id: "t-m1", type: .movie, name: "컨택트"),
            status: .done,
            rating: 2.0,
            watchedAt: "2026-11-20T10:00:00Z",
            place: .transit,
            occasion: .alone
        )
        let logBook = WatchLog(
            id: "log-b1",
            title: Title(
                id: "t-b1",
                type: .book,
                name: "프로젝트 헤일메리",
                posterUrl: "https://search1.kakaocdn.net/thumb/R120x174.q85/?fname=http%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F5991808%3Ftimestamp%3D20260101"
            ),
            status: .done,
            rating: 4.0,
            watchedAt: "2026-10-15T10:00:00Z",
            place: .cafe,
            occasion: .friends
        )

        let extraMovies = (2...7).map { idx in
            WatchLog(
                id: "log-m-\(idx)",
                title: Title(id: "t-m-\(idx)", type: .movie, name: "영화 \(idx)", posterUrl: "https://evil.example.com/p\(idx).jpg"),
                status: .done,
                rating: 3.0,
                watchedAt: String(format: "2026-05-%02dT10:00:00Z", idx)
            )
        }

        let summary = YearEndRecapBuilder.summarizeLogs(
            [wishlistLog, y2025Log, logInProgress, logDoneHigh, logDoneDuplicate, logBook] + extraMovies,
            period: period
        )
        XCTAssertTrue(summary.hasWishlist)
        let recap = try XCTUnwrap(summary.recap)
        XCTAssertEqual(recap.key, "2026-YEAR")
        XCTAssertEqual(recap.totalLogs, 10) // 2(m1) + 1(s1) + 1(b1) + 6(extra)
        XCTAssertEqual(recap.posters.count, 6) // capped at 6
        XCTAssertEqual(recap.posters.first?.titleId, "t-m1") // DONE + rating 4.5 beats IN_PROGRESS + 5.0
        XCTAssertEqual(recap.posters.first?.count, 2)
        XCTAssertEqual(recap.posters[1].titleId, "t-b1") // DONE + rating 4.0 is second
        XCTAssertEqual(recap.typeCounts?["movie"], 8)
        XCTAssertEqual(recap.typeCounts?["series"], 1)
        XCTAssertEqual(recap.typeCounts?["book"], 1)
        XCTAssertEqual(recap.topPlace, "HOME")
        XCTAssertEqual(recap.topOccasion, "ALONE")

        // 5. canonicalCoverUrl allowlist + Kakao fname unwrap + TMDB w780 rewrite
        XCTAssertEqual(
            YearEndRecapBuilder.canonicalCoverUrl("https://image.tmdb.org/t/p/w342/arrival.jpg"),
            "https://image.tmdb.org/t/p/w780/arrival.jpg"
        )
        XCTAssertEqual(
            YearEndRecapBuilder.canonicalCoverUrl(
                "https://search1.kakaocdn.net/thumb/R120x174.q85/?fname=http%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F5991808%3Ftimestamp%3D20260101"
            ),
            "https://t1.daumcdn.net/lbook/image/5991808?timestamp=20260101"
        )
        XCTAssertEqual(
            YearEndRecapBuilder.canonicalCoverUrl("http://books.google.com/books/content?id=abc_123&printsec=frontcover&img=1&zoom=5"),
            "https://books.google.com/books/content?id=abc_123&printsec=frontcover&img=1&zoom=1"
        )
        XCTAssertEqual(
            YearEndRecapBuilder.canonicalCoverUrl("https://shopping-phinf.pstatic.net/main_12345/12345.jpg"),
            "https://shopping-phinf.pstatic.net/main_12345/12345.jpg"
        )
        XCTAssertNil(YearEndRecapBuilder.canonicalCoverUrl("https://evil.example.com/poster.jpg"))
        XCTAssertNil(YearEndRecapBuilder.canonicalCoverUrl("https://user:pass@image.tmdb.org/t/p/w500/a.jpg"))
        XCTAssertNil(YearEndRecapBuilder.canonicalCoverUrl("file:///etc/passwd"))

        // 6. Share payload excludes moment by default and includes when toggled, with zero private data
        let payloadNoMoment = try XCTUnwrap(YearEndRecapBuilder.buildSharePayload(recap: recap, theme: .film, includeMoment: false))
        XCTAssertEqual(payloadNoMoment.cardType, "recap")
        XCTAssertEqual(payloadNoMoment.recapKind, "year-end")
        XCTAssertEqual(payloadNoMoment.recapKey, "2026-YEAR")
        XCTAssertEqual(payloadNoMoment.theme, "film")
        XCTAssertEqual(payloadNoMoment.format, "story")
        XCTAssertNil(payloadNoMoment.moment)
        XCTAssertEqual(payloadNoMoment.posterItems.first?.posterUrl, "https://image.tmdb.org/t/p/w780/arrival.jpg")
        XCTAssertEqual(payloadNoMoment.posterItems[1].posterUrl, "https://t1.daumcdn.net/lbook/image/5991808?timestamp=20260101")
        XCTAssertNil(payloadNoMoment.posterItems.last?.posterUrl) // evil.example.com stripped
        XCTAssertEqual(payloadNoMoment.typeCounts.values.reduce(0, +), payloadNoMoment.totalLogs)

        let payloadWithMoment = try XCTUnwrap(YearEndRecapBuilder.buildSharePayload(recap: recap, theme: .postcard, includeMoment: true))
        XCTAssertEqual(payloadWithMoment.theme, "postcard")
        XCTAssertEqual(payloadWithMoment.moment, YearEndShareMoment(place: "HOME", occasion: "ALONE"))

        // 7. resolveRecap: pendingSync prefers local; connected uses server when clean; offline falls back to local
        let serverRecap = SeasonalRecap(
            key: "2026-YEAR",
            startDate: period.startDate,
            endDate: period.endDate,
            totalLogs: 4,
            topType: "movie",
            topPlace: "HOME",
            topOccasion: "ALONE",
            posters: [SeasonalRecapPoster(titleId: "srv-1", title: "서버 영화", titleType: "movie", posterUrl: nil, count: 4)],
            typeCounts: ["movie": 4, "series": 0, "book": 0]
        )
        let serverReport = PersonalReport(totalLogs: 4, seasonalRecap: serverRecap)

        let resolvedClean: ResolvedYearEndRecap = YearEndRecapBuilder.resolveRecap(
            period: period,
            localLogs: [logDoneHigh],
            hasPendingSync: false,
            serverReport: serverReport
        )
        XCTAssertEqual(resolvedClean.source, YearEndRecapSource.server)
        XCTAssertEqual(resolvedClean.recap?.totalLogs, 4)

        let resolvedPending: ResolvedYearEndRecap = YearEndRecapBuilder.resolveRecap(
            period: period,
            localLogs: [logDoneHigh],
            hasPendingSync: true,
            serverReport: serverReport
        )
        XCTAssertEqual(resolvedPending.source, YearEndRecapSource.local)
        XCTAssertEqual(resolvedPending.recap?.totalLogs, 1)

        let resolvedOffline: ResolvedYearEndRecap = YearEndRecapBuilder.resolveRecap(
            period: period,
            localLogs: [logDoneHigh],
            hasPendingSync: false,
            serverReport: nil
        )
        XCTAssertEqual(resolvedOffline.source, YearEndRecapSource.local)
        XCTAssertEqual(resolvedOffline.recap?.totalLogs, 1)

        // 8. PersonalReportBuilder.merging keeps 2026-YEAR during campaign and clears outside window
        let mergedActive = PersonalReportBuilder.merging(remote: serverReport, localLogs: [logDoneHigh], now: makeKstDate(2026, 12, 3, 12, 0, 0))
        XCTAssertEqual(mergedActive.seasonalRecap?.key, "2026-YEAR")
        let mergedExpired = PersonalReportBuilder.merging(remote: serverReport, localLogs: [logDoneHigh], now: makeKstDate(2027, 1, 11, 0, 0, 0))
        XCTAssertNil(mergedExpired.seasonalRecap)

        // 9. #207 continueSeries deduplication: earlier IN_PROGRESS + newer DONE on same titleId -> nil
        let olderInProgress = WatchLog(
            id: "s-old",
            title: Title(id: "t-same-series", type: .series, name: "세브란스"),
            status: .inProgress,
            seasonNumber: 1,
            episodeNumber: 5,
            watchedAt: "2026-11-01T10:00:00Z"
        )
        let newerDone = WatchLog(
            id: "s-new",
            title: Title(id: "t-same-series", type: .series, name: "세브란스"),
            status: .done,
            seasonNumber: 1,
            episodeNumber: 9,
            watchedAt: "2026-11-10T10:00:00Z"
        )
        let dedupedReport = PersonalReportBuilder.buildFromLocalLogs([olderInProgress, newerDone])
        XCTAssertNil(dedupedReport.continueSeriesTitleId)

        let anotherInProgress = WatchLog(
            id: "s-active",
            title: Title(id: "t-other-series", type: .series, name: "더 베어"),
            status: .inProgress,
            seasonNumber: 2,
            episodeNumber: 3,
            watchedAt: "2026-11-05T10:00:00Z"
        )
        let nextActiveReport = PersonalReportBuilder.buildFromLocalLogs([olderInProgress, newerDone, anotherInProgress])
        XCTAssertEqual(nextActiveReport.continueSeriesTitleId, "t-other-series")
        XCTAssertEqual(nextActiveReport.continueSeriesSeasonNumber, 2)
        XCTAssertEqual(nextActiveReport.continueSeriesEpisodeNumber, 3)

        // 10. #187 iOS bundle Info.plist & localized InfoPlist.strings carry Spotlight keywords while keeping display name "ottline"
        let hostBundle = Bundle.main
        XCTAssertEqual(hostBundle.object(forInfoDictionaryKey: "CoreSpotlightContinuation") as? Bool, true)
        XCTAssertEqual(hostBundle.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String, "ottline")
        for lang in ["ko", "en"] {
            let stringsUrl = hostBundle.url(forResource: "InfoPlist", withExtension: "strings", subdirectory: nil, localization: lang)
            XCTAssertNotNil(stringsUrl, "Expected \(lang).lproj/InfoPlist.strings in iOS app bundle")
            if let stringsUrl, let dict = NSDictionary(contentsOf: stringsUrl) as? [String: String] {
                XCTAssertEqual(dict["CFBundleDisplayName"], "ottline")
                XCTAssertTrue((dict["MDItemKeywords"] ?? "").contains("오티티라인"))
                XCTAssertTrue((dict["MDItemKeywords"] ?? "").contains("오티티 라인"))
                XCTAssertTrue((dict["kMDItemKeywords"] ?? "").contains("오티티라인"))
            }
        }
    }

    func testYearEndRenderedImageRequiresMatchingStyleAndPrivacyChoice() {
        func request(
            theme: String = "film",
            moment: YearEndShareMoment? = nil,
            locale: String = "ko",
            attempt: Int = 1
        ) -> YearEndCardRenderRequest {
            .init(
                payload: .init(
                    theme: theme,
                    totalLogs: 1,
                    typeCounts: ["movie": 1],
                    posterItems: [.init(title: "Arrival", titleType: "movie", posterUrl: nil)],
                    moment: moment
                ),
                locale: locale,
                attempt: attempt
            )
        }
        let moment = YearEndShareMoment(place: "HOME", occasion: "ALONE")
        let withMoment = request(moment: moment)
        let old = ReportRequestResult(request: withMoment, value: Data([1]))
        XCTAssertEqual(old.value(for: withMoment), Data([1]))
        XCTAssertNil(old.value(for: request()))
        XCTAssertNil(old.value(for: request(theme: "postcard", moment: moment)))
        XCTAssertNil(old.value(for: request(moment: moment, locale: "en")))
        XCTAssertNil(old.value(for: request(moment: moment, attempt: 2)))
        XCTAssertNil(old.value(for: nil))

        let withoutMoment = request()
        let latest = ReportRequestResult(request: withoutMoment, value: Data([2]))
        XCTAssertEqual(latest.value(for: withoutMoment), Data([2]))
        XCTAssertNil(latest.value(for: withMoment))
    }

    func testStaleRemoteYearEndReportDoesNotMaskLocalRecords() throws {
        let period = try XCTUnwrap(YearEndRecapBuilder.period(now: makeKstDate(2026, 12, 3, 12)))
        let oldAccount = PersonalReportRequest.Account(userId: "user-a", deviceId: "device-a")
        let newAccount = PersonalReportRequest.Account(userId: "user-b", deviceId: "device-b")
        let kept = WatchLog(
            id: "kept",
            title: Title(id: "arrival", type: .movie, name: "Arrival"),
            status: .done,
            createdAt: "2026-12-01T00:00:00Z",
            watchedAt: "2026-12-01T00:00:00Z"
        )
        let removed = WatchLog(
            id: "removed",
            title: Title(id: "contact", type: .movie, name: "Contact"),
            status: .done,
            createdAt: "2026-12-02T00:00:00Z",
            watchedAt: "2026-12-02T00:00:00Z"
        )

        func request(_ account: PersonalReportRequest.Account, _ logs: [WatchLog], pending: Bool = false) -> PersonalReportRequest {
            .init(account: account, logs: logs, hasPendingSync: pending, recapPeriod: period, locale: "ko")
        }
        func resolve(
            _ result: ReportRequestResult<PersonalReportRequest, PersonalReport>,
            _ current: PersonalReportRequest
        ) -> ResolvedYearEndRecap {
            YearEndRecapBuilder.resolveRecap(
                period: period,
                localLogs: current.logs,
                hasPendingSync: current.hasPendingSync,
                serverReport: result.value(for: current)
            )
        }

        let initial = request(oldAccount, [kept, removed])
        let initialRecap = try XCTUnwrap(YearEndRecapBuilder.summarizeLogs(initial.logs, period: period).recap)
        let old = ReportRequestResult(
            request: initial,
            value: PersonalReport(totalLogs: 2, seasonalRecap: initialRecap)
        )
        XCTAssertEqual(resolve(old, initial).source, .server)

        let afterDeletion = request(oldAccount, [kept])
        XCTAssertEqual(resolve(old, afterDeletion).source, .local)
        XCTAssertEqual(resolve(old, afterDeletion).recap?.totalLogs, 1)
        let duringSync = request(oldAccount, [kept], pending: true)
        let duringSyncResult = ReportRequestResult(request: duringSync, value: old.value)
        XCTAssertNil(duringSyncResult.value(for: afterDeletion))
        XCTAssertEqual(resolve(duringSyncResult, afterDeletion).recap?.totalLogs, 1)

        let switched = request(newAccount, [])
        XCTAssertNil(resolve(old, switched).recap)
        let anonymous = PersonalReportRequest.Account(userId: nil, deviceId: nil)
        XCTAssertNil(resolve(old, request(anonymous, [])).recap)

        let firstSave = YearEndFirstSave(account: anonymous, logId: kept.id, notice: nil)
        XCTAssertTrue(firstSave.belongs(to: request(anonymous, [kept])))
        XCTAssertTrue(firstSave.belongs(to: request(newAccount, [kept])))
        XCTAssertFalse(firstSave.belongs(to: switched))
        let anotherAccountSave = YearEndFirstSave(account: oldAccount, logId: kept.id, notice: nil)
        XCTAssertFalse(anotherAccountSave.belongs(to: request(newAccount, [kept])))
    }

    func testRejectedReportForPreviousDeviceDoesNotRevokeCurrentSession() async throws {
        let suiteName = "ottline.test.report-auth.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }
        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.test.report-auth.\(UUID().uuidString)"
        )
        prefs.saveAuth(userId: "user-a", deviceId: "device-a", pairingCode: "CODEAAAA", nickname: nil)
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [YearEndMockURLProtocol.self]
        let session = URLSession(configuration: config)
        let api = OttlineApiClient(prefs: prefs, session: session)
        defer {
            YearEndMockURLProtocol.reportStatus = nil
            session.invalidateAndCancel()
            prefs.clearAccountSession()
        }

        var revocations = 0
        api.onAuthRevoked = { revocations += 1 }
        YearEndMockURLProtocol.reportStatus = {
            prefs.saveAuth(userId: "user-b", deviceId: "device-b", pairingCode: "CODEBBBB", nickname: nil)
            return 401
        }
        do {
            _ = try await api.getPersonalReport(recap: YearEndRecapBuilder.recapKey)
            XCTFail("Expected the previous request to be rejected")
        } catch let error as ApiError {
            XCTAssertEqual(error.statusCode, 401)
        }
        XCTAssertEqual(prefs.snapshot.userId, "user-b")
        XCTAssertEqual(prefs.snapshot.deviceId, "device-b")
        XCTAssertEqual(revocations, 0)

        YearEndMockURLProtocol.reportStatus = { 403 }
        do {
            _ = try await api.getPersonalReport(recap: YearEndRecapBuilder.recapKey)
            XCTFail("Expected the current request to be rejected")
        } catch let error as ApiError {
            XCTAssertEqual(error.statusCode, 403)
        }
        XCTAssertEqual(revocations, 1)
    }

    func testYearEndApiReportQueryAndStatelessShareCardPrivacy() async throws {
        let suiteName = "ottline.test.yearend.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.test.yearend.\(UUID().uuidString)"
        )
        prefs.saveAuth(
            userId: "u-secret-99",
            deviceId: "d-secret-88",
            pairingCode: "PAIR9999",
            nickname: "비공개닉네임",
            personaKey: nil
        )

        // Notice dismiss flag persistence
        XCTAssertFalse(prefs.isRecapNoticeDismissed(key: "2026-YEAR"))
        prefs.setRecapNoticeDismissed(key: "2026-YEAR", dismissed: true)
        XCTAssertTrue(prefs.isRecapNoticeDismissed(key: "2026-YEAR"))

        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [YearEndMockURLProtocol.self]
        let session = URLSession(configuration: config)
        YearEndMockURLProtocol.captured = []

        let api = OttlineApiClient(prefs: prefs, session: session)

        // 1. Authenticated personal report passes ?recap=2026-YEAR and identity headers
        let report = try await api.getPersonalReport(recap: YearEndRecapBuilder.recapKey)
        XCTAssertEqual(report.seasonalRecap?.key, "2026-YEAR")
        XCTAssertEqual(report.seasonalRecap?.typeCounts?["movie"], 2)
        XCTAssertEqual(report.seasonalRecap?.typeCounts?["book"], 1)

        let reportReq = try XCTUnwrap(YearEndMockURLProtocol.captured.last)
        XCTAssertEqual(reportReq.method, "GET")
        XCTAssertEqual(reportReq.path, "/api/nalytic/me/report")
        XCTAssertEqual(reportReq.query, "recap=2026-YEAR")
        XCTAssertEqual(reportReq.headers["X-User-Id"], "u-secret-99")
        XCTAssertEqual(reportReq.headers["X-Device-Id"], "d-secret-88")

        // 2. Stateless share card POSTs to /{ko|en}/og/share-card with ZERO identity headers/cookies/private fields
        let payload = YearEndShareCardPayload(
            theme: "film",
            totalLogs: 1,
            typeCounts: ["movie": 1, "series": 0, "book": 0],
            posterItems: [
                YearEndSharePosterItem(
                    title: "컨택트",
                    titleType: "movie",
                    posterUrl: "https://image.tmdb.org/t/p/w780/arrival.jpg"
                )
            ],
            moment: nil
        )

        let koPng = try await api.renderServerShareCard(payload, locale: "ko")
        XCTAssertGreaterThan(koPng.count, 4)
        let koReq = try XCTUnwrap(YearEndMockURLProtocol.captured.last)
        XCTAssertEqual(koReq.method, "POST")
        XCTAssertEqual(koReq.path, "/ko/og/share-card")
        XCTAssertEqual(koReq.headers["Accept"], "image/png")
        XCTAssertFalse(koReq.httpShouldHandleCookies)
        XCTAssertNil(koReq.headers["X-User-Id"])
        XCTAssertNil(koReq.headers["X-Device-Id"])
        XCTAssertNil(koReq.headers["X-Client-Id"])
        XCTAssertNil(koReq.headers["Authorization"])
        XCTAssertNil(koReq.headers["Cookie"])
        XCTAssertFalse(koReq.bodyText.contains("u-secret-99"))
        XCTAssertFalse(koReq.bodyText.contains("d-secret-88"))
        XCTAssertFalse(koReq.bodyText.contains("PAIR9999"))
        XCTAssertFalse(koReq.bodyText.contains("비공개닉네임"))
        XCTAssertFalse(koReq.bodyText.contains("\"note\""))

        _ = try await api.renderServerShareCard(payload, locale: "en")
        let enReq = try XCTUnwrap(YearEndMockURLProtocol.captured.last)
        XCTAssertEqual(enReq.path, "/en/og/share-card")
        XCTAssertNil(enReq.headers["X-User-Id"])
        XCTAssertNil(enReq.headers["X-Device-Id"])
        XCTAssertFalse(enReq.httpShouldHandleCookies)
    }
}

// MARK: - 17. Reinstall & Device-Change Recovery (#237)

fileprivate final class RecoveryMockURLProtocol: URLProtocol {
    struct Seen {
        let method: String
        let path: String
        let query: String?
        let headers: [String: String]
        let body: String
    }

    private static let lock = NSLock()
    nonisolated(unsafe) private static var _seen: [Seen] = []
    nonisolated(unsafe) static var offline = false
    nonisolated(unsafe) static var pullServerTime = "2026-12-06T10:00:00Z"
    nonisolated(unsafe) static var rejectLogIdsOnce: Set<String> = []
    nonisolated(unsafe) static var pairStatus = 200
    nonisolated(unsafe) static var pairUserId = "u-orig"
    nonisolated(unsafe) static var pairCounter = 0
    nonisolated(unsafe) static var revokedDeviceIds: Set<String> = []
    nonisolated(unsafe) static var devicesCount = 1
    nonisolated(unsafe) static var profilePairingCode: String? = "ORIGCODE"
    nonisolated(unsafe) static var pullTitlesJson = "[]"
    nonisolated(unsafe) static var pullLogsJson = "[]"
    nonisolated(unsafe) static var onFirstPushAttempt: (() -> Void)?

    static var seen: [Seen] { lock.withLock { _seen } }

    static func reset() {
        lock.withLock { _seen = [] }
        offline = false
        pullServerTime = "2026-12-06T10:00:00Z"
        rejectLogIdsOnce = []
        pairStatus = 200
        pairUserId = "u-orig"
        pairCounter = 0
        revokedDeviceIds = []
        devicesCount = 1
        profilePairingCode = "ORIGCODE"
        pullTitlesJson = "[]"
        pullLogsJson = "[]"
        onFirstPushAttempt = nil
    }

    static func requests(_ method: String, _ path: String) -> [Seen] {
        seen.filter { $0.method == method && $0.path == path }
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    private static func readBody(_ request: URLRequest) -> Data {
        if let data = request.httpBody { return data }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            if count <= 0 { break }
            data.append(buffer, count: count)
        }
        return data
    }

    override func startLoading() {
        let url = request.url ?? URL(string: "https://ottline.app")!
        let method = request.httpMethod ?? "GET"
        let headers = request.allHTTPHeaderFields ?? [:]
        let bodyData = Self.readBody(request)
        Self.lock.withLock {
            Self._seen.append(Seen(
                method: method,
                path: url.path,
                query: url.query,
                headers: headers,
                body: String(data: bodyData, encoding: .utf8) ?? ""
            ))
        }

        let isOffline = Self.offline
        if method == "POST", url.path == "/api/sync/push" {
            let hook: (() -> Void)? = Self.lock.withLock {
                let h = Self.onFirstPushAttempt
                Self.onFirstPushAttempt = nil
                return h
            }
            hook?()
        }

        if isOffline {
            client?.urlProtocol(self, didFailWithError: URLError(.notConnectedToInternet))
            return
        }

        var status = 200
        var body = "{}"
        if let did = headers["X-Device-Id"], Self.revokedDeviceIds.contains(did) {
            status = 401
            body = #"{"code":"device_revoked"}"#
        } else {
            switch (method, url.path) {
            case ("POST", "/api/auth/register"):
                body = #"{"userId":"u-anon-1","deviceId":"d-anon-1","pairingCode":"ANONCODE"}"#
            case ("POST", "/api/auth/pair"):
                if Self.pairStatus != 200 {
                    status = Self.pairStatus
                    body = #"{"code":"invalid_code"}"#
                } else {
                    let obj = (try? JSONSerialization.jsonObject(with: bodyData)) as? [String: Any]
                    let code = (obj?["code"] as? String) ?? "UNKNOWN"
                    Self.pairCounter += 1
                    body = #"{"userId":"\#(Self.pairUserId)","deviceId":"d-new-\#(Self.pairCounter)","pairingCode":"\#(code)","mergedLogsCount":0}"#
                }
            case ("POST", "/api/sync/push"):
                let obj = (try? JSONSerialization.jsonObject(with: bodyData)) as? [String: Any]
                let changes = obj?["changes"] as? [String: Any]
                let logIds = ((changes?["logs"] as? [[String: Any]]) ?? []).compactMap { $0["id"] as? String }
                let rejected = logIds.filter { Self.rejectLogIdsOnce.contains($0) }
                Self.rejectLogIdsOnce.subtract(rejected)
                let accepted = logIds.filter { !rejected.contains($0) }
                let payload: [String: Any] = [
                    "accepted": accepted,
                    "rejected": rejected.map { ["id": $0, "reason": "title_missing"] }
                ]
                body = String(data: (try? JSONSerialization.data(withJSONObject: payload)) ?? Data("{}".utf8), encoding: .utf8) ?? "{}"
            case ("GET", "/api/sync/pull"):
                body = #"{"serverTime":"\#(Self.pullServerTime)","changes":{"logs":\#(Self.pullLogsJson),"titles":\#(Self.pullTitlesJson)}}"#
            case ("GET", "/api/auth/profile"):
                let code = Self.profilePairingCode.map { "\"\($0)\"" } ?? "null"
                body = #"{"userId":"u-orig","pairingCode":\#(code)}"#
            case ("GET", "/api/auth/devices"):
                let items = (0..<Self.devicesCount).map { #"{"id":"dev-\#($0)","createdAt":"2026-12-01T00:00:00Z"}"# }
                body = "[\(items.joined(separator: ","))]"
            case ("DELETE", "/api/auth/account"):
                status = 204
                body = ""
            default:
                body = "{}"
            }
        }
        let resp = HTTPURLResponse(url: url, statusCode: status, httpVersion: nil, headerFields: ["Content-Type": "application/json"])!
        client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(body.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

/// One app install: its own settings + SQLite file, sharing the device's keychain vault.
fileprivate final class RecoveryInstall {
    let suiteName: String
    let defaults: UserDefaults
    let dbPath: String
    let vault: InMemoryRecoveryVaultStore
    let keychainService: String
    private var openedDatabases: [OttlineDatabase] = []

    init(
        suiteName: String,
        defaults: UserDefaults,
        dbPath: String,
        vault: InMemoryRecoveryVaultStore,
        keychainService: String
    ) {
        self.suiteName = suiteName
        self.defaults = defaults
        self.dbPath = dbPath
        self.vault = vault
        self.keychainService = keychainService
    }

    static func fresh(vault: InMemoryRecoveryVaultStore) -> RecoveryInstall {
        let suite = "ottline.test.recovery.\(UUID().uuidString)"
        return RecoveryInstall(
            suiteName: suite,
            defaults: UserDefaults(suiteName: suite)!,
            dbPath: FileManager.default.temporaryDirectory.appendingPathComponent("recovery_\(UUID().uuidString).db").path,
            vault: vault,
            keychainService: "app.ottline.test.recovery.\(UUID().uuidString)"
        )
    }

    func launch(hardwareId: String? = "hw-test-1") -> (repo: OttlineRepository, prefs: AppPreferences) {
        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: keychainService,
            vault: vault,
            hardwareIdProvider: { hardwareId }
        )
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [RecoveryMockURLProtocol.self]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))
        let db = OttlineDatabase(path: dbPath)
        openedDatabases.append(db)
        let repo = OttlineRepository(db: db, prefs: prefs, api: api)
        return (repo, prefs)
    }

    func cleanUp() {
        for db in openedDatabases {
            db.close()
        }
        openedDatabases.removeAll()
        defaults.removePersistentDomain(forName: suiteName)
        for suffix in ["", "-wal", "-shm"] {
            try? FileManager.default.removeItem(atPath: dbPath + suffix)
        }
    }
}

extension OttlineCoreTests {
    private func recoveryTitle(_ id: String) -> Title {
        Title(id: id, provider: .tmdb, providerId: "p-\(id)", type: .movie, name: "복구 테스트 \(id)")
    }

    private func settle(_ seconds: Double = 0.6) async {
        try? await Task.sleep(nanoseconds: UInt64(seconds * 1_000_000_000))
    }

    func testRecoveryVaultPayloadsAndPreferenceBoundaries() throws {
        // Strict serverTime validation for sync cursors
        XCTAssertTrue(RecordDate.isValidServerTimestamp("2026-12-06T10:00:00Z"))
        XCTAssertTrue(RecordDate.isValidServerTimestamp("2026-12-06T09:15:30.123456789Z"))
        XCTAssertTrue(RecordDate.isValidServerTimestamp("2026-12-06T18:15:30+09:00"))
        XCTAssertFalse(RecordDate.isValidServerTimestamp(nil))
        XCTAssertFalse(RecordDate.isValidServerTimestamp(""))
        XCTAssertFalse(RecordDate.isValidServerTimestamp("not-a-timestamp"))
        XCTAssertFalse(RecordDate.isValidServerTimestamp("2026-12-06"))
        XCTAssertFalse(RecordDate.isValidServerTimestamp("2026-02-30T10:00:00Z"))
        XCTAssertFalse(RecordDate.isValidServerTimestamp("2026-12-06T10:00:00"))

        // The cloud payload never carries a deviceId
        let cloudJson = String(data: try JSONEncoder().encode(AccountCloudVaultPayload(userId: "u1", pairingCode: "CODE0001")), encoding: .utf8) ?? ""
        XCTAssertFalse(cloudJson.contains("deviceId"))

        let vault = InMemoryRecoveryVaultStore()
        let install = RecoveryInstall.fresh(vault: vault)
        defer { install.cleanUp() }
        let prefs = AppPreferences(defaults: install.defaults, groupDefaults: nil, keychainService: install.keychainService, vault: vault)

        prefs.saveAuth(userId: "u1", deviceId: "d1", pairingCode: "CODE0001")
        XCTAssertEqual(vault.storedDeviceLocal?.userId, "u1")
        XCTAssertEqual(vault.storedDeviceLocal?.deviceId, "d1")
        XCTAssertEqual(vault.storedAccountCloud, AccountCloudVaultPayload(userId: "u1", pairingCode: "CODE0001", updatedAt: vault.storedAccountCloud?.updatedAt ?? ""))

        // A fresh anonymous account never overwrites another account's cloud key
        prefs.saveAuth(userId: "u2", deviceId: "d2", pairingCode: "CODE0002")
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u1")
        // Explicit user pairing may replace it
        prefs.saveAuth(userId: "u2", deviceId: "d2", pairingCode: "CODE0002", allowCloudOverwriteForDifferentUser: true)
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u2")

        // 'Reset local data': this device only, cloud key kept, silent restore suppressed
        prefs.performLocalDeviceReset()
        XCTAssertNil(vault.storedDeviceLocal)
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u2")
        XCTAssertNil(prefs.snapshot.userId)
        XCTAssertTrue(prefs.snapshot.localResetSuppressed)

        // Confirmed deletion only removes the deleted account's cloud key
        prefs.saveAuth(userId: "u3", deviceId: "d3", pairingCode: "CODE0003")
        XCTAssertFalse(prefs.snapshot.localResetSuppressed)
        prefs.purgeConfirmedDeletedAccount(deletedUserId: "u3")
        XCTAssertNil(vault.storedDeviceLocal)
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u2")
        prefs.saveAuth(userId: "u2", deviceId: "d2b", pairingCode: "CODE0002")
        prefs.purgeConfirmedDeletedAccount(deletedUserId: "u2")
        XCTAssertNil(vault.storedAccountCloud)

        // A revoked device stops using its credentials but keeps the cloud key
        prefs.saveAuth(userId: "u4", deviceId: "d4", pairingCode: "CODE0004")
        prefs.markAuthRevoked(userId: "u4", pairingCode: "CODE0004")
        XCTAssertNil(prefs.snapshot.userId)
        XCTAssertNil(vault.storedDeviceLocal)
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u4")
        XCTAssertEqual(prefs.snapshot.authRevokedUserId, "u4")
        XCTAssertEqual(prefs.snapshot.authRevokedPairingCode, "CODE0004")
    }

    func testSameDeviceReinstallRestoresSilentlyOfflineThenFullPull() async throws {
        RecoveryMockURLProtocol.reset()
        let vault = InMemoryRecoveryVaultStore()

        // Original install links the device and backfills the vault
        let original = RecoveryInstall.fresh(vault: vault)
        defer { original.cleanUp() }
        let (_, originalPrefs) = original.launch()
        originalPrefs.saveAuth(userId: "u-orig", deviceId: "d-orig", pairingCode: "ORIGCODE")

        // Delete + reinstall on the same device, first launch offline
        RecoveryMockURLProtocol.offline = true
        let reinstall = RecoveryInstall.fresh(vault: vault)
        defer { reinstall.cleanUp() }
        let (repo, prefs) = reinstall.launch()
        XCTAssertEqual(prefs.snapshot.userId, "u-orig")
        XCTAssertEqual(prefs.snapshot.deviceId, "d-orig")
        XCTAssertTrue(prefs.snapshot.pendingFullPull)
        XCTAssertNil(prefs.snapshot.lastSyncSince)
        XCTAssertNil(repo.recoveryPrompt)

        // Offline edit stays with the original account; no orphan account is created
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-off"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-off"
        )
        await settle()
        XCTAssertGreaterThan(repo.outboxCount, 0)
        XCTAssertEqual(prefs.snapshot.outboxOwnerUserId, "u-orig")
        XCTAssertTrue(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").isEmpty)
        XCTAssertTrue(prefs.snapshot.pendingFullPull)

        // Back online: push to the original account, then a since = null full pull completes recovery
        RecoveryMockURLProtocol.offline = false
        let ok = await repo.syncOutbox()
        XCTAssertTrue(ok)
        let push = try XCTUnwrap(RecoveryMockURLProtocol.requests("POST", "/api/sync/push").last)
        XCTAssertEqual(push.headers["X-User-Id"], "u-orig")
        XCTAssertEqual(push.headers["X-Device-Id"], "d-orig")
        let pull = try XCTUnwrap(RecoveryMockURLProtocol.requests("GET", "/api/sync/pull").last)
        XCTAssertFalse(pull.query?.contains("since=") ?? false)
        XCTAssertFalse(prefs.snapshot.pendingFullPull)
        XCTAssertEqual(prefs.snapshot.lastSyncSince, "2026-12-06T10:00:00Z")
        XCTAssertEqual(repo.outboxCount, 0)
        XCTAssertTrue(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").isEmpty)
    }

    func testUpdateBackfillAndTransferredSettingsNeverReuseDeviceId() async throws {
        RecoveryMockURLProtocol.reset()

        // 1. Pre-2.0.4 install updated in place: legacy ThisDeviceOnly items prove it is the same device
        let legacyVault = InMemoryRecoveryVaultStore(
            legacyIosPayload: LegacyIosCredentials(userId: "u-orig", deviceId: "d-orig", pairingCode: nil)
        )
        let updated = RecoveryInstall.fresh(vault: legacyVault)
        defer { updated.cleanUp() }
        updated.defaults.set("u-orig", forKey: "ottline.v2.user_id")
        updated.defaults.set("d-orig", forKey: "ottline.v2.device_id")
        let (updatedRepo, updatedPrefs) = updated.launch()
        XCTAssertEqual(updatedPrefs.snapshot.userId, "u-orig")
        XCTAssertEqual(updatedPrefs.snapshot.deviceId, "d-orig")
        XCTAssertEqual(legacyVault.storedDeviceLocal?.deviceId, "d-orig")
        XCTAssertNil(legacyVault.storedAccountCloud) // no connection code yet
        XCTAssertNil(updatedRepo.recoveryPrompt)

        // The missing code is backfilled from GET /api/auth/profile, then mirrored to the cloud key
        await updatedRepo.refreshRecoveryHealthIfNeeded()
        XCTAssertEqual(updatedPrefs.snapshot.pairingCode, "ORIGCODE")
        XCTAssertEqual(legacyVault.storedAccountCloud?.userId, "u-orig")
        XCTAssertEqual(legacyVault.storedAccountCloud?.pairingCode, "ORIGCODE")

        // 2. Settings restored onto another device (no keychain evidence) are quarantined
        RecoveryMockURLProtocol.reset()
        RecoveryMockURLProtocol.pairUserId = "u-x"
        let newDeviceVault = InMemoryRecoveryVaultStore()
        let transferred = RecoveryInstall.fresh(vault: newDeviceVault)
        defer { transferred.cleanUp() }
        transferred.defaults.set("u-x", forKey: "ottline.v2.user_id")
        transferred.defaults.set("d-x", forKey: "ottline.v2.device_id")
        transferred.defaults.set("CODEXXXX", forKey: "ottline.v2.pairing_code")
        let (repo, prefs) = transferred.launch()
        XCTAssertNil(prefs.snapshot.userId)
        XCTAssertNil(prefs.snapshot.deviceId)
        let prompt = try XCTUnwrap(repo.recoveryPrompt)
        XCTAssertEqual(prompt.source, .cloudNewDevice)
        XCTAssertEqual(prompt.candidateUserId, "u-x")
        XCTAssertTrue(repo.isBlockingAnonymousRegistration)

        // Edits made before the choice are held, never registered under a new anonymous account
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-hold"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-hold"
        )
        await settle(0.3)
        let blocked = await repo.syncOutbox()
        XCTAssertFalse(blocked)
        XCTAssertTrue(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").isEmpty)

        // 'Continue my timeline' pairs with `{ code }` only and receives a brand-new deviceId
        let confirmed = await repo.confirmRecoveryPrompt()
        XCTAssertTrue(confirmed)
        let pair = try XCTUnwrap(RecoveryMockURLProtocol.requests("POST", "/api/auth/pair").last)
        XCTAssertTrue(pair.body.contains("CODEXXXX"))
        XCTAssertFalse(pair.body.contains("oldUserId"))
        XCTAssertNil(pair.headers["X-User-Id"])
        XCTAssertNil(pair.headers["X-Device-Id"])
        XCTAssertEqual(prefs.snapshot.userId, "u-x")
        XCTAssertEqual(prefs.snapshot.deviceId, "d-new-1")
        XCTAssertNotEqual(prefs.snapshot.deviceId, "d-x")
        XCTAssertNil(repo.recoveryPrompt)
        XCTAssertEqual(repo.outboxCount, 0)
        let push = try XCTUnwrap(RecoveryMockURLProtocol.requests("POST", "/api/sync/push").last)
        XCTAssertEqual(push.headers["X-User-Id"], "u-x")
        XCTAssertTrue(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").isEmpty)
    }

    func testLockedVaultDefersRegistrationUntilReadable() async throws {
        RecoveryMockURLProtocol.reset()
        let vault = InMemoryRecoveryVaultStore(
            deviceLocal: DeviceLocalVaultPayload(userId: "u-orig", deviceId: "d-orig", pairingCode: "ORIGCODE")
        )
        vault.deviceLocalOverride = .temporarilyUnreadable(-25308)
        let install = RecoveryInstall.fresh(vault: vault)
        defer { install.cleanUp() }
        let (repo, prefs) = install.launch()
        XCTAssertTrue(prefs.snapshot.vaultReadDeferred)
        XCTAssertNil(prefs.snapshot.userId)

        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-lock"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-lock"
        )
        await settle(0.3)
        let blocked = await repo.syncOutbox()
        XCTAssertFalse(blocked)
        XCTAssertTrue(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").isEmpty)
        XCTAssertEqual(vault.storedDeviceLocal?.deviceId, "d-orig")

        // Once readable, the original account is restored and the buffered edit goes to it
        vault.deviceLocalOverride = nil
        let ok = await repo.syncOutbox()
        XCTAssertTrue(ok)
        XCTAssertFalse(prefs.snapshot.vaultReadDeferred)
        XCTAssertEqual(prefs.snapshot.userId, "u-orig")
        XCTAssertEqual(prefs.snapshot.deviceId, "d-orig")
        let push = try XCTUnwrap(RecoveryMockURLProtocol.requests("POST", "/api/sync/push").last)
        XCTAssertEqual(push.headers["X-User-Id"], "u-orig")
        XCTAssertEqual(repo.outboxCount, 0)
        XCTAssertTrue(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").isEmpty)
    }

    func testRecoveryCompletionRequiresAcceptedEditsAndValidServerTime() async throws {
        RecoveryMockURLProtocol.reset()
        let vault = InMemoryRecoveryVaultStore(
            deviceLocal: DeviceLocalVaultPayload(userId: "u-orig", deviceId: "d-orig", pairingCode: "ORIGCODE")
        )
        let install = RecoveryInstall.fresh(vault: vault)
        defer { install.cleanUp() }
        let (repo, prefs) = install.launch()
        XCTAssertTrue(prefs.snapshot.pendingFullPull)

        // 1. A `title_missing` rejection keeps recovery pending and the title queued for retry
        RecoveryMockURLProtocol.rejectLogIdsOnce = ["log-rej"]
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-rej"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-rej"
        )
        await settle()
        XCTAssertTrue(prefs.snapshot.pendingFullPull)
        XCTAssertNil(prefs.snapshot.lastSyncSince)
        XCTAssertNotNil(repo.db.getOutboxById("LOG:log-rej"))
        XCTAssertNotNil(repo.db.getOutboxById("TITLE:t-rej"))

        // The retry pushes the edit, then a since = null full pull with a valid time completes recovery
        let retried = await repo.syncOutbox()
        XCTAssertTrue(retried)
        let pull = try XCTUnwrap(RecoveryMockURLProtocol.requests("GET", "/api/sync/pull").last)
        XCTAssertFalse(pull.query?.contains("since=") ?? false)
        XCTAssertFalse(prefs.snapshot.pendingFullPull)
        XCTAssertEqual(prefs.snapshot.lastSyncSince, "2026-12-06T10:00:00Z")
        XCTAssertEqual(repo.outboxCount, 0)

        // 2. An invalid serverTime is never stored as the cursor during recovery
        prefs.setPendingFullPull(true)
        RecoveryMockURLProtocol.pullServerTime = "not-a-timestamp"
        let invalid = await repo.syncOutbox()
        XCTAssertFalse(invalid)
        XCTAssertNil(prefs.snapshot.lastSyncSince)
        XCTAssertTrue(prefs.snapshot.pendingFullPull)

        RecoveryMockURLProtocol.pullServerTime = "2026-12-06T11:00:00Z"
        let valid = await repo.syncOutbox()
        XCTAssertTrue(valid)
        XCTAssertFalse(prefs.snapshot.pendingFullPull)
        XCTAssertEqual(prefs.snapshot.lastSyncSince, "2026-12-06T11:00:00Z")
    }

    func testCloudPromptStartFreshKeepsCloudKeyAndRevokedDeviceIsNonDestructive() async throws {
        RecoveryMockURLProtocol.reset()
        // New Apple device: only the iCloud Keychain account key arrived
        let vault = InMemoryRecoveryVaultStore(
            accountCloud: AccountCloudVaultPayload(userId: "u-orig", pairingCode: "ORIGCODE")
        )
        let install = RecoveryInstall.fresh(vault: vault)
        defer { install.cleanUp() }
        let (repo, prefs) = install.launch()
        XCTAssertEqual(repo.recoveryPrompt?.source, .cloudNewDevice)
        XCTAssertEqual(repo.recoveryPrompt?.candidateUserId, "u-orig")

        // 'Start fresh on this device': the new anonymous account never overwrites the cloud key
        repo.startFreshFromRecoveryPrompt()
        XCTAssertNil(repo.recoveryPrompt)
        XCTAssertEqual(prefs.snapshot.dismissedCloudUserId, "u-orig")
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-fresh"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-fresh"
        )
        await settle()
        _ = await repo.syncOutbox()
        XCTAssertEqual(prefs.snapshot.userId, "u-anon-1")
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u-orig")
        XCTAssertEqual(vault.storedDeviceLocal?.userId, "u-anon-1")

        // Relaunching the same install does not ask again
        let (relaunched, _) = install.launch()
        XCTAssertNil(relaunched.recoveryPrompt)

        // The server unlinks this device: sync halts, records/outbox/cloud key are kept
        RecoveryMockURLProtocol.revokedDeviceIds = ["d-anon-1"]
        _ = await relaunched.saveLogForTitle(
            candidateTitle: recoveryTitle("t-revoked"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:30:00Z"),
            existingLogId: "log-revoked"
        )
        await settle()
        _ = await relaunched.syncOutbox()
        await settle(0.3)
        XCTAssertTrue(relaunched.isAuthRevokedPendingReconnect)
        XCTAssertEqual(relaunched.logs.count, 2)
        XCTAssertGreaterThan(relaunched.outboxCount, 0)
        XCTAssertEqual(relaunched.recoveryPrompt?.source, .authRevoked)
        XCTAssertNil(vault.storedDeviceLocal)
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u-orig")
        let registersBefore = RecoveryMockURLProtocol.requests("POST", "/api/auth/register").count

        // A rejected code keeps everything and asks for a manual code
        RecoveryMockURLProtocol.pairStatus = 404
        let rejected = await relaunched.confirmRecoveryPrompt()
        XCTAssertFalse(rejected)
        XCTAssertEqual(relaunched.recoveryPrompt?.errorKind, .invalidCode)
        XCTAssertEqual(relaunched.logs.count, 2)
        XCTAssertGreaterThan(relaunched.outboxCount, 0)

        // Reconnect: new deviceId, no account merge, pending edit delivered to the same account
        RecoveryMockURLProtocol.pairStatus = 200
        RecoveryMockURLProtocol.pairUserId = "u-anon-1"
        let reconnected = await relaunched.confirmRecoveryPrompt()
        XCTAssertTrue(reconnected)
        XCTAssertNil(relaunched.recoveryPrompt)
        XCTAssertFalse(relaunched.isAuthRevokedPendingReconnect)
        let pair = try XCTUnwrap(RecoveryMockURLProtocol.requests("POST", "/api/auth/pair").last)
        XCTAssertFalse(pair.body.contains("oldUserId"))
        XCTAssertEqual(RecoveryMockURLProtocol.pairCounter, 1)
        XCTAssertNotEqual(relaunched.prefs.snapshot.deviceId, "d-anon-1")
        XCTAssertEqual(relaunched.outboxCount, 0)
        XCTAssertEqual(relaunched.logs.count, 2)
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u-orig")
        XCTAssertEqual(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").count, registersBefore)
    }

    func testKeychainWriteFailureAfterDeviceIdUpdatePreservesRecordsHistoryAndOutbox() async throws {
        RecoveryMockURLProtocol.reset()
        let vault = InMemoryRecoveryVaultStore(
            deviceLocal: DeviceLocalVaultPayload(userId: "u-orig", deviceId: "d-old", pairingCode: "ORIGCODE"),
            accountCloud: AccountCloudVaultPayload(userId: "u-orig", pairingCode: "ORIGCODE")
        )
        let install = RecoveryInstall.fresh(vault: vault)
        defer { install.cleanUp() }
        install.defaults.set("u-orig", forKey: "ottline.v2.user_id")
        install.defaults.set("d-old", forKey: "ottline.v2.device_id")
        install.defaults.set("ORIGCODE", forKey: "ottline.v2.pairing_code")
        let (repo, prefs) = install.launch(hardwareId: "hw-same")

        // Create a record + revision history entry, sync it, then queue an unsent edit while offline
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-keep"),
            draft: LogDraft(status: .done, note: "first note", watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-keep"
        )
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-keep"),
            draft: LogDraft(status: .done, note: "updated note", watchedAt: "2026-12-06T09:05:00Z"),
            existingLogId: "log-keep"
        )
        await settle()
        XCTAssertFalse(repo.db.getHistoryForLog("log-keep").isEmpty)

        RecoveryMockURLProtocol.offline = true
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-unsent"),
            draft: LogDraft(status: .inProgress, note: "pending edit", watchedAt: "2026-12-06T10:00:00Z"),
            existingLogId: "log-unsent"
        )
        await settle(0.3)
        XCTAssertNotNil(repo.db.getOutboxById("LOG:log-unsent"))

        // Rotate deviceId for the same account while keychain write fails transiently:
        // UserDefaults moves to `d-new-1`, while `device_local` still holds stale `d-old`.
        vault.simulateDeviceLocalWriteFailure = true
        prefs.saveAuth(userId: "u-orig", deviceId: "d-new-1", pairingCode: "ORIGCODE")
        XCTAssertEqual(vault.storedDeviceLocal?.deviceId, "d-old")
        XCTAssertTrue(prefs.snapshot.vaultDeviceLocalPendingWrite)

        // Relaunch while keychain write STILL fails: session, records, history, and outbox are preserved
        let (relaunch1, prefs1) = install.launch(hardwareId: "hw-same")
        XCTAssertEqual(prefs1.snapshot.userId, "u-orig")
        XCTAssertEqual(prefs1.snapshot.deviceId, "d-new-1")
        XCTAssertTrue(prefs1.snapshot.vaultDeviceLocalPendingWrite)
        XCTAssertEqual(relaunch1.logs.count, 2)
        XCTAssertFalse(relaunch1.db.getHistoryForLog("log-keep").isEmpty)
        XCTAssertNotNil(relaunch1.db.getOutboxById("LOG:log-unsent"))
        XCTAssertNil(relaunch1.recoveryPrompt)

        // Once keychain writes succeed again, relaunch flushes `d-new-1` and sync pushes outbox under `d-new-1`
        vault.simulateDeviceLocalWriteFailure = false
        RecoveryMockURLProtocol.offline = false
        let (relaunch2, prefs2) = install.launch(hardwareId: "hw-same")
        XCTAssertEqual(prefs2.snapshot.deviceId, "d-new-1")
        XCTAssertEqual(vault.storedDeviceLocal?.deviceId, "d-new-1")
        XCTAssertFalse(prefs2.snapshot.vaultDeviceLocalPendingWrite)
        XCTAssertEqual(relaunch2.logs.count, 2)
        XCTAssertFalse(relaunch2.db.getHistoryForLog("log-keep").isEmpty)
        let synced = await relaunch2.syncOutbox()
        XCTAssertTrue(synced)
        XCTAssertEqual(relaunch2.outboxCount, 0)
        let push = try XCTUnwrap(RecoveryMockURLProtocol.requests("POST", "/api/sync/push").last)
        XCTAssertEqual(push.headers["X-Device-Id"], "d-new-1")

        // Cross-hardware check: copying defaults + DB to a different device (even with pendingWrite=true)
        // never reuses `d-new-1`, preserves records/history/outbox, and asks once via the cloud prompt.
        let otherVault = InMemoryRecoveryVaultStore()
        let copied = RecoveryInstall.fresh(vault: otherVault)
        defer { copied.cleanUp() }
        do {
            let copiedDb = OttlineDatabase(path: copied.dbPath)
            defer { copiedDb.close() }
            let keepTitle = recoveryTitle("t-keep")
            let unsentTitle = recoveryTitle("t-unsent")
            copiedDb.upsertTitle(keepTitle, updatedAt: "2026-12-06T09:05:00Z")
            copiedDb.upsertWatchLog(
                WatchLog(
                    id: "log-keep",
                    title: keepTitle,
                    status: .done,
                    note: "updated note",
                    createdAt: "2026-12-06T09:00:00Z",
                    watchedAt: "2026-12-06T09:05:00Z",
                    updatedAt: "2026-12-06T09:05:00Z"
                ),
                updatedAt: "2026-12-06T09:05:00Z",
                syncStatus: "SYNCED"
            )
            copiedDb.insertHistory(WatchLogHistoryItem(
                id: "hist-keep-1",
                logId: "log-keep",
                recordedAt: "2026-12-06T09:05:00Z",
                status: .done,
                note: "updated note",
                watchedAt: "2026-12-06T09:05:00Z"
            ))
            copiedDb.upsertTitle(unsentTitle, updatedAt: "2026-12-06T10:00:00Z")
            copiedDb.upsertWatchLog(
                WatchLog(
                    id: "log-unsent",
                    title: unsentTitle,
                    status: .inProgress,
                    note: "pending edit",
                    createdAt: "2026-12-06T10:00:00Z",
                    watchedAt: "2026-12-06T10:00:00Z",
                    updatedAt: "2026-12-06T10:00:00Z"
                ),
                updatedAt: "2026-12-06T10:00:00Z",
                syncStatus: "PENDING"
            )
            _ = copiedDb.enqueueOutbox(
                entityType: "LOG",
                entityId: "log-unsent",
                op: "UPSERT",
                payloadJson: "{}",
                updatedAt: "2026-12-06T10:00:00Z"
            )
        }
        copied.defaults.set("u-orig", forKey: "ottline.v2.user_id")
        copied.defaults.set("d-new-1", forKey: "ottline.v2.device_id")
        copied.defaults.set("ORIGCODE", forKey: "ottline.v2.pairing_code")
        copied.defaults.set(true, forKey: "ottline.v2.vault_device_local_pending_v1")
        copied.defaults.set("hw-same", forKey: "ottline.v2.bound_hardware_id_v1")
        let (otherRepo, otherPrefs) = copied.launch(hardwareId: "hw-different")
        XCTAssertNil(otherPrefs.snapshot.userId)
        XCTAssertNil(otherPrefs.snapshot.deviceId)
        XCTAssertEqual(otherRepo.logs.count, 2)
        XCTAssertFalse(otherRepo.db.getHistoryForLog("log-keep").isEmpty)
        XCTAssertNotNil(otherRepo.db.getOutboxById("LOG:log-unsent"))
        XCTAssertEqual(otherRepo.recoveryPrompt?.source, .cloudNewDevice)
        XCTAssertEqual(otherRepo.recoveryPrompt?.candidateUserId, "u-orig")
    }

    func testDeferredVaultReadWhenWritableNeverPersistsOrSyncsCopiedSession() async throws {
        RecoveryMockURLProtocol.reset()
        // Destination device where keychain READ fails transiently while keychain WRITE would succeed.
        let vault = InMemoryRecoveryVaultStore()
        vault.deviceLocalOverride = .temporarilyUnreadable(-25308)
        let install = RecoveryInstall.fresh(vault: vault)
        defer { install.cleanUp() }

        let seedDb: (String) -> Void = { path in
            let db = OttlineDatabase(path: path)
            defer { db.close() }
            let keepTitle = self.recoveryTitle("t-def-keep")
            let unsentTitle = self.recoveryTitle("t-def-unsent")
            db.upsertTitle(keepTitle, updatedAt: "2026-12-06T09:00:00Z")
            db.upsertWatchLog(
                WatchLog(
                    id: "log-def-keep",
                    title: keepTitle,
                    status: .done,
                    note: "kept note",
                    createdAt: "2026-12-06T09:00:00Z",
                    watchedAt: "2026-12-06T09:00:00Z",
                    updatedAt: "2026-12-06T09:00:00Z"
                ),
                updatedAt: "2026-12-06T09:00:00Z",
                syncStatus: "SYNCED"
            )
            db.insertHistory(WatchLogHistoryItem(
                id: "hist-def-1",
                logId: "log-def-keep",
                recordedAt: "2026-12-06T09:00:00Z",
                status: .done,
                note: "kept note",
                watchedAt: "2026-12-06T09:00:00Z"
            ))
            db.upsertTitle(unsentTitle, updatedAt: "2026-12-06T10:00:00Z")
            db.upsertWatchLog(
                WatchLog(
                    id: "log-def-unsent",
                    title: unsentTitle,
                    status: .inProgress,
                    note: "unsent edit",
                    createdAt: "2026-12-06T10:00:00Z",
                    watchedAt: "2026-12-06T10:00:00Z",
                    updatedAt: "2026-12-06T10:00:00Z"
                ),
                updatedAt: "2026-12-06T10:00:00Z",
                syncStatus: "PENDING"
            )
            _ = db.enqueueOutbox(
                entityType: "LOG",
                entityId: "log-def-unsent",
                op: "UPSERT",
                payloadJson: "{}",
                updatedAt: "2026-12-06T10:00:00Z"
            )
        }
        seedDb(install.dbPath)

        // Copied settings from another device (pending flags + missing hardware binding)
        install.defaults.set("u-copied", forKey: "ottline.v2.user_id")
        install.defaults.set("d-copied", forKey: "ottline.v2.device_id")
        install.defaults.set("COPYCODE", forKey: "ottline.v2.pairing_code")
        install.defaults.set(true, forKey: "ottline.v2.vault_device_local_pending_v1")
        install.defaults.set(true, forKey: "ottline.v2.vault_account_cloud_pending_v1")
        install.defaults.set(false, forKey: "ottline.v2.vault_backfill_completed_v1")

        let (repo, prefs) = install.launch(hardwareId: "hw-dest")
        XCTAssertTrue(prefs.snapshot.vaultReadDeferred)

        // Attempt retries, sync, health refresh, auth, and account deletion while read is deferred
        prefs.retryPendingVaultOperationsIfNeeded()
        let syncBlocked = await repo.syncOutbox()
        XCTAssertFalse(syncBlocked)
        await repo.refreshRecoveryHealthIfNeeded()
        do {
            _ = try await repo.ensureAuthenticated()
            XCTFail("Expected ensureAuthenticated to refuse while vaultReadDeferred is true")
        } catch {}
        let delOutcome = await repo.performServerAccountDeletion(locale: "ko")
        if case .failed = delOutcome {} else {
            XCTFail("Expected server account deletion to be blocked while vaultReadDeferred is true")
        }

        // Vaults, hardware binding, local records/history/outbox remain untouched, and no network call used `d-copied`
        XCTAssertEqual(vault.deviceLocalWriteCount, 0)
        XCTAssertEqual(vault.accountCloudWriteCount, 0)
        XCTAssertNil(vault.storedDeviceLocal)
        XCTAssertNil(vault.storedAccountCloud)
        XCTAssertNil(prefs.snapshot.boundHardwareId)
        XCTAssertEqual(repo.logs.count, 2)
        XCTAssertFalse(repo.db.getHistoryForLog("log-def-keep").isEmpty)
        XCTAssertNotNil(repo.db.getOutboxById("LOG:log-def-unsent"))
        XCTAssertTrue(RecoveryMockURLProtocol.seen.allSatisfy { $0.headers["X-Device-Id"] != "d-copied" })
        XCTAssertTrue(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").isEmpty)
        XCTAssertTrue(RecoveryMockURLProtocol.requests("DELETE", "/api/auth/account").isEmpty)

        // Once the vault becomes readable, copied session is quarantined (never persisted or synced) and prompts once
        vault.deviceLocalOverride = nil
        let stillBlocked = await repo.syncOutbox()
        XCTAssertFalse(stillBlocked)
        XCTAssertFalse(prefs.snapshot.vaultReadDeferred)
        XCTAssertNil(prefs.snapshot.userId)
        XCTAssertNil(prefs.snapshot.deviceId)
        XCTAssertNil(prefs.snapshot.boundHardwareId)
        XCTAssertEqual(vault.deviceLocalWriteCount, 0)
        XCTAssertNil(vault.storedDeviceLocal)
        XCTAssertEqual(repo.logs.count, 2)
        XCTAssertFalse(repo.db.getHistoryForLog("log-def-keep").isEmpty)
        XCTAssertNotNil(repo.db.getOutboxById("LOG:log-def-unsent"))
        XCTAssertEqual(repo.recoveryPrompt?.source, .cloudNewDevice)
        XCTAssertEqual(repo.recoveryPrompt?.candidateUserId, "u-copied")
        XCTAssertTrue(RecoveryMockURLProtocol.seen.allSatisfy { $0.headers["X-Device-Id"] != "d-copied" })

        // Same check when the copied settings carry ANOTHER device's boundHardwareId AND destination already has a device_local
        RecoveryMockURLProtocol.reset()
        let destVault = InMemoryRecoveryVaultStore(
            deviceLocal: DeviceLocalVaultPayload(userId: "u-dest-existing", deviceId: "d-dest-existing", pairingCode: "DESTCODE")
        )
        destVault.deviceLocalOverride = .temporarilyUnreadable(-25308)
        let install2 = RecoveryInstall.fresh(vault: destVault)
        defer { install2.cleanUp() }
        seedDb(install2.dbPath)
        install2.defaults.set("u-copied", forKey: "ottline.v2.user_id")
        install2.defaults.set("d-copied", forKey: "ottline.v2.device_id")
        install2.defaults.set("COPYCODE", forKey: "ottline.v2.pairing_code")
        install2.defaults.set(true, forKey: "ottline.v2.vault_device_local_pending_v1")
        install2.defaults.set("hw-source", forKey: "ottline.v2.bound_hardware_id_v1")

        let (repo2, prefs2) = install2.launch(hardwareId: "hw-dest")
        XCTAssertTrue(prefs2.snapshot.vaultReadDeferred)
        prefs2.retryPendingVaultOperationsIfNeeded()
        let syncBlocked2 = await repo2.syncOutbox()
        XCTAssertFalse(syncBlocked2)
        await repo2.refreshRecoveryHealthIfNeeded()
        XCTAssertEqual(destVault.deviceLocalWriteCount, 0)
        XCTAssertEqual(destVault.storedDeviceLocal?.deviceId, "d-dest-existing")
        XCTAssertEqual(prefs2.snapshot.boundHardwareId, "hw-source")
        XCTAssertTrue(RecoveryMockURLProtocol.seen.allSatisfy { $0.headers["X-Device-Id"] != "d-copied" })

        // After the vault unlocks, the user's transferred account still needs confirmation.
        destVault.deviceLocalOverride = nil
        let afterUnlock = await repo2.syncOutbox()
        XCTAssertFalse(afterUnlock)
        XCTAssertEqual(repo2.recoveryPrompt?.candidateUserId, "u-copied")
        RecoveryMockURLProtocol.reset()
        for legacyOnly in [false, true] {
            if legacyOnly {
                _ = destVault.deleteDeviceLocal()
                destVault.legacyIosPayload = LegacyIosCredentials(
                    userId: "u-dest-existing", deviceId: "d-dest-existing", pairingCode: "DESTCODE"
                )
            }
            let (reopened, stored) = install2.launch(hardwareId: "hw-dest")
            XCTAssertNil(stored.snapshot.userId)
            XCTAssertNil(stored.snapshot.deviceId)
            XCTAssertEqual(reopened.recoveryPrompt?.candidateUserId, "u-copied")
            XCTAssertEqual(reopened.recoveryPrompt?.pairingCode, "COPYCODE")
            let result = await reopened.syncOutbox()
            XCTAssertFalse(result)
            XCTAssertTrue(RecoveryMockURLProtocol.seen.isEmpty)
            XCTAssertEqual(reopened.logs.count, 2)
            XCTAssertEqual(reopened.db.getHistoryForLog("log-def-keep").first?.id, "hist-def-1")
            XCTAssertNotNil(reopened.db.getOutboxById("LOG:log-def-unsent"))
        }
    }

    func testLocalResetVsServerDeletionAndSingleDeviceReminder() async throws {
        RecoveryMockURLProtocol.reset()
        let vault = InMemoryRecoveryVaultStore()
        let install = RecoveryInstall.fresh(vault: vault)
        defer { install.cleanUp() }
        let (repo, prefs) = install.launch()
        prefs.saveAuth(userId: "u-orig", deviceId: "d-orig", pairingCode: "ORIGCODE")
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-keep"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-keep"
        )
        await settle()

        // One-time recovery card reminder for a single linked device
        RecoveryMockURLProtocol.devicesCount = 1
        await repo.refreshRecoveryHealthIfNeeded()
        XCTAssertTrue(repo.shouldShowSingleDeviceRecoveryReminder)
        repo.dismissSingleDeviceRecoveryReminder()
        XCTAssertFalse(repo.shouldShowSingleDeviceRecoveryReminder)
        XCTAssertTrue(prefs.snapshot.singleDeviceCodeReminderShown)

        // 'Reset local data' keeps the cloud key and does not silently restore on this install
        repo.resetLocalData()
        XCTAssertNil(vault.storedDeviceLocal)
        XCTAssertEqual(vault.storedAccountCloud?.userId, "u-orig")
        let (relaunched, relaunchedPrefs) = install.launch()
        XCTAssertNil(relaunchedPrefs.snapshot.userId)
        XCTAssertNil(relaunched.recoveryPrompt)
        XCTAssertTrue(relaunched.logs.isEmpty)

        // Unverified account state (revoked device): deletion is refused and local records are kept
        relaunchedPrefs.saveAuth(userId: "u-orig", deviceId: "d-orig2", pairingCode: "ORIGCODE")
        _ = await relaunched.saveLogForTitle(
            candidateTitle: recoveryTitle("t-unverified"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-unverified"
        )
        await settle()
        relaunchedPrefs.markAuthRevoked(userId: "u-orig", pairingCode: "ORIGCODE")
        let refused = await relaunched.performServerAccountDeletion(locale: "ko")
        XCTAssertFalse(refused.isSuccess)
        XCTAssertEqual(relaunched.logs.count, 1)
        XCTAssertTrue(RecoveryMockURLProtocol.requests("DELETE", "/api/auth/account").isEmpty)

        // Confirmed 2xx deletion clears local data and this account's cloud key
        relaunchedPrefs.saveAuth(userId: "u-orig", deviceId: "d-orig3", pairingCode: "ORIGCODE")
        let deleted = await relaunched.performServerAccountDeletion(locale: "en")
        XCTAssertTrue(deleted.isSuccess)
        XCTAssertEqual(RecoveryMockURLProtocol.requests("DELETE", "/api/auth/account").count, 1)
        XCTAssertTrue(relaunched.logs.isEmpty)
        XCTAssertNil(vault.storedDeviceLocal)
        XCTAssertNil(vault.storedAccountCloud)
    }

    func testCopyAlignmentBookReactionsRecoveryCardAndCsvBoundary() {
        // Book vs video reactions in KO and EN (#266)
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .book, locale: "ko"), "나도 읽었어요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .book, locale: "en"), "Read it too")
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .movie, locale: "ko"), "나도 봤어요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .movie, locale: "en"), "Watched it too")
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .series, locale: "ko"), "나도 봤어요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.done, titleType: .series, locale: "en"), "Watched it too")
        XCTAssertEqual(OttlineStrings.reactionLabel(.curious, titleType: .book, locale: "ko"), "궁금해요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.curious, titleType: .book, locale: "en"), "Curious")
        XCTAssertEqual(OttlineStrings.reactionLabel(.save, titleType: .book, locale: "ko"), "저장해둘래요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.save, titleType: .book, locale: "en"), "Save for later")
        XCTAssertEqual(OttlineStrings.reactionLabel(.save, titleType: .movie, locale: "ko"), "저장해둘래요")
        XCTAssertEqual(OttlineStrings.reactionLabel(.save, titleType: .movie, locale: "en"), "Save for later")

        // iOS recovery card renders valid 1080x1350 PNGs in KO and EN
        for locale in ["ko", "en"] {
            let img = CardExporter.renderRecoveryCardImage(pairingCode: "TESTCODE", nickname: "테스터", locale: locale)
            XCTAssertEqual(Int(img.size.width), 1080)
            XCTAssertEqual(Int(img.size.height), 1350)
            XCTAssertGreaterThan(img.pngData()?.count ?? 0, 1000)
        }

        // 11-column Apple CSV contract (#263/#277): preserves A..I, adds Date (J) and Feeling (K)
        let koCsv = CsvExporter.buildCsv([], locale: "ko")
        let enCsv = CsvExporter.buildCsv([], locale: "en")
        XCTAssertEqual(koCsv, "\u{FEFF}제목,유형,연도,상태,평점,플랫폼,장소,상황,메모,기록일,느낌")
        XCTAssertEqual(enCsv, "\u{FEFF}Title,Type,Year,Status,Rating,Platform,Place,Occasion,Note,Date,Feeling")
    }

    func testCsvExportContractColumnsNumericRatingAndFormulaInjection() async {
        // Check A..K columns, numeric E column, KO/EN feeling K column, and 6-char formula defense
        let logs: [WatchLog] = [
            WatchLog(
                id: "c1",
                title: Title(id: "t1", type: .movie, name: "=SUM(1,2)", year: 2024),
                status: .done,
                rating: 4.5,
                note: "+plus note",
                ott: "@netflix",
                watchedAt: "2026-12-08T12:00:00Z",
                place: .home,
                occasion: .alone
            ),
            WatchLog(
                id: "c2",
                title: Title(id: "t2", type: .book, name: "-minus book", year: 2023),
                status: .done,
                rating: 4.49,
                note: "\tlead tab",
                ott: "\r\ncarriage",
                watchedAt: "2026-12-07T03:00:00Z"
            ),
            WatchLog(
                id: "c3",
                title: Title(id: "t3", type: .series, name: "Normal Series"),
                status: .done,
                rating: 5.01,
                note: "out of range rating stays blank",
                watchedAt: "invalid-date"
            )
        ]

        let koCsv = CsvExporter.buildCsv(logs, locale: "ko")
        XCTAssertTrue(koCsv.hasPrefix("\u{FEFF}제목,유형,연도,상태,평점,플랫폼,장소,상황,메모,기록일,느낌\r\n"))
        XCTAssertFalse(koCsv.contains("'\(4.5)"))
        // Row 1: movie 4.5 -> E=4.5, K=최고예요, formula defense on Title/Platform/Note
        XCTAssertTrue(koCsv.contains("\"'=SUM(1,2)\",영화,2024,봤어요,4.5,'@netflix,집,혼자,'+plus note,2026-12-08,최고예요"))
        // Row 2: book 4.49 -> E=4.49, K=무난해요, tab and CRLF quoted + guarded
        XCTAssertTrue(koCsv.contains("'-minus book,책,2023,읽었어요,4.49,\"'\r\ncarriage\",,,\"'\tlead tab\",2026-12-07,무난해요"))
        // Row 3: rating 5.01 -> E="", K="", invalid watchedAt -> J=""
        XCTAssertTrue(koCsv.contains("Normal Series,시리즈,,봤어요,,,,,out of range rating stays blank,,"))

        let enCsv = CsvExporter.buildCsv(logs, locale: "en")
        XCTAssertTrue(enCsv.hasPrefix("\u{FEFF}Title,Type,Year,Status,Rating,Platform,Place,Occasion,Note,Date,Feeling\r\n"))
        XCTAssertTrue(enCsv.contains("\"'=SUM(1,2)\",Movie,2024,Watched,4.5,'@netflix,Home,Alone,'+plus note,2026-12-08,Excellent"))
        XCTAssertTrue(enCsv.contains("'-minus book,Book,2023,Read,4.49,\"'\r\ncarriage\",,,\"'\tlead tab\",2026-12-07,Not bad"))

        // Share card renders with 4.5 rating in both locales without crashing
        for loc in ["ko", "en"] {
            let shareImg = await CardExporter.renderShareCardImage(log: logs[0], ratio: .feed4x5, locale: loc)
            XCTAssertEqual(Int(shareImg.size.width), 1080)
            XCTAssertEqual(Int(shareImg.size.height), 1350)
        }
    }

    func testFeelingClearAndPreserveSyncContractOfflineChainedEditsAndPull() async throws {
        RecoveryMockURLProtocol.reset()
        let vault = InMemoryRecoveryVaultStore()
        let install = RecoveryInstall.fresh(vault: vault)
        defer { install.cleanUp() }
        let (repo, prefs) = install.launch()
        prefs.saveAuth(userId: "u-orig", deviceId: "d-dev-1", pairingCode: "ORIGCODE")

        let title = Title(id: "t-feel-1", provider: .tmdb, providerId: "tm-feel", type: .movie, name: "Feelings Sync Movie")
        let logId = "log-feel-1"

        // 1. Seed existing 4.5 rating (legacy score preserved cleanly)
        _ = await repo.saveLogForTitle(
            candidateTitle: title,
            draft: LogDraft(status: .done, rating: 4.5, note: "initial note", watchedAt: "2026-12-07T12:00:00Z", ratingIntent: .explicit),
            existingLogId: logId
        )
        await settle(0.3)
        _ = await repo.syncOutbox()
        XCTAssertEqual(repo.outboxCount, 0)

        // 2. Offline memo-only edit with `.preserveExisting` keeps 4.5 and omits rating & clearRating from outbox
        RecoveryMockURLProtocol.offline = true
        _ = await repo.saveLogForTitle(
            candidateTitle: title,
            draft: LogDraft(status: .done, rating: 4.5, note: "note without touching feeling", watchedAt: "2026-12-07T12:00:00Z", ratingIntent: .preserveExisting),
            existingLogId: logId
        )
        let preserveRow = try XCTUnwrap(repo.db.getOutboxById("LOG:\(logId)"))
        let preserveJson = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(preserveRow.payloadJson.utf8)) as? [String: Any])
        let preservePayload = try XCTUnwrap(preserveJson["payload"] as? [String: Any])
        XCTAssertNil(preservePayload["rating"])
        XCTAssertNil(preservePayload["clearRating"])
        XCTAssertEqual(repo.db.getWatchLogById(logId)?.log.rating, 4.5)
        let prevUpdatedMs = RecordDate.parseInstantMillis(preserveRow.updatedAt)

        // 3. Offline explicit clear emits `clearRating: true`, omits `rating`, updates local record & history to nil
        _ = await repo.saveLogForTitle(
            candidateTitle: title,
            draft: LogDraft(status: .done, rating: nil, note: "cleared feeling offline", watchedAt: "2026-12-07T12:00:00Z", ratingIntent: .explicit),
            existingLogId: logId
        )
        let clearedLogRow = try XCTUnwrap(repo.db.getWatchLogById(logId))
        XCTAssertNil(clearedLogRow.log.rating)
        let latestHistAfterClear = try XCTUnwrap(repo.db.getHistoryForLog(logId).first)
        XCTAssertNil(latestHistAfterClear.rating)

        let clearRow = try XCTUnwrap(repo.db.getOutboxById("LOG:\(logId)"))
        XCTAssertGreaterThan(RecordDate.parseInstantMillis(clearRow.updatedAt), prevUpdatedMs)
        let clearJson = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(clearRow.payloadJson.utf8)) as? [String: Any])
        let clearPayload = try XCTUnwrap(clearJson["payload"] as? [String: Any])
        XCTAssertNil(clearPayload["rating"])
        XCTAssertEqual(clearPayload["clearRating"] as? Bool, true)

        // 4. Follow-up offline non-feeling edit (`.preserveExisting`) preserves `clearRating: true` & advances updatedAt
        _ = await repo.saveLogForTitle(
            candidateTitle: title,
            draft: LogDraft(status: .done, rating: nil, note: "edited note while still offline", watchedAt: "2026-12-07T12:00:00Z", place: .home, ratingIntent: .preserveExisting),
            existingLogId: logId
        )
        let chainedRow = try XCTUnwrap(repo.db.getOutboxById("LOG:\(logId)"))
        XCTAssertGreaterThan(RecordDate.parseInstantMillis(chainedRow.updatedAt), RecordDate.parseInstantMillis(clearRow.updatedAt))
        let chainedJson = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(chainedRow.payloadJson.utf8)) as? [String: Any])
        let chainedPayload = try XCTUnwrap(chainedJson["payload"] as? [String: Any])
        XCTAssertNil(chainedPayload["rating"])
        XCTAssertEqual(chainedPayload["clearRating"] as? Bool, true)
        XCTAssertEqual(chainedPayload["note"] as? String, "edited note while still offline")
        XCTAssertNil(repo.db.getWatchLogById(logId)?.log.rating)

        // 5. Cold relaunch preserves pending clearRating and pushes it when online
        await settle(0.3)
        let (relaunchRepo, _) = install.launch()
        RecoveryMockURLProtocol.offline = false
        let pushedClear = await relaunchRepo.syncOutbox()
        XCTAssertTrue(pushedClear)
        XCTAssertEqual(relaunchRepo.outboxCount, 0)
        let pushReq = try XCTUnwrap(RecoveryMockURLProtocol.requests("POST", "/api/sync/push").last)
        XCTAssertTrue(pushReq.body.contains(#""clearRating":true"#))
        XCTAssertFalse(pushReq.body.contains(#""rating":"#))

        // 6. Explicit offline select (3.0) after an unpushed clear switches cleanly to `rating: 3` without `clearRating`
        RecoveryMockURLProtocol.offline = true
        _ = await relaunchRepo.saveLogForTitle(
            candidateTitle: title,
            draft: LogDraft(status: .done, rating: 3.0, note: "re-rated 3", watchedAt: "2026-12-07T12:00:00Z", ratingIntent: .explicit),
            existingLogId: logId
        )
        _ = await relaunchRepo.saveLogForTitle(
            candidateTitle: title,
            draft: LogDraft(status: .done, rating: nil, note: "then cleared before push", watchedAt: "2026-12-07T12:00:00Z", ratingIntent: .explicit),
            existingLogId: logId
        )
        _ = await relaunchRepo.saveLogForTitle(
            candidateTitle: title,
            draft: LogDraft(status: .done, rating: 3.0, note: "re-selected 3", watchedAt: "2026-12-07T12:00:00Z", ratingIntent: .explicit),
            existingLogId: logId
        )
        let reselectedRow = try XCTUnwrap(relaunchRepo.db.getOutboxById("LOG:\(logId)"))
        let reselectedJson = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(reselectedRow.payloadJson.utf8)) as? [String: Any])
        let reselectedPayload = try XCTUnwrap(reselectedJson["payload"] as? [String: Any])
        XCTAssertEqual(reselectedPayload["rating"] as? Double, 3.0)
        XCTAssertNil(reselectedPayload["clearRating"])

        // 7. Follow-up `.preserveExisting` carries forward pending `rating: 3.0` as well
        _ = await relaunchRepo.saveLogForTitle(
            candidateTitle: title,
            draft: LogDraft(status: .done, rating: 3.0, note: "follow-up note on 3.0", watchedAt: "2026-12-07T12:00:00Z", ratingIntent: .preserveExisting),
            existingLogId: logId
        )
        let follow3Row = try XCTUnwrap(relaunchRepo.db.getOutboxById("LOG:\(logId)"))
        let follow3Json = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(follow3Row.payloadJson.utf8)) as? [String: Any])
        let follow3Payload = try XCTUnwrap(follow3Json["payload"] as? [String: Any])
        XCTAssertEqual(follow3Payload["rating"] as? Double, 3.0)
        XCTAssertNil(follow3Payload["clearRating"])

        // 8. Second device pulling `"rating": null` clears its cached `4.5` locally
        RecoveryMockURLProtocol.reset()
        let dev2Install = RecoveryInstall.fresh(vault: InMemoryRecoveryVaultStore())
        defer { dev2Install.cleanUp() }
        let (dev2Repo, dev2Prefs) = dev2Install.launch()
        dev2Prefs.saveAuth(userId: "u-orig", deviceId: "d-dev-2", pairingCode: "ORIGCODE")
        dev2Repo.db.upsertTitle(title, updatedAt: "2026-12-07T12:00:00Z")
        dev2Repo.db.upsertWatchLog(
            WatchLog(id: logId, title: title, status: .done, rating: 4.5, note: "old cached 4.5", watchedAt: "2026-12-07T12:00:00Z"),
            updatedAt: "2026-12-07T12:00:00Z",
            syncStatus: "SYNCED"
        )
        RecoveryMockURLProtocol.pullServerTime = "2026-12-08T01:00:00Z"
        RecoveryMockURLProtocol.pullTitlesJson = #"[{"id":"t-feel-1","provider":"TMDB","providerId":"tm-feel","type":"MOVIE","name":"Feelings Sync Movie","updatedAt":"2026-12-08T01:00:00Z"}]"#
        RecoveryMockURLProtocol.pullLogsJson = #"[{"id":"log-feel-1","titleId":"t-feel-1","status":"DONE","rating":null,"note":"edited note while still offline","spoiler":false,"origin":"LOG","createdAt":"2026-12-07T12:00:00Z","watchedAt":"2026-12-07T12:00:00Z","updatedAt":"2026-12-08T01:00:00Z"}]"#
        let pulled = await dev2Repo.syncOutbox()
        XCTAssertTrue(pulled)
        let dev2Log = try XCTUnwrap(dev2Repo.db.getWatchLogById(logId)?.log)
        XCTAssertNil(dev2Log.rating)
        XCTAssertNil(RecordFeelings.resolveFeeling(rating: dev2Log.rating, isBook: false, locale: "ko"))
    }

    func testSyncOutboxCoalescesRetryRequestedDuringInFlightOfflineFailure() async throws {
        RecoveryMockURLProtocol.reset()
        let vault = InMemoryRecoveryVaultStore()

        let original = RecoveryInstall.fresh(vault: vault)
        defer { original.cleanUp() }
        let (_, originalPrefs) = original.launch()
        originalPrefs.saveAuth(userId: "u-orig", deviceId: "d-orig", pairingCode: "ORIGCODE")

        // Same-device reinstall launching offline with an in-flight push failure
        RecoveryMockURLProtocol.offline = true
        let reinstall = RecoveryInstall.fresh(vault: vault)
        defer { reinstall.cleanUp() }
        let (repo, prefs) = reinstall.launch()
        XCTAssertTrue(prefs.snapshot.pendingFullPull)

        let enteredOfflinePush = DispatchSemaphore(value: 0)
        let releaseOfflinePush = DispatchSemaphore(value: 0)
        defer {
            RecoveryMockURLProtocol.onFirstPushAttempt = nil
            releaseOfflinePush.signal()
        }
        RecoveryMockURLProtocol.onFirstPushAttempt = {
            enteredOfflinePush.signal()
            _ = releaseOfflinePush.wait(timeout: .now() + 5)
        }

        // Offline edit starts `triggerSyncAsync()` -> `syncOutbox()` while push is held in flight
        _ = await repo.saveLogForTitle(
            candidateTitle: recoveryTitle("t-race"),
            draft: LogDraft(status: .done, watchedAt: "2026-12-06T09:00:00Z"),
            existingLogId: "log-race"
        )

        let entered = await withCheckedContinuation { continuation in
            DispatchQueue.global(qos: .userInitiated).async {
                continuation.resume(returning: enteredOfflinePush.wait(timeout: .now() + 5) == .success)
            }
        }
        XCTAssertTrue(entered)

        // Restore connectivity and invoke `syncOutbox()` while the offline run is still in flight
        RecoveryMockURLProtocol.offline = false
        let onlineTask = Task { await repo.syncOutbox() }
        var attempts = 0
        while !repo.hasPendingSyncRetryForTesting && attempts < 200 {
            attempts += 1
            try await Task.sleep(nanoseconds: 10_000_000)
        }
        XCTAssertTrue(repo.hasPendingSyncRetryForTesting)

        // Let the offline attempt fail into `catch`: queued retry must NOT be dropped and waiter receives `true`
        releaseOfflinePush.signal()
        let ok = await onlineTask.value
        XCTAssertTrue(ok)
        let pushes = RecoveryMockURLProtocol.requests("POST", "/api/sync/push")
        XCTAssertEqual(pushes.count, 2)
        let push = try XCTUnwrap(pushes.last)
        XCTAssertEqual(push.headers["X-User-Id"], "u-orig")
        XCTAssertEqual(push.headers["X-Device-Id"], "d-orig")
        let pulls = RecoveryMockURLProtocol.requests("GET", "/api/sync/pull")
        XCTAssertEqual(pulls.count, 1)
        let pull = try XCTUnwrap(pulls.last)
        XCTAssertFalse(pull.query?.contains("since=") ?? false)
        XCTAssertFalse(prefs.snapshot.pendingFullPull)
        XCTAssertEqual(prefs.snapshot.lastSyncSince, "2026-12-06T10:00:00Z")
        XCTAssertEqual(repo.outboxCount, 0)
        XCTAssertTrue(RecoveryMockURLProtocol.requests("POST", "/api/auth/register").isEmpty)

        // Standalone offline failure with no queued retry must fail immediately without endless retrying
        RecoveryMockURLProtocol.offline = true
        let standaloneOffline = await repo.syncOutbox()
        XCTAssertFalse(standaloneOffline)
        XCTAssertEqual(repo.syncState.status, .failed)
    }
}
