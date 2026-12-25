import AppKit
import SwiftUI
import XCTest
@testable import OttlineCore
@testable import OttlineMacApp

final class MacTimelineCalendarGridLayoutTests: XCTestCase {
    @MainActor
    func testMacTwoColumnCalendarGridDoesNotStretchWhenSelectedDayHas30Records() {
        let suiteName = "ottline.mac.grid.layout.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        let dbPath = FileManager.default.temporaryDirectory
            .appendingPathComponent("mac_grid_layout_test_\(UUID().uuidString).db")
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
            keychainService: "app.ottline.mac.grid.layout.\(UUID().uuidString)",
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
            isOnlineProvider: { false },
            platformProvider: { "macos_native" }
        )

        var records: [WatchLog] = (1...30).map { idx in
            let id = String(format: "mac-grid-log-%02d", idx)
            let minute = String(format: "%02d", idx - 1)
            return WatchLog(
                id: id,
                title: Title(id: "mgt-\(id)", provider: .local, providerId: id, type: .movie, name: "Sample Film \(idx)"),
                status: .done,
                watchedAt: "2026-12-15T01:\(minute):00Z",
                updatedAt: "2026-12-15T01:\(minute):00Z"
            )
        }
        records.append(
            WatchLog(
                id: "mac-grid-dec31",
                title: Title(id: "mgt-dec31", provider: .local, providerId: "dec31", type: .movie, name: "Year End Sample"),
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
                OttlineStickyFooterLayout(minHeight: 800, topPadding: 24, bottomPadding: 28, minSpacing: 24) {
                    TimelineCalendarSectionView(
                        coordinator: coord,
                        layoutMode: .macSpread(availableWidth: 1036),
                        isVisible: true,
                        onOpenRecordDetail: { _ in },
                        onOpenQuickRecord: { _ in },
                        onSyncMediaFilter: { _ in }
                    )
                    Color.clear.frame(height: 80)
                }
                .padding(.horizontal, 32)
            }
            .onPreferenceChange(TimelineCalendarLayoutFramesPreferenceKey.self) { frames in
                capturedFrames = frames
            }
            .environment(\.ottlinePalette, OttlinePalette.light)
            .environment(\.appLocale, locale)

            let hosting = NSHostingView(rootView: hostView)
            hosting.frame = NSRect(x: 0, y: 0, width: 1100, height: 800)
            // Use a deferred offscreen NSWindow without ordering it front/back so headless macOS CI
            // runners lacking a Metal GPU never hit MTLLoader's "Target device architecture is nil" assert.
            let window = NSWindow(
                contentRect: NSRect(x: 0, y: 0, width: 1100, height: 800),
                styleMask: [.titled, .closable, .resizable],
                backing: .buffered,
                defer: true
            )
            window.contentView = hosting

            withExtendedLifetime(window) {
                hosting.layoutSubtreeIfNeeded()
                RunLoop.main.run(until: Date().addingTimeInterval(0.25))
                hosting.layoutSubtreeIfNeeded()

                let gridFrame = capturedFrames["calendar-grid-card"]
                let panelFrame = capturedFrames["calendar-day-panel"]
                XCTAssertNotNil(gridFrame, "[\(locale)] calendar-grid-card frame must be reported")
                XCTAssertNotNil(panelFrame, "[\(locale)] calendar-day-panel frame must be reported")

                if let gridFrame, let panelFrame {
                    print("[MacGridLayout][\(locale)] grid=\(gridFrame.height) panel=\(panelFrame.height)")
                    // 5 weeks of 112pt macSpread cells + weekday header + spacing + padding = ~650pt natural height.
                    XCTAssertLessThan(gridFrame.height, 900, "[\(locale)] Mac calendar grid stretched to \(gridFrame.height)pt beside day panel \(panelFrame.height)pt")
                    XCTAssertGreaterThan(panelFrame.height, 1500, "[\(locale)] Expected 30-record day panel to exceed 1500pt, got \(panelFrame.height)pt")
                    XCTAssertLessThan(gridFrame.height, panelFrame.height * 0.6, "[\(locale)] Mac calendar grid must stay well shorter than 30-record day panel")
                }
            }
        }
    }
}
