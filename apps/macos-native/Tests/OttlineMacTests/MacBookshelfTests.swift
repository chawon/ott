import AppKit
import Foundation
import SwiftUI
import XCTest
@testable import OttlineCore
@testable import OttlineMacApp

private final class MacBookshelfMockURLProtocol: URLProtocol {
    private static let lock = NSLock()
    private static var _requestedBatches: [[String]] = []
    private static var _failSecondBatch = true
    private static var _failIsbns: Set<String> = []
    private static var _notFoundIsbns: Set<String> = []
    private static var _holdIsbn: String?
    private static var _heldDeliver: (() -> Void)?

    static func reset(
        failSecondBatch: Bool = false,
        failIsbns: Set<String> = [],
        notFoundIsbns: Set<String> = [],
        holdIsbn: String? = nil
    ) {
        lock.withLock {
            _requestedBatches = []
            _failSecondBatch = failSecondBatch
            _failIsbns = failIsbns
            _notFoundIsbns = notFoundIsbns
            _holdIsbn = holdIsbn
            _heldDeliver = nil
        }
    }

    static func setFailIsbns(_ isbns: Set<String>) {
        lock.withLock { _failIsbns = isbns }
    }

    static func setNotFoundIsbns(_ isbns: Set<String>) {
        lock.withLock { _notFoundIsbns = isbns }
    }

    static func setHoldIsbn(_ isbn: String?) {
        lock.withLock {
            _holdIsbn = isbn
            if isbn == nil { _heldDeliver = nil }
        }
    }

    static func releaseHeld() -> Bool {
        let deliver: (() -> Void)? = lock.withLock {
            let fn = _heldDeliver
            _heldDeliver = nil
            _holdIsbn = nil
            return fn
        }
        guard let deliver else { return false }
        DispatchQueue.global().async(execute: deliver)
        return true
    }

