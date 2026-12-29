import SwiftUI
import UIKit
import XCTest
@testable import OttlineCore
@testable import OttlineApp

final class TimelineCalendarGridLayoutTests: XCTestCase {
    @MainActor
    func testPadTwoColumnCalendarGridDoesNotStretchWhenSelectedDayHas30Records() {
        let suiteName = "ottline.grid.layout.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("grid_layout_test_\(UUID().uuidString).db")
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
            keychainService: "app.ottline.grid.layout.\(UUID().uuidString)",
            vault: InMemoryRecoveryVaultStore(isAvailable: true)
        )
        let api = OttlineApiClient(prefs: prefs)
        let seoul = TimeZone(identifier: "Asia/Seoul")!
        let coord = TimelineCalendarCoordinator(
            db: db,
            prefs: prefs,
            api: api,
            isAccountProtected: { false },
            upsertLogsFromServerPage: { _ in },
            timeZoneProvider: { seoul },
            nowProvider: { TimelineCalendarHelper.parseInstantDate("2026-12-23T00:00:00Z")! },
            isOnlineProvider: { false }
        )

        var records: [WatchLog] = (1...30).map { idx in
            let id = String(format: "grid-log-%02d", idx)
            let minute = String(format: "%02d", idx - 1)
            return WatchLog(
                id: id,
                title: Title(id: "gt-\(id)", provider: .local, providerId: id, type: .movie, name: "Sample Film \(idx)"),
                status: .done,
                watchedAt: "2026-12-15T01:\(minute):00Z",
                updatedAt: "2026-12-15T01:\(minute):00Z"
            )
        }
        records.append(
            WatchLog(
                id: "grid-dec31",
                title: Title(id: "gt-dec31", provider: .local, providerId: "dec31", type: .movie, name: "Year End Sample"),
                status: .done,
                watchedAt: "2026-12-31T03:00:00Z",
                updatedAt: "2026-12-31T03:00:00Z"
            )
        )
        coord.navigation.month = "2026-12"
        coord.navigation.selectedDay = "2026-12-15"
        coord.monthResult = CalendarMonthResult(state: .complete, records: records, asOf: "2026-12-23T00:00:00Z")

        for locale in ["ko", "en"] {
            var capturedFrames: [String: CGRect] = [:]
            let hostView = ScrollView {
                OttlineStickyFooterLayout(minHeight: 1194, topPadding: 24, bottomPadding: 24, minSpacing: 20) {
                    TimelineCalendarSectionView(
                        coordinator: coord,
                        layoutMode: .padSpread(availableWidth: 778),
                        isVisible: true,
                        onOpenRecordDetail: { _ in },
                        onOpenQuickRecord: { _ in },
                        onSyncMediaFilter: { _ in }
                    )
                    Color.clear.frame(height: 80)
                }
                .padding(.horizontal, 28)
            }
            .onPreferenceChange(TimelineCalendarLayoutFramesPreferenceKey.self) { frames in
                capturedFrames = frames
            }
            .environment(\.ottlinePalette, OttlinePalette.light)
            .environment(\.appLocale, locale)

            let controller = UIHostingController(rootView: hostView)
            let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 834, height: 1194))
            window.rootViewController = controller
            window.makeKeyAndVisible()
            defer {
                window.isHidden = true
                window.rootViewController = nil
            }

            controller.view.frame = window.bounds
            controller.view.setNeedsLayout()
            controller.view.layoutIfNeeded()
            RunLoop.main.run(until: Date().addingTimeInterval(0.35))
            controller.view.layoutIfNeeded()

            let gridFrame = capturedFrames["calendar-grid-card"]
            let panelFrame = capturedFrames["calendar-day-panel"]
            XCTAssertNotNil(gridFrame, "[\(locale)] calendar-grid-card frame must be reported")
            XCTAssertNotNil(panelFrame, "[\(locale)] calendar-day-panel frame must be reported")

            if let gridFrame, let panelFrame {
                print("[PadGridLayout][\(locale)] grid=\(gridFrame.height) panel=\(panelFrame.height)")
                // 5 weeks of 100pt padSpread cells + weekday header + spacing + padding = ~580pt natural height.
                XCTAssertLessThan(gridFrame.height, 800, "[\(locale)] Calendar grid stretched to \(gridFrame.height)pt beside day panel \(panelFrame.height)pt")
                XCTAssertGreaterThan(panelFrame.height, 1500, "[\(locale)] Expected 30-record day panel to exceed 1500pt, got \(panelFrame.height)pt")
                XCTAssertLessThan(gridFrame.height, panelFrame.height * 0.6, "[\(locale)] Calendar grid must stay well shorter than 30-record day panel")
            }
        }
    }
}
