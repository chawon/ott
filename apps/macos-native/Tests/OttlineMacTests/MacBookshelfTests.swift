import Foundation
import XCTest
@testable import OttlineCore
@testable import OttlineMacApp

private final class MacBookshelfMockURLProtocol: URLProtocol {
    private static let lock = NSLock()
    private static var _requestedBatches: [[String]] = []
    private static var _failSecondBatch = true

    static func reset(failSecondBatch: Bool = true) {
        lock.withLock {
            _requestedBatches = []
            _failSecondBatch = failSecondBatch
        }
    }

    static func requestedBatches() -> [[String]] {
        lock.withLock { _requestedBatches }
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let bodyData = Self.readBody(from: request)
        let reqObj = (try? bodyData.flatMap { try JSONSerialization.jsonObject(with: $0) as? [String: Any] }) ?? [:]
        let isbns = (reqObj["isbn13s"] as? [String]) ?? []

        let (batchIndex, shouldFail): (Int, Bool) = Self.lock.withLock {
            let idx = Self._requestedBatches.count
            Self._requestedBatches.append(isbns)
            return (idx, Self._failSecondBatch && idx == 1)
        }

        let url = request.url!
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
            [
                "isbn13": isbn,
                "status": "RESOLVED",
                "kdcCode": "\((offset + batchIndex) % 10)13.7",
                "kdcMajor": (offset + batchIndex) % 10,
                "fetchedAt": "2026-12-25T12:00:00Z"
            ]
        }
        let payload = (try? JSONSerialization.data(withJSONObject: ["items": items])) ?? Data(#"{"items":[]}"#.utf8)
        let resp = HTTPURLResponse(
            url: url,
            statusCode: 200,
            httpVersion: nil,
            headerFields: ["Content-Type": "application/json"]
        )!
        client?.urlProtocol(self, didReceive: resp, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: payload)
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

    func testEnsureBookClassificationsCachedFiltersInvalidIsbnAndPreservesFirstBatchOnPartialFailure() async {
        let suiteName = "ottline.mac.shelf.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_shelf_\(UUID().uuidString).db")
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
            keychainService: "app.ottline.mac.shelf.\(UUID().uuidString)",
            vault: InMemoryRecoveryVaultStore(isAvailable: true)
        )
        prefs.setLocale("ko")
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [MacBookshelfMockURLProtocol.self]
        let api = OttlineApiClient(prefs: prefs, session: URLSession(configuration: config))
        let repo = OttlineRepository(db: db, prefs: prefs, api: api)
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
}