    static func requestedBatches() -> [[String]] {
        lock.withLock { _requestedBatches }
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let url = request.url!
        guard url.path.hasSuffix("/titles/book-classifications/resolve") else {
            let resp = HTTPURLResponse(
                url: url,
                statusCode: 503,
                httpVersion: nil,
                headerFields: ["Content-Type": "application/json"]
            )!
            client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: Data(#"{"error":"ignored_in_bookshelf_test"}"#.utf8))
            client?.urlProtocolDidFinishLoading(self)
            return
        }

        let bodyData = Self.readBody(from: request)
        let reqObj = (try? bodyData.flatMap { try JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
        let isbns = (reqObj["isbn13s"] as? [String]) ?? []

        let (batchIndex, shouldFail, shouldHold, notFoundSet): (Int, Bool, Bool, Set<String>) = Self.lock.withLock {
            let idx = Self._requestedBatches.count
            Self._requestedBatches.append(isbns)
            let fail = (Self._failSecondBatch && idx == 1) || !Self._failIsbns.isDisjoint(with: isbns)
            let hold = Self._holdIsbn.map { isbns.contains($0) } ?? false
            return (idx, fail, hold, Self._notFoundIsbns)
        }

        if shouldFail {
            let resp = HTTPURLResponse(
                url: url,
                statusCode: 503,
                httpVersion: nil,
                headerFields: ["Content-Type": "application/json"]
            )!
            client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: Data(#"{"error":"unavailable"}"#.utf8))
            client?.urlProtocolDidFinishLoading(self)
            return
        }

        let items: [[String: Any]] = isbns.enumerated().map { offset, isbn in
            if notFoundSet.contains(isbn) {
                return [
                    "isbn13": isbn,
                    "status": "NOT_FOUND",
                    "fetchedAt": "2026-12-26T12:00:00Z"
                ]
            }
            return [
                "isbn13": isbn,
                "status": "RESOLVED",
                "kdcCode": "\((offset + batchIndex) % 10)13.7",
                "kdcMajor": (offset + batchIndex) % 10,
                "fetchedAt": "2026-12-26T12:00:00Z"
            ]
        }
        let payload = (try? JSONSerialization.data(withJSONObject: ["items": items])) ?? Data(#"{"items":[]}"#.utf8)
        let resp = HTTPURLResponse(
            url: url,
            statusCode: 200,
            httpVersion: nil,
            headerFields: ["Content-Type": "application/json"]
        )!
        let deliver: () -> Void = { [weak self] in
            guard let self else { return }
            self.client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
            self.client?.urlProtocol(self, didLoad: payload)
            self.client?.urlProtocolDidFinishLoading(self)
        }
        if shouldHold {
            Self.lock.withLock {
                Self._heldDeliver = deliver
            }
        } else {
            deliver()
        }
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

final class MacBookshelfTests: XCTestCase {
    override func tearDown() {
        MacBookshelfMockURLProtocol.reset()
        super.tearDown()
    }

    private func makeValidIsbn13(index: Int) -> String {
        let prefix12 = String(format: "9788900%05d", index)
        let sum = prefix12.enumerated().reduce(0) { acc, pair in
            acc + (pair.element.wholeNumberValue ?? 0) * (pair.offset % 2 == 0 ? 1 : 3)
        }
        let check = (10 - (sum % 10)) % 10
        return "\(prefix12)\(check)"
    }

    @MainActor
    private func waitUntil(timeout: TimeInterval = 5.0, _ condition: () -> Bool) -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if condition() { return true }
            RunLoop.main.run(until: Date().addingTimeInterval(0.02))
        }
        return condition()
    }

    @MainActor
    private func waitUntilAsync(timeout: TimeInterval = 5.0, _ condition: () -> Bool) async -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            if condition() { return true }
            try? await Task.sleep(nanoseconds: 20_000_000)
        }
        return condition()
    }

    private func makeIsolatedRepo(prefix: String) -> (OttlineDatabase, OttlineRepository, () -> Void) {
        let suiteName = "ottline.mac.\(prefix).\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_\(prefix)_\(UUID().uuidString).db")
            .path
        let db = OttlineDatabase(path: dbPath)
        let prefs = AppPreferences(
            defaults: defaults,
            groupDefaults: nil,
            keychainService: "app.ottline.mac.\(prefix).\(UUID().uuidString)",
            vault: InMemoryRecoveryVaultStore(isAvailable: true)
        )
        prefs.setLocale("ko")
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MacBookshelfMockURLProtocol.self]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))
        let repo = OttlineRepository(db: db, prefs: prefs, api: api)
        let cleanup: () -> Void = {
            db.close()
            for suffix in ["", "-wal", "-shm"] {
                try? FileManager.default.removeItem(atPath: dbPath + suffix)
            }
            defaults.removePersistentDomain(forName: suiteName)
        }
        return (db, repo, cleanup)
    }

    func testBookshelfIsbnValidationConversionAndUnclassifiedShelfVisibility() {
        XCTAssertTrue(BookshelfBuilder.isValidIsbn13("9788936434120"))
        XCTAssertFalse(BookshelfBuilder.isValidIsbn13("9788936434129"))
        XCTAssertNil(BookshelfBuilder.normalizeIsbn13("9788936434129"))
        XCTAssertEqual(BookshelfBuilder.normalizeIsbn13("8936434128 9788936434120"), "9788936434120")

        XCTAssertTrue(BookshelfBuilder.isValidIsbn10("8936434128"))
        XCTAssertFalse(BookshelfBuilder.isValidIsbn10("8936434129"))
        XCTAssertEqual(BookshelfBuilder.isbn10ToIsbn13("8936434128"), "9788936434120")

        let bookWithIsbn10Only = Title(
            id: "mac-b-10",
            provider: .kakao,
            providerId: "8936434128",
            type: .book,
            name: "ISBN-10 도서",
            isbn10: "8936434128"
        )
        XCTAssertEqual(BookshelfBuilder.normalizeBookIsbn13(bookWithIsbn10Only), "9788936434120")

        let bookWithoutIsbn = Title(
            id: "mac-b-none",
            provider: .local,
            providerId: "local-1",
            type: .book,
            name: "미분류 도서"
        )
        let logs = [
            WatchLog(id: "l-1", title: bookWithIsbn10Only, status: .done, watchedAt: "2026-12-20T01:00:00Z"),
            WatchLog(id: "l-2", title: bookWithoutIsbn, status: .done, watchedAt: "2026-12-21T01:00:00Z")
        ]

        // Empty classification cache must still surface all books in unclassified shelf
        let (shelves, unclassified) = BookshelfBuilder.buildShelfGrid(logs: logs, classificationsByIsbn: [:])
        let totalBooks = shelves.reduce(0) { $0 + $1.books.count } + unclassified.count
        XCTAssertEqual(shelves.count, 10)
        XCTAssertTrue(shelves.allSatisfy { $0.books.isEmpty })
        XCTAssertEqual(unclassified.count, 2)
        XCTAssertEqual(totalBooks, 2)
    }

    func testClassificationPrefetchKeyDistinguishesIsbnSetChangesAndIgnoresOrderOrDuplicates() {
        let isbnA = makeValidIsbn13(index: 101)
        let isbnB = makeValidIsbn13(index: 102)
        let bookA = Title(id: "bk-a", provider: .kakao, providerId: isbnA, type: .book, name: "도서 A", isbn13: isbnA)
        let bookB = Title(id: "bk-b", provider: .kakao, providerId: isbnB, type: .book, name: "도서 B", isbn13: isbnB)
        let bookIsbn10 = Title(id: "bk-10", provider: .kakao, providerId: "8936434128", type: .book, name: "ISBN-10", isbn10: "8936434128")
        let bookIsbn13 = Title(id: "bk-13", provider: .kakao, providerId: "9788936434120", type: .book, name: "ISBN-13", isbn13: "9788936434120")
        let invalidBook = Title(id: "bk-bad", provider: .kakao, providerId: "9788936434129", type: .book, name: "오류 ISBN", isbn13: "9788936434129")
        let movie = Title(id: "mv-1", provider: .tmdb, providerId: "1234", type: .movie, name: "영화")

        // Same count (1 book / 1 ISBN) with different ISBN must yield different keys
        XCTAssertNotEqual(
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookA]),
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookB])
        )
        // Reordering and duplicates must stay invariant
        XCTAssertEqual(
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookA, bookB]),
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookB, bookA])
        )
        XCTAssertEqual(
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookA]),
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookA, bookA])
        )
        // Equivalent ISBN-10 and ISBN-13 normalize to the same key
        XCTAssertEqual(
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookIsbn10]),
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookIsbn13])
        )
        // Locale distinguishes keys; invalid ISBNs and non-book titles are ignored
        XCTAssertNotEqual(
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookA]),
            BookshelfBuilder.classificationPrefetchKey(locale: "en", titles: [bookA])
        )
        XCTAssertEqual(
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookA, invalidBook, movie]),
            BookshelfBuilder.classificationPrefetchKey(locale: "ko", titles: [bookA])
        )
    }

    func testEnsureBookClassificationsCachedFiltersInvalidIsbnAndPreservesFirstBatchOnPartialFailure() async {
        let (db, repo, cleanup) = makeIsolatedRepo(prefix: "shelf")
        defer { cleanup() }
        MacBookshelfMockURLProtocol.reset(failSecondBatch: true)

        var titles: [Title] = (0..<60).map { idx in
            let isbn = makeValidIsbn13(index: idx)
            return Title(id: "bt-\(idx)", provider: .kakao, providerId: isbn, type: .book, name: "도서 \(idx)", isbn13: isbn)
        }
        // Invalid check-digit ISBN-13 must be skipped so it never causes a 400 on the batch
        let invalidIsbn = "9788936434129"
        titles.append(Title(id: "bt-bad", provider: .kakao, providerId: invalidIsbn, type: .book, name: "잘못된 ISBN", isbn13: invalidIsbn))

        await repo.ensureBookClassificationsCached(titles: titles)

        let batches = MacBookshelfMockURLProtocol.requestedBatches()
        XCTAssertEqual(batches.count, 2)
        XCTAssertEqual(batches[0].count, 50)
        XCTAssertEqual(batches[1].count, 10)
        XCTAssertFalse(batches.flatMap { $0 }.contains(invalidIsbn))

        // First chunk (50 books) must remain persisted and visible even though chunk 2 returned 503
        XCTAssertEqual(db.getAllBookClassifications().count, 50)
        XCTAssertEqual(repo.bookClassifications.count, 50)
        for isbn in batches[0] {
            XCTAssertEqual(repo.bookClassifications[isbn]?.status, "RESOLVED")
        }
        for isbn in batches[1] {
            XCTAssertNil(repo.bookClassifications[isbn])
        }
    }

    @MainActor
    func testMacBookshelfViewRefetchesOnSameCountIsbnReplacementAndSkipsUncachedReorder() async {
        let (db, repo, cleanup) = makeIsolatedRepo(prefix: "shelf_view")
        defer { cleanup() }
        MacBookshelfMockURLProtocol.reset()

        let isbnA = makeValidIsbn13(index: 201)
        let isbnB = makeValidIsbn13(index: 202)
        let isbnU1 = makeValidIsbn13(index: 203)
        let isbnU2 = makeValidIsbn13(index: 204)
        let isbnN1 = makeValidIsbn13(index: 205)

        let bookA = Title(id: "mbv-a", provider: .kakao, providerId: isbnA, type: .book, name: "도서 A", isbn13: isbnA)
        let bookB = Title(id: "mbv-b", provider: .kakao, providerId: isbnB, type: .book, name: "도서 B", isbn13: isbnB)
        let logA = WatchLog(id: "ml-a", title: bookA, status: .done, watchedAt: "2026-12-20T01:00:00Z")
        let logB = WatchLog(id: "ml-b", title: bookB, status: .done, watchedAt: "2026-12-20T02:00:00Z")

        db.upsertWatchLog(logA)
        repo.reloadFromLocalDb(notifyCalendar: false)

        let hostView = MacBookshelfView(
            repository: repo,
            initialKdcMajor: nil,
            onBack: {},
            onOpenTitleDetail: { _ in },
            onOpenQuickRecordBook: {}
        )
        .environment(\.ottlinePalette, OttlinePalette.light)
        .environment(\.appLocale, "ko")

        let hosting = NSHostingView(rootView: hostView)
        hosting.frame = NSRect(x: 0, y: 0, width: 1100, height: 800)
        // Use deferred offscreen NSWindow without orderBack/orderOut so macos-15-intel CI never triggers Metal assertions.
        let window = NSWindow(
            contentRect: NSRect(x: 0, y: 0, width: 1100, height: 800),
            styleMask: [.titled, .closable, .resizable],
            backing: .buffered,
            defer: true
        )
        window.contentView = hosting
        defer { withExtendedLifetime(window) {} }

        hosting.layoutSubtreeIfNeeded()
        let resolvedA = await waitUntilAsync {
            MacBookshelfMockURLProtocol.requestedBatches().contains(where: { Set($0) == [isbnA] })
                && repo.bookClassifications[isbnA]?.status == "RESOLVED"
        }
        XCTAssertTrue(resolvedA, "Expected MacBookshelfView to auto-resolve isbnA")

        // Replace 1 book A with 1 book B while holding B's network response
        MacBookshelfMockURLProtocol.setHoldIsbn(isbnB)
        db.upsertWatchLog(logA, deletedAt: "2026-12-25T12:00:00Z")
        db.upsertWatchLog(logB)
        repo.reloadFromLocalDb(notifyCalendar: false)
        XCTAssertEqual(repo.logs.count, 1)

        let requestedB = await waitUntilAsync {
            MacBookshelfMockURLProtocol.requestedBatches().contains(where: { Set($0) == [isbnB] })
        }
        XCTAssertTrue(requestedB, "Expected MacBookshelfView to trigger a new fetch for isbnB even with identical 1-book count")

        // Before isbnB resolves, book B must remain visible in unclassified shelf
        let (pendingShelves, pendingUnclassified) = BookshelfBuilder.buildShelfGrid(
            logs: repo.logs,
            classificationsByIsbn: repo.bookClassifications
        )
        XCTAssertEqual(pendingUnclassified.count, 1)
        XCTAssertEqual(pendingUnclassified.first?.representativeLog.title.id, bookB.id)
        XCTAssertEqual(pendingShelves.reduce(0) { $0 + $1.books.count } + pendingUnclassified.count, 1)

        XCTAssertTrue(MacBookshelfMockURLProtocol.releaseHeld())
        let resolvedB = await waitUntilAsync {
            repo.bookClassifications[isbnB]?.status == "RESOLVED"
        }
        XCTAssertTrue(resolvedB, "Expected isbnB classification to persist after releasing held response")
        let (resolvedShelves, resolvedUnclassified) = BookshelfBuilder.buildShelfGrid(
            logs: repo.logs,
            classificationsByIsbn: repo.bookClassifications
        )
        XCTAssertTrue(resolvedUnclassified.isEmpty)
        XCTAssertEqual(resolvedShelves.flatMap(\.books).map(\.representativeLog.title.id), [bookB.id])

        // Same-set reorder no-op proof using two uncached (HTTP 503) ISBNs
        MacBookshelfMockURLProtocol.setFailIsbns([isbnU1, isbnU2])
        let bookU1 = Title(id: "mbv-u1", provider: .kakao, providerId: isbnU1, type: .book, name: "미캐시 1", isbn13: isbnU1)
        let bookU2 = Title(id: "mbv-u2", provider: .kakao, providerId: isbnU2, type: .book, name: "미캐시 2", isbn13: isbnU2)
        db.upsertWatchLog(logB, deletedAt: "2026-12-25T13:00:00Z")
        db.upsertWatchLog(WatchLog(id: "ml-u1", title: bookU1, status: .done, watchedAt: "2026-12-22T02:00:00Z"))
        db.upsertWatchLog(WatchLog(id: "ml-u2", title: bookU2, status: .done, watchedAt: "2026-12-21T02:00:00Z"))
        repo.reloadFromLocalDb(notifyCalendar: false)

        let expectedPair: Set<String> = [isbnU1, isbnU2]
        let fetchedPair = await waitUntilAsync {
            MacBookshelfMockURLProtocol.requestedBatches().contains(where: { Set($0) == expectedPair })
        }
        XCTAssertTrue(fetchedPair, "Expected initial fetch for uncached pair [isbnU1, isbnU2]")
        try? await Task.sleep(nanoseconds: 200_000_000)
        let countBeforeReorder = MacBookshelfMockURLProtocol.requestedBatches().count
        let orderBeforeReorder = repo.logs.map(\.title.id)

        // Reverse order without changing the normalized ISBN set
        db.upsertWatchLog(WatchLog(id: "ml-u1", title: bookU1, status: .done, watchedAt: "2026-12-21T02:00:00Z"))
        db.upsertWatchLog(WatchLog(id: "ml-u2", title: bookU2, status: .done, watchedAt: "2026-12-22T02:00:00Z"))
        repo.reloadFromLocalDb(notifyCalendar: false)
        XCTAssertEqual(repo.logs.map(\.title.id), orderBeforeReorder.reversed())

        try? await Task.sleep(nanoseconds: 400_000_000)
        XCTAssertEqual(
            MacBookshelfMockURLProtocol.requestedBatches().count,
            countBeforeReorder,
            "Reordering identical uncached ISBN set must not trigger a re-fetch"
        )

        // NOT_FOUND retry moves book out of unclassified once retry resolves it
        MacBookshelfMockURLProtocol.setFailIsbns([])
        MacBookshelfMockURLProtocol.setNotFoundIsbns([isbnN1])
        let bookN1 = Title(id: "mbv-n1", provider: .kakao, providerId: isbnN1, type: .book, name: "미분류 재시도 도서", isbn13: isbnN1)
        db.upsertWatchLog(WatchLog(id: "ml-n1", title: bookN1, status: .done, watchedAt: "2026-12-23T02:00:00Z"))
        repo.reloadFromLocalDb(notifyCalendar: false)

        let cachedNotFound = await waitUntilAsync {
            repo.bookClassifications[isbnN1]?.status == "NOT_FOUND"
        }
        XCTAssertTrue(cachedNotFound, "Expected isbnN1 NOT_FOUND to be cached")
        let (_, notFoundUnclassified) = BookshelfBuilder.buildShelfGrid(
            logs: repo.logs,
            classificationsByIsbn: repo.bookClassifications
        )
        XCTAssertTrue(notFoundUnclassified.contains(where: { $0.representativeLog.title.id == bookN1.id }))

        MacBookshelfMockURLProtocol.setNotFoundIsbns([])
        await repo.ensureBookClassificationsCached(titles: repo.logs.map(\.title), forceRetryNotFound: true)
        XCTAssertEqual(repo.bookClassifications[isbnN1]?.status, "RESOLVED")
        let (afterRetryShelves, afterRetryUnclassified) = BookshelfBuilder.buildShelfGrid(
            logs: repo.logs,
            classificationsByIsbn: repo.bookClassifications
        )
        XCTAssertFalse(afterRetryUnclassified.contains(where: { $0.representativeLog.title.id == bookN1.id }))
        XCTAssertTrue(afterRetryShelves.flatMap(\.books).contains(where: { $0.representativeLog.title.id == bookN1.id }))
    }

    @MainActor
    func testMacTimelineSpreadViewRefetchesOnSameCountIsbnReplacementAndSkipsUncachedReorder() {
        let (db, repo, cleanup) = makeIsolatedRepo(prefix: "timeline_view")
        defer { cleanup() }
        MacBookshelfMockURLProtocol.reset()

        let isbnA = makeValidIsbn13(index: 301)
        let isbnB = makeValidIsbn13(index: 302)
        let isbnU1 = makeValidIsbn13(index: 303)
        let isbnU2 = makeValidIsbn13(index: 304)

        let bookA = Title(id: "mtv-a", provider: .kakao, providerId: isbnA, type: .book, name: "타임라인 A", isbn13: isbnA)
        let bookB = Title(id: "mtv-b", provider: .kakao, providerId: isbnB, type: .book, name: "타임라인 B", isbn13: isbnB)
        let logA = WatchLog(id: "mtl-a", title: bookA, status: .done, watchedAt: "2026-12-20T01:00:00Z")
        let logB = WatchLog(id: "mtl-b", title: bookB, status: .done, watchedAt: "2026-12-20T02:00:00Z")

        db.upsertWatchLog(logA)
        repo.reloadFromLocalDb(notifyCalendar: false)

        let appState = OttlineMacAppState()
        let hostView = MacTimelineSpreadView(repository: repo, appState: appState, isVisible: true)
            .environment(\.ottlinePalette, OttlinePalette.light)
            .environment(\.appLocale, "ko")

        let hosting = NSHostingView(rootView: hostView)
        hosting.frame = NSRect(x: 0, y: 0, width: 1100, height: 800)
        // Deferred offscreen NSWindow keeps macos-15-intel CI free of Metal assertions.
        let window = NSWindow(
            contentRect: NSRect(x: 0, y: 0, width: 1100, height: 800),
            styleMask: [.titled, .closable, .resizable],
            backing: .buffered,
            defer: true
        )
        window.contentView = hosting
        defer { withExtendedLifetime(window) {} }

        hosting.layoutSubtreeIfNeeded()
        XCTAssertTrue(waitUntil {
            MacBookshelfMockURLProtocol.requestedBatches().contains(where: { Set($0) == [isbnA] })
                && repo.bookClassifications[isbnA]?.status == "RESOLVED"
        }, "Expected MacTimelineSpreadView to auto-resolve isbnA")

        db.upsertWatchLog(logA, deletedAt: "2026-12-25T12:00:00Z")
        db.upsertWatchLog(logB)
        repo.reloadFromLocalDb(notifyCalendar: false)
        XCTAssertEqual(repo.logs.count, 1)

        XCTAssertTrue(waitUntil {
            MacBookshelfMockURLProtocol.requestedBatches().contains(where: { Set($0) == [isbnB] })
                && repo.bookClassifications[isbnB]?.status == "RESOLVED"
        }, "Expected MacTimelineSpreadView to auto-resolve isbnB after 1-book replacement")

        // Uncached pair reorder must not trigger a re-fetch
        MacBookshelfMockURLProtocol.setFailIsbns([isbnU1, isbnU2])
        let bookU1 = Title(id: "mtv-u1", provider: .kakao, providerId: isbnU1, type: .book, name: "타임라인 미캐시 1", isbn13: isbnU1)
        let bookU2 = Title(id: "mtv-u2", provider: .kakao, providerId: isbnU2, type: .book, name: "타임라인 미캐시 2", isbn13: isbnU2)
        db.upsertWatchLog(logB, deletedAt: "2026-12-25T13:00:00Z")
        db.upsertWatchLog(WatchLog(id: "mtl-u1", title: bookU1, status: .done, watchedAt: "2026-12-22T02:00:00Z"))
        db.upsertWatchLog(WatchLog(id: "mtl-u2", title: bookU2, status: .done, watchedAt: "2026-12-21T02:00:00Z"))
        repo.reloadFromLocalDb(notifyCalendar: false)

        let expectedPair: Set<String> = [isbnU1, isbnU2]
        XCTAssertTrue(waitUntil {
            MacBookshelfMockURLProtocol.requestedBatches().contains(where: { Set($0) == expectedPair })
        }, "Expected MacTimelineSpreadView to fetch uncached pair once")
        RunLoop.main.run(until: Date().addingTimeInterval(0.2))
        let countBeforeReorder = MacBookshelfMockURLProtocol.requestedBatches().count
        let orderBeforeReorder = repo.logs.map(\.title.id)

        db.upsertWatchLog(WatchLog(id: "mtl-u1", title: bookU1, status: .done, watchedAt: "2026-12-21T02:00:00Z"))
        db.upsertWatchLog(WatchLog(id: "mtl-u2", title: bookU2, status: .done, watchedAt: "2026-12-22T02:00:00Z"))
        repo.reloadFromLocalDb(notifyCalendar: false)
        XCTAssertEqual(repo.logs.map(\.title.id), orderBeforeReorder.reversed())

        RunLoop.main.run(until: Date().addingTimeInterval(0.4))
        XCTAssertEqual(
            MacBookshelfMockURLProtocol.requestedBatches().count,
            countBeforeReorder,
            "Reordering identical uncached ISBN set in MacTimelineSpreadView must not re-fetch"
        )
    }
}
