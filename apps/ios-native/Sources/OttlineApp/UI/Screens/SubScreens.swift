import SwiftUI
import OttlineCore
#if canImport(UIKit)
import UIKit
#endif

// MARK: - 1. PERSONAL REPORT & RECAP STUDIO SCREEN

struct PersonalReportRequest: Equatable {
    struct Account: Hashable {
        let userId: String?
        let deviceId: String?
    }

    let account: Account
    let logs: [WatchLog]
    let hasPendingSync: Bool
    let recapPeriod: YearEndRecapPeriod?
    let locale: String
}

struct YearEndFirstSave {
    let account: PersonalReportRequest.Account
    let logId: String
    let notice: YearEndRecordIssue?

    func belongs(to request: PersonalReportRequest) -> Bool {
        if account == request.account { return true }
        // The first anonymous save can register this device while its report is opening.
        return (account.userId ?? "").isEmpty && (account.deviceId ?? "").isEmpty
            && request.logs.contains { $0.id == logId }
    }
}

struct ReportRequestResult<Request: Equatable, Value> {
    let request: Request
    let value: Value

    func value(for currentRequest: Request?) -> Value? {
        currentRequest == request ? value : nil
    }
}

struct YearEndCardRenderRequest: Equatable {
    let payload: YearEndShareCardPayload
    let locale: String
    let attempt: Int
}

private struct PersonalReportContent {
    let report: PersonalReport
    let remote: PersonalReport?
}

private struct LocalRecapRenderRequest: Equatable {
    let reportRequest: PersonalReportRequest
    let kind: RecapCardKind
}

public struct ReportScreen: View {
    @ObservedObject public var repository: OttlineRepository
    public var onBack: () -> Void
    public var onOpenTitleDetail: (String) -> Void
    public var onOpenQuickRecord: (QuickRecordRequest) -> Void = { _ in }
    public var lastYearEndSavedLog: WatchLog? = nil
    public var onConsumeYearEndSavedLog: () -> Void = {}

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.ottlineViewportWidth) private var viewportWidth

    private var metrics: PadLayoutMetrics {
        PadLayoutMetrics.resolve(horizontalSizeClass: horizontalSizeClass, viewportWidth: viewportWidth)
    }

    @State private var loadedReport: ReportRequestResult<PersonalReportRequest, PersonalReportContent>?
    @State private var selectedRecapKind: RecapCardKind = .weekly
    @State private var localRecapImage: ReportRequestResult<LocalRecapRenderRequest, UIImage>?
    @State private var localRecapRenderId: UUID?
    @State private var renderingRecap: Bool = false
    @State private var savedToast: String?
    @State private var yearEndFirstSave: YearEndFirstSave?
    @State private var autoOpenYearEndPreviewToken: Int = 0

    private var reportRequest: PersonalReportRequest {
        let auth = repository.prefs.snapshot
        return PersonalReportRequest(
            account: .init(userId: auth.userId, deviceId: auth.deviceId),
            logs: repository.logs,
            hasPendingSync: repository.outboxCount > 0
                || repository.logSyncStatuses.values.contains { $0 == "PENDING" || $0 == "FAILED" },
            recapPeriod: YearEndRecapBuilder.period(),
            locale: locale
        )
    }

    private var recapImage: UIImage? {
        localRecapImage?.value(for: .init(reportRequest: reportRequest, kind: selectedRecapKind))
    }

    public var body: some View {
        let request = reportRequest
        let logs = request.logs
        let reportContent = loadedReport?.value(for: request)
        let report = reportContent?.report ?? PersonalReport()
        let nowMonth = RecordDate.monthKey(nil)
        let monthPosters: [SeasonalRecapPoster] = logs
            .filter { RecordDate.monthKey($0.watchedAt.isEmpty ? $0.createdAt : $0.watchedAt) == nowMonth }
            .prefix(6)
            .map {
                SeasonalRecapPoster(
                    titleId: $0.title.id,
                    title: $0.title.name,
                    titleType: $0.title.type.rawValue,
                    posterUrl: $0.seasonPosterUrl ?? $0.title.posterUrl,
                    count: 1,
                    lastLoggedAt: $0.watchedAt
                )
            }

        let nickname = (repository.prefs.snapshot.nickname ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let headerTitle = nickname.isEmpty
            ? OttlineStrings.tr("내 이용 리포트", "My usage report", locale: locale)
            : OttlineStrings.tr("\(nickname)의 이용 리포트", "\(nickname)'s usage report", locale: locale)
        let showH1Tab = PersonalReportBuilder.isH1RecapVisible() && report.seasonalRecap?.key == "2026-H1"
        let yearEndPeriod = request.recapPeriod
        let firstSave = yearEndFirstSave.flatMap { $0.belongs(to: request) ? $0 : nil }
        let resolvedYearEnd = yearEndPeriod.map { period in
            YearEndRecapBuilder.resolveRecap(
                period: period,
                localLogs: logs,
                hasPendingSync: request.hasPendingSync,
                serverReport: reportContent?.remote
            )
        }

        VStack(spacing: 0) {
            subScreenHeader(title: headerTitle, onBack: onBack, metrics: metrics)

            GeometryReader { scrollGeo in
                ScrollView {
                    OttlineStickyFooterLayout(
                        minHeight: scrollGeo.size.height,
                        topPadding: 16,
                        bottomPadding: 24,
                        minSpacing: 20
                    ) {
                        VStack(alignment: .leading, spacing: 20) {
                    if let yearEndPeriod, let resolvedYearEnd {
                        YearEndRecapSectionView(
                            repository: repository,
                            period: yearEndPeriod,
                            resolved: resolvedYearEnd,
                            metrics: metrics,
                            issueNotice: firstSave?.notice,
                            autoOpenPreviewToken: firstSave != nil && firstSave?.notice == nil ? autoOpenYearEndPreviewToken : 0,
                            account: request.account,
                            onStartFirstRecord: {
                                yearEndFirstSave = nil
                                onOpenQuickRecord(
                                    QuickRecordRequest(
                                        selectSource: "year_end_recap",
                                        autoFocusSearch: true,
                                        autoExpandMoment: yearEndPeriod.isJanuary,
                                        showJanuaryYearEndDateHint: yearEndPeriod.isJanuary
                                    )
                                )
                            }
                        )
                        .id(request.account)
                    }

                    // Summary Metrics Grid (6 cards)
                    let summaryColumns = Array(
                        repeating: GridItem(.flexible(), spacing: 10),
                        count: metrics.reportMetricColumns
                    )
                    LazyVGrid(columns: summaryColumns, spacing: 10) {
                        metricCard(
                            label: OttlineStrings.tr("총 기록", "Total records", locale: locale),
                            value: "\(report.totalLogs)"
                        )
                        metricCard(
                            label: OttlineStrings.tr("이번 달 기록", "This month", locale: locale),
                            value: "\(report.thisMonthLogs)"
                        )
                        metricCard(
                            label: OttlineStrings.tr("다 본 비율", "Completion rate", locale: locale),
                            value: "\(Int(report.doneRatePct.rounded()))%"
                        )
                        metricCard(
                            label: OttlineStrings.tr("메모 남긴 비율", "With a note", locale: locale),
                            value: "\(Int(report.noteFillPct.rounded()))%"
                        )
                        metricCard(
                            label: OttlineStrings.tr("자주 남긴 유형", "Top type", locale: locale),
                            value: formattedTopType(report.topType)
                        )
                        metricCard(
                            label: OttlineStrings.tr("자주 찾은 플랫폼", "Top platform", locale: locale),
                            value: report.topOtt.isEmpty ? "-" : report.topOtt
                        )
                    }

                    // Revisit & Moment Insights (4 cards)
                    VStack(alignment: .leading, spacing: 10) {
                        Text(OttlineStrings.tr("기록의 흐름", "Record highlights", locale: locale))
                            .font(OttlineFont.semiBold(16))
                            .foregroundStyle(palette.ink)

                        let highlightColumns = Array(
                            repeating: GridItem(.flexible(), spacing: 10),
                            count: metrics.isWideThreeColumnHome ? 4 : 2
                        )
                        LazyVGrid(columns: highlightColumns, spacing: 10) {
                            metricCard(
                                label: OttlineStrings.tr("지난주 기록", "Last week", locale: locale),
                                value: locale == "en" ? "\(report.previousWeekLogs) logs" : "\(report.previousWeekLogs)편"
                            )
                            metricCard(
                                label: OttlineStrings.tr("이번 달 장르", "Monthly genre", locale: locale),
                                value: (report.monthlyTopGenre?.isEmpty == false) ? report.monthlyTopGenre! : "-"
                            )
                            metricCard(
                                label: OttlineStrings.tr("마지막 기록 후", "Days since last", locale: locale),
                                value: report.daysSinceLastLog.map { locale == "en" ? "\($0)d" : "\($0)일" } ?? "-"
                            )
                            if let seriesId = report.continueSeriesTitleId, let seriesName = report.continueSeriesTitle {
                                Button {
                                    onOpenTitleDetail(seriesId)
                                } label: {
                                    VStack(alignment: .leading, spacing: 6) {
                                        Text(OttlineStrings.tr("이어볼 시리즈", "Continue series", locale: locale))
                                            .font(OttlineFont.regular(12))
                                            .foregroundStyle(palette.mutedInk)
                                        Text(seriesName)
                                            .font(OttlineFont.semiBold(15))
                                            .foregroundStyle(palette.primaryAccent)
                                            .lineLimit(2)
                                            .multilineTextAlignment(.leading)
                                    }
                                    .padding(14)
                                    .frame(maxWidth: .infinity, minHeight: 82, alignment: .topLeading)
                                    .background(palette.paperStrong)
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 8)
                                            .stroke(palette.border, lineWidth: 1)
                                    )
                                }
                                .buttonStyle(.plain)
                            } else {
                                metricCard(
                                    label: OttlineStrings.tr("연속 기록", "Streak", locale: locale),
                                    value: locale == "en" ? "\(report.streakDays)d" : "\(report.streakDays)일"
                                )
                            }
                        }
                    }

                    // 9:16 Recap Share Card Studio
                    VStack(alignment: .leading, spacing: 14) {
                        Text(OttlineStrings.tr("다시 열어볼 이유", "Reasons to revisit", locale: locale))
                            .font(OttlineFont.semiBold(17))
                            .foregroundStyle(palette.ink)
                        Text(OttlineStrings.tr(
                            "주간 회고, 월간 장르, 기록 공백, 시리즈 이어보기를 한곳에 모았어요.",
                            "Weekly recaps, monthly genres, record gaps, and series reminders live here.",
                            locale: locale
                        ))
                        .font(OttlineFont.regular(12.5))
                        .foregroundStyle(palette.mutedInk)

                        if metrics.detailTwoColumns {
                            HStack(alignment: .top, spacing: 20) {
                                recapPreviewBox
                                    .frame(width: 280)

                                recapControlsColumn(showH1Tab: showH1Tab)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        } else {
                            HStack(spacing: 8) {
                                recapTabButton(.weekly, label: OttlineStrings.tr("지난주 기록 회고", "Weekly recap", locale: locale))
                                recapTabButton(.monthly, label: OttlineStrings.tr("이번 달 장르 회고", "Monthly recap", locale: locale))
                                if showH1Tab {
                                    recapTabButton(.halfYear, label: OttlineStrings.tr("2026 상반기", "2026 H1", locale: locale))
                                }
                            }

                            recapPreviewBox

                            if let savedToast {
                                Text(savedToast)
                                    .font(OttlineFont.medium(13))
                                    .foregroundStyle(palette.success)
                            }

                            recapShareButtonsRow
                        }
                    }
                    .padding(16)
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(
                        RoundedRectangle(cornerRadius: 8)
                            .stroke(palette.border, lineWidth: 1)
                    )

                    // Breakdown Sections (Status, Type, Top Platforms, Top Genres)
                    if metrics.isSpread {
                        LazyVGrid(
                            columns: [GridItem(.flexible(), spacing: 16), GridItem(.flexible(), spacing: 16)],
                            spacing: 16
                        ) {
                            if !report.byStatus.isEmpty {
                                breakdownCard(
                                    title: OttlineStrings.tr("상태별 기록", "By status", locale: locale),
                                    rows: report.byStatus.map { (statusDisplay($0.status), $0.count) }
                                )
                                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                            }

                            if !report.byType.isEmpty {
                                breakdownCard(
                                    title: OttlineStrings.tr("유형별 기록", "By type", locale: locale),
                                    rows: report.byType.map { (formattedTopType($0.type), $0.count) }
                                )
                                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                            }

                            if !report.topOtts.isEmpty {
                                breakdownCard(
                                    title: OttlineStrings.tr("자주 찾은 플랫폼", "Top platforms", locale: locale),
                                    rows: report.topOtts.map { ($0.name, $0.count) }
                                )
                                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                            }

                            if !report.topGenres.isEmpty {
                                breakdownCard(
                                    title: OttlineStrings.tr("자주 만난 장르", "Top genres", locale: locale),
                                    rows: report.topGenres.map { ($0.name, $0.count) }
                                )
                                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                            }
                        }
                    } else {
                        if !report.byStatus.isEmpty {
                            breakdownCard(
                                title: OttlineStrings.tr("상태별 기록", "By status", locale: locale),
                                rows: report.byStatus.map { (statusDisplay($0.status), $0.count) }
                            )
                        }

                        if !report.byType.isEmpty {
                            breakdownCard(
                                title: OttlineStrings.tr("유형별 기록", "By type", locale: locale),
                                rows: report.byType.map { (formattedTopType($0.type), $0.count) }
                            )
                        }

                        if !report.topOtts.isEmpty {
                            breakdownCard(
                                title: OttlineStrings.tr("자주 찾은 플랫폼", "Top platforms", locale: locale),
                                rows: report.topOtts.map { ($0.name, $0.count) }
                            )
                        }

                        if !report.topGenres.isEmpty {
                            breakdownCard(
                                title: OttlineStrings.tr("자주 만난 장르", "Top genres", locale: locale),
                                rows: report.topGenres.map { ($0.name, $0.count) }
                            )
                        }
                    }
                        }

                        OttlineAppFooter(bottomPadding: 0)
                    }
                    .ottlineContentContainer(metrics)
                }
            }
        }
        .background(palette.background)
        .task(id: request) {
            await loadReportData(request: request, monthPosters: monthPosters)
        }
        .onChange(of: selectedRecapKind) { _ in
            Task { await renderCurrentRecap(request: request, monthPosters: monthPosters) }
        }
        .onChange(of: lastYearEndSavedLog) { saved in
            handleSavedYearEndLog(saved, yearEndPeriod: yearEndPeriod)
        }
        .onAppear {
            if lastYearEndSavedLog != nil {
                handleSavedYearEndLog(lastYearEndSavedLog, yearEndPeriod: yearEndPeriod)
            }
        }
    }

    @MainActor
    private func loadReportData(request: PersonalReportRequest, monthPosters: [SeasonalRecapPoster]) async {
        guard !Task.isCancelled, request == reportRequest else { return }
        localRecapRenderId = nil
        localRecapImage = nil
        savedToast = nil
        let local = PersonalReportBuilder.buildFromLocalLogs(request.logs)
        loadedReport = .init(request: request, value: .init(report: local, remote: nil))

        let recapKey = request.recapPeriod == nil ? nil : YearEndRecapBuilder.recapKey
        if let userId = request.account.userId, !userId.isEmpty,
           let deviceId = request.account.deviceId, !deviceId.isEmpty,
           let remote = try? await repository.api.getPersonalReport(recap: recapKey) {
            guard !Task.isCancelled, request == reportRequest else { return }
            let merged = PersonalReportBuilder.merging(remote: remote, localLogs: request.logs)
            loadedReport = .init(request: request, value: .init(report: merged, remote: remote))
        }

        guard !Task.isCancelled, request == reportRequest else { return }
        if !PersonalReportBuilder.isH1RecapVisible() && selectedRecapKind == .halfYear {
            selectedRecapKind = .weekly
        }
        await renderCurrentRecap(request: request, monthPosters: monthPosters)
    }

    private func handleSavedYearEndLog(_ saved: WatchLog?, yearEndPeriod: YearEndRecapPeriod?) {
        guard let saved else { return }
        onConsumeYearEndSavedLog()
        guard let period = yearEndPeriod else { return }
        let issue = YearEndRecapBuilder.recordIssue(for: saved, period: period)
        yearEndFirstSave = .init(account: reportRequest.account, logId: saved.id, notice: issue)
        if issue == nil {
            let summary = YearEndRecapBuilder.summarizeLogs([saved], period: period).recap
            repository.trackEvent(
                "year_end_recap_first_record",
                properties: [
                    "recapKey": YearEndRecapBuilder.recapKey,
                    "source": YearEndRecapSource.local.rawValue,
                    "totalLogs": String(summary?.totalLogs ?? 1),
                    "posterCount": String(summary?.posters.count ?? 1)
                ]
            )
            autoOpenYearEndPreviewToken += 1
        }
    }

    private var recapPreviewBox: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 8)
                .fill(palette.paperStrong)
                .overlay(
                    RoundedRectangle(cornerRadius: 8)
                        .stroke(palette.border, lineWidth: 1)
                )
            if renderingRecap {
                ProgressView()
                    .padding(48)
            } else if let img = recapImage {
                Image(uiImage: img)
                    .resizable()
                    .scaledToFit()
                    .frame(maxHeight: 390)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .padding(12)
            }
        }
    }

    @ViewBuilder
    private func recapControlsColumn(showH1Tab: Bool) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(spacing: 8) {
                recapTabButton(.weekly, label: OttlineStrings.tr("지난주 기록 회고", "Weekly recap", locale: locale))
                recapTabButton(.monthly, label: OttlineStrings.tr("이번 달 장르 회고", "Monthly recap", locale: locale))
                if showH1Tab {
                    recapTabButton(.halfYear, label: OttlineStrings.tr("2026 상반기", "2026 H1", locale: locale))
                }
            }

            if let savedToast {
                Text(savedToast)
                    .font(OttlineFont.medium(13))
                    .foregroundStyle(palette.success)
            }

            recapShareButtonsRow
        }
    }

    private var recapShareButtonsRow: some View {
        HStack(spacing: 10) {
            Button {
                guard let img = recapImage else { return }
                CardExporter.saveImageToPhotos(img)
                savedToast = OttlineStrings.tr("리캡 카드를 사진함에 저장했어요.", "Saved recap card to Photos.", locale: locale)
            } label: {
                HStack(spacing: 6) {
                    OttlineLucideIcon(kind: .download, size: 15, color: palette.ink)
                    Text(OttlineStrings.tr("카드 저장", "Save card", locale: locale))
                        .font(OttlineFont.semiBold(14))
                }
                .foregroundStyle(palette.ink)
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(palette.card)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(
                    RoundedRectangle(cornerRadius: 8)
                        .stroke(palette.border, lineWidth: 1)
                )
            }
            .buttonStyle(.plain)

            Button {
                guard let img = recapImage else { return }
                CardExporter.presentImageShareSheet(
                    img,
                    title: OttlineStrings.tr("ottline 리캡 카드", "ottline recap card", locale: locale)
                )
            } label: {
                HStack(spacing: 6) {
                    OttlineLucideIcon(kind: .share2, size: 15, color: palette.onBrandOrange)
                    Text(OttlineStrings.tr("공유하기", "Share", locale: locale))
                        .font(OttlineFont.semiBold(14))
                }
                .foregroundStyle(palette.onBrandOrange)
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(palette.brandOrange)
                .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .disabled(recapImage == nil)
        }
    }

    @ViewBuilder
    private func metricCard(label: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(OttlineFont.regular(12))
                .foregroundStyle(palette.mutedInk)
            Text(value)
                .font(OttlineFont.bold(19))
                .foregroundStyle(palette.ink)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .padding(14)
        .frame(maxWidth: .infinity, minHeight: 82, alignment: .topLeading)
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(
            RoundedRectangle(cornerRadius: 8)
                .stroke(palette.border, lineWidth: 1)
        )
    }

    @ViewBuilder
    private func breakdownCard(title: String, rows: [(String, Int)]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(title)
                .font(OttlineFont.semiBold(16))
                .foregroundStyle(palette.ink)

            VStack(spacing: 0) {
                ForEach(Array(rows.enumerated()), id: \.offset) { idx, row in
                    if idx > 0 {
                        Rectangle().fill(palette.border).frame(height: 1)
                    }
                    HStack {
                        Text(row.0)
                            .font(OttlineFont.medium(14))
                            .foregroundStyle(palette.ink)
                        Spacer()
                        Text("\(row.1)")
                            .font(OttlineFont.semiBold(14))
                            .foregroundStyle(palette.primaryAccent)
                    }
                    .padding(.vertical, 11)
                    .padding(.horizontal, 14)
                }
            }
            .background(palette.card)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(palette.border, lineWidth: 1)
            )
        }
    }

    private func formattedTopType(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "-" }
        if let type = TitleType(rawValue: raw.lowercased()) {
            return OttlineStrings.titleTypeLabel(type, locale: locale)
        }
        return raw
    }

    private func statusDisplay(_ raw: String) -> String {
        switch raw.uppercased() {
        case "DONE": return OttlineStrings.tr("봤어요·읽었어요", "Completed", locale: locale)
        case "IN_PROGRESS": return OttlineStrings.tr("보는 중·읽는 중", "In progress", locale: locale)
        case "WISHLIST": return OttlineStrings.tr("보고 싶어요·읽고 싶어요", "Wishlist", locale: locale)
        default: return raw
        }
    }

    private func recapTabButton(_ kind: RecapCardKind, label: String) -> some View {
        let selected = selectedRecapKind == kind
        return Button {
            selectedRecapKind = kind
        } label: {
            Text(label)
                .font(selected ? OttlineFont.semiBold(12.5) : OttlineFont.medium(12.5))
                .foregroundStyle(selected ? palette.onBrandNavy : palette.ink)
                .padding(.horizontal, 10)
                .frame(maxWidth: .infinity, minHeight: 40)
                .background(selected ? palette.brandNavy : palette.paperStrong)
                .clipShape(RoundedRectangle(cornerRadius: 8))
        }
        .buttonStyle(.plain)
    }

    @MainActor
    private func renderCurrentRecap(request: PersonalReportRequest, monthPosters: [SeasonalRecapPoster]) async {
        guard !Task.isCancelled, request == reportRequest,
              let report = loadedReport?.value(for: request)?.report else { return }
        let renderId = UUID()
        localRecapRenderId = renderId
        localRecapImage = nil
        let kind = selectedRecapKind
        renderingRecap = true
        let finalImage = await CardExporter.renderRecapCardImage(
            kind: kind,
            report: report,
            monthPosters: monthPosters,
            nickname: repository.prefs.snapshot.nickname,
            locale: request.locale
        )
        guard !Task.isCancelled, localRecapRenderId == renderId,
              request == reportRequest, kind == selectedRecapKind else { return }
        localRecapImage = ReportRequestResult(
            request: LocalRecapRenderRequest(reportRequest: request, kind: kind),
            value: finalImage
        )
        renderingRecap = false
    }
}

// MARK: - 1b. 2026 YEAR-END RECAP SECTION & B/C SERVER SHARE CARD PREVIEW (#200)

private struct YearEndRecapCoverTile: View {
    let poster: SeasonalRecapPoster

    @Environment(\.ottlinePalette) private var palette
    @State private var loadedImage: UIImage?
    @State private var loadFailed: Bool = false

    private var candidateUrls: [URL] {
        var urls: [URL] = []
        if let canonical = YearEndRecapBuilder.canonicalCoverUrl(poster.posterUrl).flatMap(URL.init(string:)) {
            urls.append(canonical)
        }
        if let raw = poster.posterUrl?.trimmingCharacters(in: .whitespacesAndNewlines),
           let rawUrl = URL(string: raw),
           !urls.contains(rawUrl) {
            urls.append(rawUrl)
        }
        return urls
    }

    var body: some View {
        let displayImage = OttlinePosterImageCache.shared.cachedFirstAvailable(urls: candidateUrls) ?? loadedImage
        VStack(spacing: 6) {
            ZStack {
                RoundedRectangle(cornerRadius: 8)
                    .fill(palette.paperStrong)
                if let displayImage {
                    Image(uiImage: displayImage)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    Text(poster.title)
                        .font(OttlineFont.semiBold(12))
                        .foregroundStyle(palette.mutedInk)
                        .multilineTextAlignment(.center)
                        .lineLimit(4)
                        .padding(8)
                }
            }
            .aspectRatio(2.0 / 3.0, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(palette.border, lineWidth: 1)
            )

            Text(poster.title)
                .font(OttlineFont.medium(12))
                .foregroundStyle(palette.ink)
                .multilineTextAlignment(.center)
                .lineLimit(2)
        }
        .task(id: candidateUrls.map(\.absoluteString).joined(separator: "|") + "|" + poster.titleId) {
            loadFailed = false
            let urls = candidateUrls
            guard !urls.isEmpty else {
                loadedImage = nil
                return
            }
            if let cached = OttlinePosterImageCache.shared.cachedFirstAvailable(urls: urls) {
                loadedImage = cached
                return
            }
            if let fetched = await OttlinePosterImageCache.shared.loadFirstAvailable(urls: urls) {
                loadedImage = fetched
            } else {
                loadedImage = nil
                loadFailed = true
            }
        }
    }
}

private struct YearEndRecapSectionView: View {
    @ObservedObject var repository: OttlineRepository
    let period: YearEndRecapPeriod
    let resolved: ResolvedYearEndRecap
    let metrics: PadLayoutMetrics
    let issueNotice: YearEndRecordIssue?
    let autoOpenPreviewToken: Int
    let account: PersonalReportRequest.Account
    let onStartFirstRecord: () -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale

    @State private var previewOpen: Bool = false
    @State private var selectedTheme: YearEndCardTheme = .film
    @State private var includeMoment: Bool = false
    @State private var renderAttempt: Int = 0
    @State private var renderedImage: ReportRequestResult<YearEndCardRenderRequest, UIImage>?
    @State private var failedRenderRequest: YearEndCardRenderRequest?
    @State private var handledAutoOpenToken: Int = 0
    @State private var statusFeedback: String?
    @State private var statusIsError: Bool = false
    @State private var trackedImpression: Bool = false

    private var recap: SeasonalRecap? { resolved.recap }

    private var hasMomentOption: Bool {
        guard let recap else { return false }
        return YearEndRecapBuilder.moment(from: recap) != nil
    }

    private var isCurrentAccount: Bool {
        let auth = repository.prefs.snapshot
        return account == .init(userId: auth.userId, deviceId: auth.deviceId)
    }

    private var renderRequest: YearEndCardRenderRequest? {
        guard previewOpen, isCurrentAccount, let recap,
              let payload = YearEndRecapBuilder.buildSharePayload(
                  recap: recap,
                  theme: selectedTheme,
                  includeMoment: includeMoment && hasMomentOption
              ) else { return nil }
        return .init(payload: payload, locale: locale, attempt: renderAttempt)
    }

    private func openPreview() {
        guard !previewOpen else { return }
        renderAttempt += 1
        previewOpen = true
    }

    private func autoOpenPreviewIfReady() {
        guard autoOpenPreviewToken > handledAutoOpenToken, recap != nil else { return }
        handledAutoOpenToken = autoOpenPreviewToken
        openPreview()
    }

    private func baseEventProps() -> [String: String] {
        [
            "recapKey": YearEndRecapBuilder.recapKey,
            "source": resolved.source.rawValue,
            "totalLogs": String(recap?.totalLogs ?? 0),
            "posterCount": String(recap?.posters.count ?? 0)
        ]
    }

    private func cardEventProps(payload: YearEndShareCardPayload) -> [String: String] {
        var props = baseEventProps()
        props["theme"] = payload.theme
        props["includeMoment"] = payload.moment != nil ? "true" : "false"
        return props
    }

    private var periodBadgeText: String {
        if period.isJanuary {
            return OttlineStrings.tr("2026년 한 해 동안", "All of 2026", locale: locale)
        }
        return OttlineStrings.tr("올해 지금까지", "2026 so far", locale: locale)
    }

    private func recordCountText(_ count: Int) -> String {
        if locale == "en" {
            return count == 1 ? "1 record" : "\(count) records"
        }
        return "\(count)건의 기록"
    }

    private func mediaBreakdownText(recap: SeasonalRecap) -> String {
        if recap.totalLogs == 1 {
            return OttlineStrings.tr(
                "2026년 타임라인에 남긴 한 편이에요.",
                "One story from your 2026 timeline.",
                locale: locale
            )
        }
        let counts = YearEndRecapBuilder.normalizedTypeCounts(for: recap)
        let parts: [String] = YearEndRecapBuilder.mediaOrder.compactMap { type in
            let n = counts[type.rawValue] ?? 0
            guard n > 0 else { return nil }
            let label = OttlineStrings.titleTypeLabel(type, locale: locale)
            return "\(label) \(n)"
        }
        return parts.joined(separator: " · ")
    }

    private func issueNoticeText(_ issue: YearEndRecordIssue) -> String {
        switch issue {
        case .wishlist:
            return OttlineStrings.tr(
                "보고 싶은 목록에 담아 두었어요. 본 작품이라면 상태를 바꾸거나 다른 작품을 기록해 주세요.",
                "Saved for later. If you’ve started it, change its status or keep a record of another title.",
                locale: locale
            )
        case .newYear:
            return OttlineStrings.tr(
                "2027년 기록으로 남았어요. 2026년 결산에 담으려면 상세에서 감상 날짜를 2026년으로 고쳐 주세요.",
                "Saved as a 2027 record. In its details, change the date to 2026 to include it in your recap.",
                locale: locale
            )
        case .outsideYear:
            return OttlineStrings.tr(
                "타임라인에 보관했어요. 연말 카드에 담으려면 상세에서 2026년 감상 날짜를 확인해 주세요.",
                "Kept on your timeline. Check the watch or read date in its details to include it in your 2026 recap.",
                locale: locale
            )
        }
    }

    private func themeLabel(_ theme: YearEndCardTheme) -> String {
        switch theme {
        case .film:
            return OttlineStrings.tr("시네마 필름", "Cinema film", locale: locale)
        case .postcard:
            return OttlineStrings.tr("오픈 엽서 & 티켓", "Postcard & ticket", locale: locale)
        }
    }

    var body: some View {
        let request = renderRequest
        VStack(alignment: .leading, spacing: 0) {
            Group {
                if metrics.detailTwoColumns, let recap {
                    HStack(alignment: .center, spacing: 24) {
                        summaryColumn
                            .frame(maxWidth: .infinity, alignment: .leading)
                        coverGallery(posters: recap.posters)
                            .frame(maxWidth: .infinity, alignment: .center)
                    }
                } else {
                    VStack(alignment: .leading, spacing: 18) {
                        summaryColumn
                        if let recap {
                            coverGallery(posters: recap.posters)
                                .frame(maxWidth: .infinity, alignment: .center)
                        }
                    }
                }
            }
            .padding(metrics.isSpread ? 22 : 16)

            if previewOpen, recap != nil {
                Rectangle()
                    .fill(palette.border)
                    .frame(height: 1)

                previewStudioSection
                    .padding(metrics.isSpread ? 22 : 16)
            }
        }
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(
            RoundedRectangle(cornerRadius: 8)
                .stroke(palette.border, lineWidth: 1)
        )
        .onAppear {
            if !trackedImpression {
                trackedImpression = true
                repository.trackEvent("year_end_recap_impression", properties: baseEventProps())
            }
            autoOpenPreviewIfReady()
        }
        .onChange(of: autoOpenPreviewToken) { _ in autoOpenPreviewIfReady() }
        .onChange(of: recap != nil) { _ in autoOpenPreviewIfReady() }
        .task(id: request) {
            guard let request, !Task.isCancelled, request == renderRequest else { return }
            renderedImage = nil
            failedRenderRequest = nil
            statusFeedback = nil
            let data = try? await repository.api.renderServerShareCard(request.payload, locale: request.locale)
            guard !Task.isCancelled, request == renderRequest else { return }
            if let data, let image = UIImage(data: data) {
                renderedImage = .init(request: request, value: image)
                repository.trackEvent("year_end_recap_card_generate", properties: cardEventProps(payload: request.payload))
            } else {
                failedRenderRequest = request
            }
        }
    }

    @ViewBuilder
    private var summaryColumn: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(periodBadgeText)
                .font(OttlineFont.semiBold(13))
                .foregroundStyle(palette.mutedInk)

            Text(OttlineStrings.tr("2026년 연말 결산", "Your 2026 recap", locale: locale))
                .font(OttlineFont.bold(22))
                .foregroundStyle(palette.ink)

            if let recap {
                Text(recordCountText(recap.totalLogs))
                    .font(OttlineFont.semiBold(16))
                    .foregroundStyle(palette.ink)

                Text(mediaBreakdownText(recap: recap))
                    .font(OttlineFont.regular(13.5))
                    .foregroundStyle(palette.mutedInk)

                if !previewOpen {
                    Button {
                        openPreview()
                    } label: {
                        HStack(spacing: 6) {
                            OttlineLucideIcon(kind: .sparkles, size: 15, color: palette.onBrandOrange)
                            Text(OttlineStrings.tr("공유 카드 미리보기", "Preview share card", locale: locale))
                                .font(OttlineFont.semiBold(14))
                        }
                        .foregroundStyle(palette.onBrandOrange)
                        .padding(.horizontal, 16)
                        .frame(minHeight: 46)
                        .background(palette.brandOrange)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                    .buttonStyle(.plain)
                    .padding(.top, 4)
                }
            } else {
                Text(OttlineStrings.tr(
                    "2026년 기억에 남은 한 편부터 남겨볼까요?",
                    "Start your 2026 recap with one title",
                    locale: locale
                ))
                .font(OttlineFont.semiBold(16))
                .foregroundStyle(palette.ink)

                Text(
                    resolved.hasWishlist
                    ? OttlineStrings.tr(
                        "보고 싶은 작품을 담아 두었어요. 2026년에 실제로 보고 읽은 작품을 하나 남기면 연말 카드가 열려요.",
                        "You have titles saved for later. Keep a record of something you watched or read in 2026 to open your card.",
                        locale: locale
                    )
                    : OttlineStrings.tr(
                        "보고 읽은 영화·시리즈·책 한 편을 찾아 ‘기록 남기기’를 누르면 연말 공유 카드가 열려요.",
                        "Find a movie, series, or book you watched or read. Tap ‘Keep this record’ to open your year-end card.",
                        locale: locale
                    )
                )
                .font(OttlineFont.regular(13.5))
                .foregroundStyle(palette.mutedInk)
                .lineSpacing(3)

                if let issueNotice {
                    Text(issueNoticeText(issueNotice))
                        .font(OttlineFont.medium(13))
                        .foregroundStyle(palette.primaryAccent)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.paperStrong)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }

                Button(action: onStartFirstRecord) {
                    Text(OttlineStrings.tr("한 편 기록하기", "Keep your first title", locale: locale))
                        .font(OttlineFont.semiBold(14.5))
                        .foregroundStyle(palette.onBrandOrange)
                        .padding(.horizontal, 18)
                        .frame(minHeight: 46)
                        .background(palette.brandOrange)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .padding(.top, 4)
            }

            if resolved.source == .local {
                Text(OttlineStrings.tr(
                    "이 기기에 저장된 기록 기준이에요.",
                    "This recap uses records saved on this device.",
                    locale: locale
                ))
                .font(OttlineFont.regular(12.5))
                .foregroundStyle(palette.mutedInk)
                .padding(.top, 2)
            }
        }
    }

    @ViewBuilder
    private func coverGallery(posters: [SeasonalRecapPoster]) -> some View {
        if posters.count == 1, let single = posters.first {
            YearEndRecapCoverTile(poster: single)
                .frame(maxWidth: 176)
        } else {
            let columns = Array(repeating: GridItem(.flexible(), spacing: 10), count: 3)
            LazyVGrid(columns: columns, alignment: .center, spacing: 12) {
                ForEach(posters.prefix(6), id: \.titleId) { item in
                    YearEndRecapCoverTile(poster: item)
                }
            }
            .frame(maxWidth: 420)
        }
    }

    @ViewBuilder
    private var previewStudioSection: some View {
        if metrics.detailTwoColumns {
            HStack(alignment: .top, spacing: 24) {
                previewControlsColumn
                    .frame(maxWidth: .infinity, alignment: .leading)
                previewImageFrame
                    .frame(width: 280)
            }
        } else {
            VStack(alignment: .leading, spacing: 18) {
                previewControlsColumn
                previewImageFrame
                    .frame(maxWidth: 300)
                    .frame(maxWidth: .infinity, alignment: .center)
            }
        }
    }

    private var previewControlsColumn: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Text(OttlineStrings.tr("공유 카드 미리보기", "Preview share card", locale: locale))
                    .font(OttlineFont.bold(18))
                    .foregroundStyle(palette.ink)
                Spacer()
                Button {
                    previewOpen = false
                } label: {
                    Text(OttlineStrings.tr("미리보기 닫기", "Close preview", locale: locale))
                        .font(OttlineFont.semiBold(13))
                        .foregroundStyle(palette.ink)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 40)
                        .background(palette.paperStrong)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .stroke(palette.border, lineWidth: 1)
                        )
                }
                .buttonStyle(.plain)
            }

            VStack(alignment: .leading, spacing: 8) {
                Text(OttlineStrings.tr("카드 스타일", "Card style", locale: locale))
                    .font(OttlineFont.semiBold(13.5))
                    .foregroundStyle(palette.ink)

                HStack(spacing: 8) {
                    ForEach(YearEndCardTheme.allCases, id: \.self) { style in
                        let selected = selectedTheme == style
                        Button {
                            selectedTheme = style
                            statusFeedback = nil
                        } label: {
                            HStack(spacing: 6) {
                                if selected {
                                    OttlineLucideIcon(kind: .check, size: 14, color: palette.onBrandNavy)
                                }
                                Text(themeLabel(style))
                                    .font(selected ? OttlineFont.semiBold(13.5) : OttlineFont.medium(13.5))
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.85)
                            }
                            .foregroundStyle(selected ? palette.onBrandNavy : palette.ink)
                            .padding(.horizontal, 12)
                            .frame(maxWidth: .infinity, minHeight: 46)
                            .background(selected ? palette.brandNavy : palette.paperStrong)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8)
                                    .stroke(selected ? palette.brandNavy : palette.border, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            if hasMomentOption {
                VStack(alignment: .leading, spacing: 4) {
                    Toggle(isOn: $includeMoment) {
                        Text(OttlineStrings.tr("장소·상황 카드에 담기", "Include place and occasion", locale: locale))
                            .font(OttlineFont.medium(14))
                            .foregroundStyle(palette.ink)
                    }
                    .tint(palette.brandNavy)

                    Text(OttlineStrings.tr(
                        "선택한 경우에만 장소와 상황이 카드에 들어가요.",
                        "Place and occasion appear on the card when you choose to include them.",
                        locale: locale
                    ))
                    .font(OttlineFont.regular(12.5))
                    .foregroundStyle(palette.mutedInk)
                }
                .padding(12)
                .background(palette.paperStrong)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(
                    RoundedRectangle(cornerRadius: 8)
                        .stroke(palette.border, lineWidth: 1)
                )
            }

            if let request = renderRequest, renderedImage?.value(for: request) != nil {
                HStack(spacing: 10) {
                    Button {
                        guard request == renderRequest, let image = renderedImage?.value(for: request) else { return }
                        let properties = cardEventProps(payload: request.payload)
                        CardExporter.saveImageToPhotos(image) { ok in
                            if ok, isCurrentAccount {
                                repository.trackEvent("year_end_recap_card_download", properties: properties)
                            }
                            guard request == renderRequest else { return }
                            if ok {
                                statusIsError = false
                                statusFeedback = OttlineStrings.tr(
                                    "공유 카드를 사진함에 저장했어요.",
                                    "Saved share card to Photos.",
                                    locale: locale
                                )
                            } else {
                                statusIsError = true
                                statusFeedback = OttlineStrings.tr(
                                    "사진 저장 권한을 확인해 주세요.",
                                    "Check Photos permission and try saving again.",
                                    locale: locale
                                )
                            }
                        }
                    } label: {
                        HStack(spacing: 6) {
                            OttlineLucideIcon(kind: .download, size: 15, color: palette.ink)
                            Text(OttlineStrings.tr("이미지 저장", "Save image", locale: locale))
                                .font(OttlineFont.semiBold(14))
                        }
                        .foregroundStyle(palette.ink)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(palette.card)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .stroke(palette.border, lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)

                    Button {
                        guard request == renderRequest, let image = renderedImage?.value(for: request) else { return }
                        let properties = cardEventProps(payload: request.payload)
                        CardExporter.presentImageShareSheet(
                            image,
                            title: OttlineStrings.tr("2026년 연말 결산", "Your 2026 recap", locale: request.locale),
                            fileName: "ottline-2026-recap.png"
                        ) {
                            guard isCurrentAccount else { return }
                            repository.trackEvent("year_end_recap_card_web_share", properties: properties)
                        }
                    } label: {
                        HStack(spacing: 6) {
                            OttlineLucideIcon(kind: .share2, size: 15, color: palette.onBrandOrange)
                            Text(OttlineStrings.tr("이미지 공유", "Share image", locale: locale))
                                .font(OttlineFont.semiBold(14))
                        }
                        .foregroundStyle(palette.onBrandOrange)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(palette.brandOrange)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                    .buttonStyle(.plain)
                }
            }

            if let statusFeedback {
                Text(statusFeedback)
                    .font(OttlineFont.medium(13))
                    .foregroundStyle(statusIsError ? palette.danger : palette.success)
            }
        }
    }

    private var previewImageFrame: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 8)
                .fill(palette.paperStrong)
                .overlay(
                    RoundedRectangle(cornerRadius: 8)
                        .stroke(palette.border, lineWidth: 1)
                )

            if let image = renderedImage?.value(for: renderRequest) {
                Image(uiImage: image)
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .accessibilityLabel(
                        locale == "en"
                            ? "2026 share card in the \(themeLabel(selectedTheme)) style"
                            : "\(themeLabel(selectedTheme)) 스타일의 2026년 공유 카드"
                    )
            } else if let failedRenderRequest, failedRenderRequest == renderRequest {
                VStack(spacing: 12) {
                    Text(OttlineStrings.tr(
                        "공유 카드를 만들려면 인터넷 연결을 확인한 뒤 다시 시도해 주세요.",
                        "Check your internet connection and try making the share card again.",
                        locale: locale
                    ))
                    .font(OttlineFont.regular(13))
                    .foregroundStyle(palette.mutedInk)
                    .multilineTextAlignment(.center)

                    Button {
                        renderAttempt += 1
                    } label: {
                        HStack(spacing: 5) {
                            OttlineLucideIcon(kind: .rotateCcw, size: 14, color: palette.ink)
                            Text(OttlineStrings.tr("다시 시도", "Try again", locale: locale))
                                .font(OttlineFont.semiBold(13.5))
                        }
                        .foregroundStyle(palette.ink)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 42)
                        .background(palette.card)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .stroke(palette.border, lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)
                }
                .padding(20)
            } else {
                VStack(spacing: 10) {
                    ProgressView()
                    Text(OttlineStrings.tr(
                        "공유 카드를 만드는 중이에요…",
                        "Making your share card…",
                        locale: locale
                    ))
                    .font(OttlineFont.regular(13))
                    .foregroundStyle(palette.mutedInk)
                }
                .padding(20)
            }
        }
        .aspectRatio(9.0 / 16.0, contentMode: .fit)
    }
}

// MARK: - 2. KDC BOOKSHELF SCREEN (`000`~`900`)

public struct BookshelfScreen: View {
    @ObservedObject public var repository: OttlineRepository
    public var initialKdcMajor: Int? = nil
    public var onBack: () -> Void
    public var onOpenTitleDetail: (String) -> Void
    public var onOpenQuickRecordBook: () -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.ottlineViewportWidth) private var viewportWidth

    private var metrics: PadLayoutMetrics {
        PadLayoutMetrics.resolve(horizontalSizeClass: horizontalSizeClass, viewportWidth: viewportWidth)
    }

    @State private var selectedMajor: Int? = nil
    @State private var retrying: Bool = false

    public var body: some View {
        let (gridShelves, unclassified) = BookshelfBuilder.buildShelfGrid(
            logs: repository.logs,
            classificationsByIsbn: repository.bookClassifications
        )
        let totalBooks = gridShelves.reduce(0) { $0 + $1.books.count } + unclassified.count
        let visibleShelves: [BookshelfSection] = {
            if let selectedMajor {
                return gridShelves.filter { $0.major == selectedMajor }
            }
            return gridShelves.filter { !$0.books.isEmpty }
        }()

        VStack(spacing: 0) {
            subScreenHeader(
                title: OttlineStrings.tr("내 서가 (KDC 000~900)", "My Bookshelf (KDC 000-900)", locale: locale),
                onBack: onBack,
                metrics: metrics
            )

            GeometryReader { scrollGeo in
                ScrollView {
                    OttlineStickyFooterLayout(
                        minHeight: scrollGeo.size.height,
                        topPadding: 16,
                        bottomPadding: 24,
                        minSpacing: 20
                    ) {
                        VStack(alignment: .leading, spacing: 20) {
                    Text(OttlineStrings.tr(
                        "한국십진분류법(KDC) 대분류 기준으로 정리한 \(totalBooks)권의 책이에요.",
                        "\(totalBooks) books organized by Korean Decimal Classification (000–900).",
                        locale: locale
                    ))
                    .font(OttlineFont.regular(13.5))
                    .foregroundStyle(palette.mutedInk)

                    // KDC Overview Grid (2-col Compact / 3-col Portrait / 5-col Wide)
                    let kdcColumns = Array(
                        repeating: GridItem(.flexible(), spacing: 8),
                        count: metrics.kdcOverviewColumns
                    )
                    LazyVGrid(columns: kdcColumns, spacing: 8) {
                        ForEach(gridShelves) { shelf in
                            let isSelected = selectedMajor != nil && selectedMajor == shelf.major
                            Button {
                                if selectedMajor == shelf.major {
                                    selectedMajor = nil
                                } else {
                                    selectedMajor = shelf.major
                                }
                            } label: {
                                HStack(spacing: 8) {
                                    Text(shelf.codeLabel)
                                        .font(.system(size: 12.5, weight: .bold, design: .monospaced))
                                        .foregroundStyle(isSelected ? palette.onBrandNavy : palette.primaryAccent)
                                        .padding(.horizontal, 7)
                                        .padding(.vertical, 4)
                                        .background(isSelected ? palette.brandNavy : palette.paperStrong)
                                        .clipShape(RoundedRectangle(cornerRadius: 6))

                                    Text(locale == "en" ? shelf.titleEn : shelf.titleKo)
                                        .font(isSelected ? OttlineFont.semiBold(13.5) : OttlineFont.medium(13.5))
                                        .foregroundStyle(palette.ink)
                                        .lineLimit(1)

                                    Spacer(minLength: 4)

                                    Text("\(shelf.books.count)")
                                        .font(OttlineFont.semiBold(13))
                                        .foregroundStyle(shelf.books.isEmpty ? palette.subtleInk : palette.primaryAccent)
                                }
                                .padding(.horizontal, 12)
                                .frame(minHeight: 48)
                                .background(isSelected ? palette.paperStrong : palette.card)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 8)
                                        .stroke(isSelected ? palette.primaryAccent : palette.border, lineWidth: isSelected ? 1.5 : 1)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    if totalBooks == 0 {
                        VStack(spacing: 12) {
                            Text(OttlineStrings.tr("아직 서가에 꽂힌 책이 없어요.", "No books on your shelf yet.", locale: locale))
                                .font(OttlineFont.medium(15))
                                .foregroundStyle(palette.mutedInk)
                            Button(action: onOpenQuickRecordBook) {
                                Text(OttlineStrings.tr("첫 책 기록 남기기", "Log your first book", locale: locale))
                                    .font(OttlineFont.semiBold(14.5))
                                    .foregroundStyle(palette.onBrandOrange)
                                    .padding(.horizontal, 20)
                                    .frame(minHeight: 48)
                                    .background(palette.brandOrange)
                                    .clipShape(RoundedRectangle(cornerRadius: 8))
                            }
                            .buttonStyle(.plain)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 44)
                        .background(palette.card)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .stroke(palette.border, lineWidth: 1)
                        )
                    } else {
                        if selectedMajor != nil {
                            Button {
                                selectedMajor = nil
                            } label: {
                                Text(OttlineStrings.tr("모든 책칸 보기", "Show all shelves", locale: locale))
                                    .font(OttlineFont.semiBold(13))
                                    .foregroundStyle(palette.primaryAccent)
                            }
                            .buttonStyle(.plain)
                        }

                        ForEach(visibleShelves) { sec in
                            shelfSectionCard(
                                codeLabel: sec.codeLabel,
                                title: locale == "en" ? sec.titleEn : sec.titleKo,
                                books: sec.books
                            )
                        }

                        // Unclassified / Waiting Area
                        if selectedMajor == nil && !unclassified.isEmpty {
                            VStack(alignment: .leading, spacing: 12) {
                                HStack {
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text(BookshelfBuilder.waitingCopy(locale: locale))
                                            .font(OttlineFont.semiBold(15))
                                            .foregroundStyle(palette.ink)
                                        Text(OttlineStrings.tr(
                                            "분류 정보가 확인되면 해당 KDC 책칸으로 자동 이동해요.",
                                            "Once classification resolves, these move to their KDC shelf automatically.",
                                            locale: locale
                                        ))
                                        .font(OttlineFont.regular(12.5))
                                        .foregroundStyle(palette.mutedInk)
                                    }
                                    Spacer()
                                    Button {
                                        Task { await retryClassifications() }
                                    } label: {
                                        HStack(spacing: 5) {
                                            if retrying {
                                                ProgressView().scaleEffect(0.75)
                                            } else {
                                                OttlineLucideIcon(kind: .rotateCcw, size: 13.5, color: palette.primaryAccent)
                                            }
                                            Text(OttlineStrings.tr("분류 다시 확인", "Recheck", locale: locale))
                                                .font(OttlineFont.semiBold(13))
                                        }
                                        .foregroundStyle(palette.primaryAccent)
                                        .padding(.horizontal, 12)
                                        .frame(minHeight: 38)
                                        .background(palette.paperStrong)
                                        .clipShape(RoundedRectangle(cornerRadius: 8))
                                    }
                                    .buttonStyle(.plain)
                                    .disabled(retrying)
                                }

                                shelfBooksRow(unclassified)
                            }
                            .padding(16)
                            .background(palette.card)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8)
                                    .stroke(palette.border, lineWidth: 1)
                            )
                        }
                    }
                        }

                        OttlineAppFooter(bottomPadding: 0)
                    }
                    .ottlineContentContainer(metrics)
                }
            }
        }
        .background(palette.background)
        .onAppear {
            if selectedMajor == nil {
                selectedMajor = initialKdcMajor
            }
            repository.trackEvent("bookshelf_open")
        }
        .task(id: "\(locale)|\(repository.logs.filter { $0.title.type == .book }.count)|\(Set(repository.logs.filter { $0.title.type == .book }.compactMap { BookshelfBuilder.normalizeBookIsbn13($0.title) }).count)") {
            let books = repository.logs.map(\.title).filter { $0.type == .book }
            await repository.ensureBookClassificationsCached(titles: books)
        }
    }

    @ViewBuilder
    private func shelfSectionCard(codeLabel: String, title: String, books: [BookshelfBookItem]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(codeLabel)
                    .font(.system(size: 13, weight: .bold, design: .monospaced))
                    .foregroundStyle(palette.primaryAccent)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(palette.paperStrong)
                    .clipShape(RoundedRectangle(cornerRadius: 6))

                Text(title)
                    .font(OttlineFont.semiBold(17))
                    .foregroundStyle(palette.ink)

                Spacer()

                Text("\(books.count)")
                    .font(OttlineFont.medium(13))
                    .foregroundStyle(palette.mutedInk)
            }

            if books.isEmpty {
                Text(OttlineStrings.tr("이 책칸에는 아직 책이 없어요.", "No books in this shelf yet.", locale: locale))
                    .font(OttlineFont.regular(13))
                    .foregroundStyle(palette.subtleInk)
                    .padding(.vertical, 8)
            } else {
                shelfBooksRow(books)
            }
        }
        .padding(16)
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(
            RoundedRectangle(cornerRadius: 8)
                .stroke(palette.border, lineWidth: 1)
        )
    }

    @ViewBuilder
    private func shelfBooksRow(_ books: [BookshelfBookItem]) -> some View {
        if metrics.isSpread {
            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: 104, maximum: 132), spacing: 16)],
                alignment: .leading,
                spacing: 16
            ) {
                ForEach(books) { book in
                    shelfBookItemButton(book, width: 100, height: 145, fluid: true)
                }
            }
        } else {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 14) {
                    ForEach(books) { book in
                        shelfBookItemButton(book, width: 84, height: 122, fluid: false)
                    }
                }
            }
        }
    }

    private func shelfBookItemButton(_ book: BookshelfBookItem, width: CGFloat, height: CGFloat, fluid: Bool) -> some View {
        Button {
            onOpenTitleDetail(book.representativeLog.title.id)
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                PosterImage(
                    posterUrl: book.representativeLog.title.posterUrl,
                    titleName: book.representativeLog.title.name,
                    titleType: .book,
                    width: width,
                    height: height,
                    cornerRadius: 6
                )
                Text(book.representativeLog.title.name)
                    .font(OttlineFont.semiBold(13))
                    .foregroundStyle(palette.ink)
                    .lineLimit(2)
                    .multilineTextAlignment(.leading)
                    .frame(width: fluid ? nil : width, alignment: .leading)
                    .frame(maxWidth: fluid ? .infinity : nil, alignment: .leading)
            }
        }
        .buttonStyle(.plain)
    }

    private func retryClassifications() async {
        guard !retrying else { return }
        retrying = true
        let books = repository.logs.map(\.title).filter { $0.type == .book }
        await repository.ensureBookClassificationsCached(titles: books, forceRetryNotFound: true)
        retrying = false
    }
}

// MARK: - 3. FEEDBACK & SUPPORT THREADS SCREEN

public struct FeedbackScreen: View {
    @ObservedObject public var repository: OttlineRepository
    public var prefilledBody: String?
    public var onConsumePrefill: () -> Void
    public var onBack: () -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.ottlineViewportWidth) private var viewportWidth

    private var metrics: PadLayoutMetrics {
        PadLayoutMetrics.resolve(horizontalSizeClass: horizontalSizeClass, viewportWidth: viewportWidth)
    }

    @State private var threads: [FeedbackThreadSummary] = []
    @State private var activeDetail: FeedbackThreadDetail?
    @State private var loading: Bool = true
    @State private var category: FeedbackCategory = .idea
    @State private var subject: String = ""
    @State private var bodyText: String = ""
    @State private var submitting: Bool = false

    public var body: some View {
        VStack(spacing: 0) {
            subScreenHeader(
                title: activeDetail?.subject ?? OttlineStrings.tr("내 문의함", "My inbox", locale: locale),
                onBack: {
                    if activeDetail != nil {
                        activeDetail = nil
                    } else {
                        onBack()
                    }
                },
                metrics: metrics
            )

            GeometryReader { scrollGeo in
                ScrollView {
                    OttlineStickyFooterLayout(
                        minHeight: scrollGeo.size.height,
                        topPadding: 16,
                        bottomPadding: 24,
                        minSpacing: 20
                    ) {
                        VStack(alignment: .leading, spacing: 14) {
                            if let detail = activeDetail {
                        HStack {
                            Text(OttlineStrings.feedbackCategoryLabel(detail.category, locale: locale))
                                .font(OttlineFont.medium(12))
                                .foregroundStyle(palette.mutedInk)
                            Spacer()
                            Text(OttlineStrings.feedbackStatusLabel(detail.status, locale: locale))
                                .font(OttlineFont.semiBold(12))
                                .foregroundStyle(palette.primaryAccent)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 4)
                                .background(palette.paperStrong)
                                .clipShape(Capsule())
                        }

                        ForEach(detail.messages) { msg in
                            let isAdmin = msg.authorRole == .admin
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(isAdmin
                                        ? OttlineStrings.tr("ottline 답변", "ottline team", locale: locale)
                                        : OttlineStrings.tr("내 문의", "My message", locale: locale)
                                    )
                                    .font(OttlineFont.semiBold(12))
                                    .foregroundStyle(palette.primaryAccent)
                                    Spacer()
                                    Text(RecordDate.formatDisplayDate(msg.createdAt, locale: locale))
                                        .font(OttlineFont.regular(11.5))
                                        .foregroundStyle(palette.subtleInk)
                                }

                                Text(msg.body)
                                    .font(OttlineFont.regular(14))
                                    .foregroundStyle(palette.ink)
                                    .lineSpacing(3)
                            }
                            .padding(14)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(isAdmin ? palette.paperStrong : palette.card)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8)
                                    .stroke(palette.border, lineWidth: 1)
                            )
                        }

                        Text(OttlineStrings.tr(
                            "ottline 팀의 답변이 등록되면 이 화면에서 바로 확인할 수 있어요. 추가 문의가 필요하면 새 문의를 남겨주세요.",
                            "When the ottline team replies, it will appear right here. Start a new message if you need anything else.",
                            locale: locale
                        ))
                        .font(OttlineFont.regular(12.5))
                        .foregroundStyle(palette.mutedInk)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.paperStrong)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    } else {
                        Text(OttlineStrings.tr(
                            "질문이나 불편한 점, 아이디어를 남겨주세요. ottline의 답변도 여기에서 확인할 수 있어요.",
                            "Send a question, report a problem, or share an idea. Replies from the ottline team appear here.",
                            locale: locale
                        ))
                        .font(OttlineFont.regular(13))
                        .foregroundStyle(palette.mutedInk)

                        if metrics.detailTwoColumns {
                            HStack(alignment: .top, spacing: 20) {
                                feedbackComposerCard
                                    .frame(maxWidth: 440)
                                feedbackThreadListSection
                                    .frame(maxWidth: .infinity, alignment: .topLeading)
                            }
                        } else {
                            feedbackComposerCard
                            feedbackThreadListSection
                        }
                    }
                        }

                        OttlineAppFooter(bottomPadding: 0)
                    }
                    .ottlineContentContainer(metrics)
                }
            }
        }
        .background(palette.background)
        .onAppear {
            if let pre = prefilledBody, !pre.isEmpty {
                category = .bug
                subject = locale == "en" ? "Content Report" : "콘텐츠 신고"
                bodyText = pre
                onConsumePrefill()
            }
        }
        .task {
            await reloadThreads()
        }
    }

    private var feedbackComposerCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(OttlineStrings.tr("문의 남기기", "Send a message", locale: locale))
                .font(OttlineFont.semiBold(16))
                .foregroundStyle(palette.ink)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(FeedbackCategory.allCases, id: \.self) { cat in
                        let selected = category == cat
                        Button {
                            category = cat
                        } label: {
                            Text(OttlineStrings.feedbackCategoryLabel(cat, locale: locale))
                                .font(selected ? OttlineFont.semiBold(12.5) : OttlineFont.regular(12.5))
                                .foregroundStyle(selected ? palette.onBrandNavy : palette.ink)
                                .padding(.horizontal, 12)
                                .frame(minHeight: 36)
                                .background(selected ? palette.brandNavy : palette.paperStrong)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            TextField(
                OttlineStrings.tr("예: 기록 연결 코드가 보이지 않아요", "Example: I can’t find my connection code", locale: locale),
                text: $subject
            )
            .font(OttlineFont.regular(14))
            .padding(12)
            .background(palette.background)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(palette.border, lineWidth: 1)
            )

            TextField(
                OttlineStrings.tr(
                    "무엇이 궁금한지, 어떤 상황에서 문제가 발생했는지 자세히 남겨주세요.",
                    "Tell us what you are trying to do and what went wrong.",
                    locale: locale
                ),
                text: $bodyText,
                axis: .vertical
            )
            .lineLimit(3...6)
            .font(OttlineFont.regular(14))
            .padding(12)
            .background(palette.background)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(palette.border, lineWidth: 1)
            )

            Button {
                Task { await createThread() }
            } label: {
                Text(submitting
                    ? OttlineStrings.tr("보내는 중…", "Sending…", locale: locale)
                    : OttlineStrings.tr("문의 보내기", "Send message", locale: locale)
                )
                .font(OttlineFont.semiBold(14.5))
                .foregroundStyle(palette.onBrandOrange)
                .frame(maxWidth: .infinity, minHeight: 48)
                .background(palette.brandOrange)
                .clipShape(RoundedRectangle(cornerRadius: 8))
            }
            .buttonStyle(.plain)
            .disabled(bodyText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || submitting)
        }
        .padding(16)
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(
            RoundedRectangle(cornerRadius: 8)
                .stroke(palette.border, lineWidth: 1)
        )
    }

    private var feedbackThreadListSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(OttlineStrings.tr("내 문의 목록", "My messages", locale: locale))
                .font(OttlineFont.semiBold(16))
                .foregroundStyle(palette.ink)
                .padding(.top, metrics.detailTwoColumns ? 0 : 4)

            if threads.isEmpty && !loading {
                Text(OttlineStrings.tr("아직 보낸 문의가 없어요.", "You haven’t sent any messages yet.", locale: locale))
                    .font(OttlineFont.regular(13.5))
                    .foregroundStyle(palette.mutedInk)
                    .padding(.vertical, 12)
            }

            ForEach(threads) { t in
                Button {
                    Task {
                        activeDetail = try? await repository.api.getFeedbackThreadDetail(threadId: t.id)
                    }
                } label: {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text((t.subject?.isEmpty == false)
                                ? t.subject!
                                : OttlineStrings.feedbackCategoryLabel(t.category, locale: locale)
                            )
                            .font(OttlineFont.semiBold(14.5))
                            .foregroundStyle(palette.ink)
                            Spacer()
                            Text(OttlineStrings.feedbackStatusLabel(t.status, locale: locale))
                                .font(OttlineFont.semiBold(12))
                                .foregroundStyle(palette.primaryAccent)
                        }
                        if let preview = t.lastMessagePreview, !preview.isEmpty {
                            Text(preview)
                                .font(OttlineFont.regular(13))
                                .foregroundStyle(palette.mutedInk)
                                .lineLimit(2)
                        }
                    }
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(
                        RoundedRectangle(cornerRadius: 8)
                            .stroke(palette.border, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func reloadThreads() async {
        loading = true
        _ = try? await repository.ensureAuthenticated()
        threads = (try? await repository.api.getFeedbackThreads()) ?? []
        loading = false
    }

    private func createThread() async {
        let trimmed = bodyText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !submitting else { return }
        submitting = true
        _ = try? await repository.ensureAuthenticated()
        if let created = try? await repository.api.createFeedbackThread(category: category, subject: subject, body: trimmed) {
            subject = ""
            bodyText = ""
            activeDetail = created
            await reloadThreads()
        }
        submitting = false
    }
}

// MARK: - 4. GUIDES, ABOUT, FAQ & PRIVACY SCREEN

public enum GuideInfoMode: Equatable, Sendable {
    case guides
    case about
    case faq
    case privacy
}

private struct GuideArticleItem: Identifiable {
    let slug: String
    let titleKo: String
    let titleEn: String
    let summaryKo: String
    let summaryEn: String
    let bodyKo: String
    let bodyEn: String
    var id: String { slug }
}

private let canonicalGuideArticles: [GuideArticleItem] = [
    GuideArticleItem(
        slug: "ott-watch-log-guide",
        titleKo: "OTT 시청 기록 남기기 가이드",
        titleEn: "How to keep a calm OTT watch log",
        summaryKo: "별점이나 긴 리뷰 없이 10초 안에 작품을 남기는 방법",
        summaryEn: "Log what you watched in seconds without star pressure",
        bodyKo: "ottline은 영화, 시리즈, 책을 3가지 상태(봤어요·보는 중·보고 싶어요)로 먼저 가볍게 남겨요. 날짜, 플랫폼, 장소와 함께한 사람, 짧은 한 줄 메모는 남기고 싶을 때만 덧붙이면 돼요.",
        bodyEn: "Start by tapping Watched, Watching, or Want to watch. Add the date, platform, place, company, or a one-line note only when you feel like remembering it."
    ),
    GuideArticleItem(
        slug: "netflix-watch-history-log",
        titleKo: "넷플릭스·티빙 기록 한곳에 모으기",
        titleEn: "Unify records across Netflix and other platforms",
        summaryKo: "플랫폼이 달라도 하나의 타임라인에서 이어서 보는 법",
        summaryEn: "Keep records from multiple services in one personal timeline",
        bodyKo: "서비스가 바뀌거나 구독을 해지해도 내 타임라인에는 그대로 남아요. 그날의 플랫폼을 함께 기록해 두면 나중에 어디에서 무엇을 즐겼는지 바로 찾을 수 있어요.",
        bodyEn: "Even if you pause a subscription or switch apps, your timeline stays intact. Tagging the platform helps you remember where each story happened."
    ),
    GuideArticleItem(
        slug: "series-season-episode-tracker",
        titleKo: "시리즈 시즌·에피소드 이어보기",
        titleEn: "Tracking series seasons and episodes",
        summaryKo: "몇 화까지 봤는지 기억나지 않을 때 시즌·에피소드 남기기",
        summaryEn: "Keep your place across long series and returning seasons",
        bodyKo: "시리즈를 선택하면 시즌과 에피소드 번호를 함께 기록할 수 있어요. 홈의 ‘이어보는 이야기’에서 최근 보던 작품을 바로 열어 다음 회차로 고쳐 남길 수 있어요.",
        bodyEn: "When logging a series, pick the current season and episode. Active series appear under continuing stories on Home for quick updates."
    ),
    GuideArticleItem(
        slug: "book-movie-unified-log",
        titleKo: "영화·시리즈·책 함께 기록하고 KDC 서가로 보기",
        titleEn: "Movies, series, and books together + KDC shelf",
        summaryKo: "원작 책과 영상 작품을 하나의 흐름으로 정리하는 방법",
        summaryEn: "Keep books and screen stories on one timeline with KDC shelves",
        bodyKo: "한 작품의 소설과 영화를 나란히 기록하고, 책 기록은 한국십진분류법(KDC 000~900) 기준의 내 서가에서 분야별로 모아볼 수 있어요.",
        bodyEn: "Log adaptations side-by-side with books. Korean Decimal Classification (KDC 000-900) automatically organizes your books on My bookshelf."
    ),
    GuideArticleItem(
        slug: "watch-log-with-context",
        titleKo: "언제 어디서 누구와 — 맥락 있는 기록",
        titleEn: "Recording the moment: when, where, with whom",
        summaryKo: "작품과 함께 그날의 공기를 기억하는 방법",
        summaryEn: "Preserve the setting and company around what you watched",
        bodyKo: "홈의 ‘그날의 순간 다시 보기’나 타임라인의 맥락 필터로 집, 극장, 카페, 혼자 혹은 친구와 함께했던 기록만 골라 다시 꺼내 볼 수 있어요.",
        bodyEn: "Add optional place and companion context so you can revisit quiet nights at home, theater trips, or weekend watches with friends."
    ),
    GuideArticleItem(
        slug: "multi-device-sync-without-login",
        titleKo: "회원가입 없이 여러 기기 연결하기",
        titleEn: "Sync devices with a record connection code (no login)",
        summaryKo: "기록 연결 코드 하나로 웹·iPhone·iPad·Mac·Android·Windows 이어보기",
        summaryEn: "Carry one timeline across Web, iPhone, iPad, Mac, Android, and Windows",
        bodyKo: "내 공간에서 발급된 기록 연결 코드를 다른 기기의 내 공간에 입력하면 기존 기록이 하나로 합쳐지고 동기화돼요.",
        bodyEn: "Open My space on any device to view or enter your record connection code and merge records onto one shared timeline."
    )
]

public struct GuideInfoScreen: View {
    public var initialSlug: String? = nil
    public var mode: GuideInfoMode = .guides
    public var onBack: () -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.ottlineViewportWidth) private var viewportWidth

    private var metrics: PadLayoutMetrics {
        PadLayoutMetrics.resolve(horizontalSizeClass: horizontalSizeClass, viewportWidth: viewportWidth)
    }
    @State private var activeSlug: String?

    private var headerTitle: String {
        switch mode {
        case .guides: return OttlineStrings.tr("기록 가이드", "Recording guides", locale: locale)
        case .about: return OttlineStrings.tr("ottline 소개", "About ottline", locale: locale)
        case .faq: return OttlineStrings.tr("자주 묻는 질문", "FAQ", locale: locale)
        case .privacy: return OttlineStrings.tr("개인정보처리방침", "Privacy policy", locale: locale)
        }
    }

    public var body: some View {
        VStack(spacing: 0) {
            subScreenHeader(title: headerTitle, onBack: onBack, metrics: metrics)

            GeometryReader { scrollGeo in
                ScrollView {
                    OttlineStickyFooterLayout(
                        minHeight: scrollGeo.size.height,
                        topPadding: 16,
                        bottomPadding: 24,
                        minSpacing: 20
                    ) {
                        VStack(alignment: .leading, spacing: 14) {
                            switch mode {
                            case .guides:
                                guidesBody
                            case .about:
                                aboutBody
                            case .faq:
                                faqBody
                            case .privacy:
                                privacyBody
                            }
                        }

                        OttlineAppFooter(bottomPadding: 0)
                    }
                    .ottlineContentContainer(metrics)
                }
            }
        }
        .background(palette.background)
        .onAppear {
            if activeSlug == nil {
                activeSlug = initialSlug
            }
        }
    }

    @ViewBuilder
    private var guidesBody: some View {
        if let slug = activeSlug, let article = canonicalGuideArticles.first(where: { $0.slug == slug }) {
            Button {
                activeSlug = nil
            } label: {
                HStack(spacing: 4) {
                    OttlineLucideIcon(kind: .chevronLeft, size: 16, color: palette.primaryAccent)
                    Text(OttlineStrings.tr("가이드 목록으로", "All guides", locale: locale))
                        .font(OttlineFont.semiBold(13.5))
                        .foregroundStyle(palette.primaryAccent)
                }
            }
            .buttonStyle(.plain)

            infoCard(
                title: locale == "en" ? article.titleEn : article.titleKo,
                body: locale == "en" ? article.bodyEn : article.bodyKo
            )
        } else if metrics.isSpread {
            LazyVGrid(
                columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)],
                spacing: 12
            ) {
                ForEach(canonicalGuideArticles) { article in
                    guideArticleRowButton(article, fillHeight: true)
                }
            }
        } else {
            ForEach(canonicalGuideArticles) { article in
                guideArticleRowButton(article, fillHeight: false)
            }
        }
    }

    private func guideArticleRowButton(_ article: GuideArticleItem, fillHeight: Bool) -> some View {
        Button {
            activeSlug = article.slug
        } label: {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 6) {
                    Text(locale == "en" ? article.titleEn : article.titleKo)
                        .font(OttlineFont.semiBold(15.5))
                        .foregroundStyle(palette.primaryAccent)
                        .multilineTextAlignment(.leading)
                    Text(locale == "en" ? article.summaryEn : article.summaryKo)
                        .font(OttlineFont.regular(13.5))
                        .foregroundStyle(palette.mutedInk)
                        .multilineTextAlignment(.leading)
                }
                Spacer(minLength: 0)
                OttlineLucideIcon(kind: .chevronRight, size: 16, color: palette.subtleInk)
            }
            .padding(16)
            .frame(maxWidth: .infinity, maxHeight: fillHeight ? .infinity : nil, alignment: .topLeading)
            .background(palette.card)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private var aboutBody: some View {
        infoCard(
            title: OttlineStrings.tr("한 손 수첩처럼 가벼운 기록장", "A pocket notebook for stories", locale: locale),
            body: OttlineStrings.tr(
                "ottline(오티티라인)은 오늘 보고 읽은 영화·시리즈·책과 그날의 순간을 조용히 모아두는 개인 기록 서비스예요. 로그인이나 별점 부담 없이 바로 남기고, 기록 연결 코드 하나로 어떤 기기에서든 이어볼 수 있어요.",
                "ottline is a calm personal notebook for movies, series, and books you want to remember—no account wall or star-rating pressure.",
                locale: locale
            )
        )

        VStack(alignment: .leading, spacing: 10) {
            Text(OttlineStrings.tr("만날 수 있는 곳", "Available channels", locale: locale))
                .font(OttlineFont.semiBold(16))
                .foregroundStyle(palette.ink)

            let channels: [(String, String, String?)] = [
                ("Web / PWA", "https://ottline.app", "https://ottline.app"),
                ("Android (Google Play)", "app.ottline", "https://play.google.com/store/apps/details?id=app.ottline"),
                ("iPhone · iPad (App Store)", "ottline", "https://apps.apple.com/app/ottline/id6780318110"),
                ("macOS (Mac App Store)", "ottline", "https://apps.apple.com/app/id6780318110?platform=mac"),
                ("Windows (Microsoft Store)", "ottline", "https://apps.microsoft.com/detail/9NSVNZGDMGF5"),
                (OttlineStrings.tr("브라우저 확장", "Browser extensions", locale: locale), "Chrome · Edge · Whale", nil),
                (OttlineStrings.tr("토스 미니앱", "Toss mini app", locale: locale), OttlineStrings.tr("내 OTT 타임라인", "My OTT Timeline", locale: locale), nil)
            ]

            VStack(spacing: 0) {
                ForEach(Array(channels.enumerated()), id: \.offset) { idx, ch in
                    if idx > 0 {
                        Rectangle().fill(palette.border).frame(height: 1)
                    }
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(ch.0)
                                .font(OttlineFont.semiBold(14))
                                .foregroundStyle(palette.ink)
                            Text(ch.1)
                                .font(OttlineFont.regular(12.5))
                                .foregroundStyle(palette.mutedInk)
                        }
                        Spacer()
                        if let raw = ch.2, let url = URL(string: raw) {
                            Link(destination: url) {
                                OttlineLucideIcon(kind: .externalLink, size: 15, color: palette.primaryAccent)
                            }
                        }
                    }
                    .padding(.vertical, 10)
                }
            }
        }
        .padding(16)
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(
            RoundedRectangle(cornerRadius: 8)
                .stroke(palette.border, lineWidth: 1)
        )
    }

    @ViewBuilder
    private var faqBody: some View {
        let faqs: [(String, String)] = [
            (
                OttlineStrings.tr("Q1. 회원가입 없이 어떻게 기기를 연결하나요?", "Q1. How do devices sync without a login?", locale: locale),
                OttlineStrings.tr("첫 기록이 동기화되면 발급되는 기록 연결 코드를 다른 기기의 ‘내 공간’에 입력하면 기존 기록이 합쳐지고 동기화돼요.", "Your first sync issues a record connection code. Enter it in My space on another device to link and merge timelines.", locale: locale)
            ),
            (
                OttlineStrings.tr("Q2. 남긴 기록은 왜 삭제 버튼이 없나요?", "Q2. Why is there no delete button per record?", locale: locale),
                OttlineStrings.tr("ottline은 개별 기록을 지우는 대신 상태·느낌·메모 수정과 변경 이력을 쌓아 기록의 흐름을 남겨요. 기기 초기화나 전체 삭제는 내 공간에서 할 수 있어요.", "Records evolve through edits and saved history snapshots rather than per-item deletion. Device resets and account deletion are available in My space.", locale: locale)
            ),
            (
                OttlineStrings.tr("Q3. 내 메모가 다른 사람에게 보이나요?", "Q3. Are my notes public?", locale: locale),
                OttlineStrings.tr("아니요. 날짜, 플랫폼, 장소, 메모는 기본적으로 내 타임라인에만 저장되며 ‘함께 나누기’를 직접 선택했을 때만 공개 이야기에 올라가요.", "No. Dates, moments, and notes stay private on your timeline unless you explicitly choose to share in Together.", locale: locale)
            ),
            (
                OttlineStrings.tr("Q4. 오프라인에서도 기록할 수 있나요?", "Q4. Can I log offline?", locale: locale),
                OttlineStrings.tr("네. 기기 안에 먼저 저장되고 동기화 대기열에 보관됐다가, 네트워크가 연결되면 자동으로 서버와 맞춰져요.", "Yes. Records are saved on this device first and sync automatically when you’re back online.", locale: locale)
            ),
            (
                OttlineStrings.tr("Q5. 내 서가(KDC)는 어떻게 분류되나요?", "Q5. How does My bookshelf sort books?", locale: locale),
                OttlineStrings.tr("기록한 책의 ISBN 판본을 기준으로 한국십진분류법(000~900) 대분류 책칸에 자동 정리돼요.", "Books are grouped by ISBN-13 and automatically shelved under Korean Decimal Classification (000–900).", locale: locale)
            ),
            (
                OttlineStrings.tr("Q6. 로컬 초기화와 서버 전체 삭제의 차이는 무엇인가요?", "Q6. Local reset vs. delete all server data?", locale: locale),
                OttlineStrings.tr("로컬 데이터 초기화는 현재 기기의 캐시와 기록만 비워 서버 데이터는 그대로 두며, 서버 데이터 전체 삭제는 계정의 모든 서버 기록·댓글·문의·기기 연결을 영구 삭제해요.", "Reset local data clears only this device. Delete all server data permanently erases all synced records, comments, messages, and device links.", locale: locale)
            )
        ]

        ForEach(faqs, id: \.0) { q, a in
            infoCard(title: q, body: a)
        }
    }

    @ViewBuilder
    private var privacyBody: some View {
        let sections: [(String, String)] = [
            (
                OttlineStrings.tr("수집 항목 최소화 (무로그인)", "Minimal data, no account required", locale: locale),
                OttlineStrings.tr("이메일, 전화번호, 실명을 요구하지 않습니다. 기기 식별자, 임의 생성 사용자 ID, 기록 연결 코드, 사용자가 남긴 작품·감상·문의 내용만 저장합니다.", "No email or phone number is collected. Only anonymous device/user IDs, record connection codes, and records you save are stored.", locale: locale)
            ),
            (
                OttlineStrings.tr("미래의 타임라인(OpenAI) 안내", "Future timeline & OpenAI processing", locale: locale),
                OttlineStrings.tr("사용자가 타임라인에서 ‘미래의 타임라인’ 생성을 직접 실행할 때만 최근 기록 요약과 제외 목록을 OpenAI API에 전달해 다음 작품 후보를 만듭니다. 일반 기록 저장·동기화에는 외부 AI를 호출하지 않습니다.", "Only when you explicitly trigger Future timeline generation are recent log summaries and exclusions sent to OpenAI to generate candidates.", locale: locale)
            ),
            (
                OttlineStrings.tr("데이터 관리 및 삭제 권리", "Your control & permanent deletion", locale: locale),
                OttlineStrings.tr("내 공간에서 언제든 기기 연결을 해제하거나, 로컬 데이터 초기화 또는 계정 단위 서버 데이터 전체 삭제를 실행할 수 있습니다.", "You can unlink devices, reset local data, or permanently delete all server data anytime from My space.", locale: locale)
            )
        ]

        ForEach(sections, id: \.0) { title, body in
            infoCard(title: title, body: body)
        }

        if let privacyUrl = URL(string: "https://ottline.app/privacy") {
            Link(destination: privacyUrl) {
                HStack {
                    Text(OttlineStrings.tr("웹에서 개인정보처리방침 전문 보기", "Read full privacy policy", locale: locale))
                        .font(OttlineFont.semiBold(14))
                    Spacer()
                    OttlineLucideIcon(kind: .externalLink, size: 15, color: palette.primaryAccent)
                }
                .foregroundStyle(palette.primaryAccent)
                .padding(14)
                .background(palette.card)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(
                    RoundedRectangle(cornerRadius: 8)
                        .stroke(palette.border, lineWidth: 1)
                )
            }
        }
    }

    @ViewBuilder
    private func infoCard(title: String, body: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(OttlineFont.semiBold(15))
                .foregroundStyle(palette.primaryAccent)
            Text(body)
                .font(OttlineFont.regular(13.5))
                .foregroundStyle(palette.mutedInk)
                .lineSpacing(4)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(
            RoundedRectangle(cornerRadius: 8)
                .stroke(palette.border, lineWidth: 1)
        )
    }
}

private func subScreenHeader(
    title: String,
    onBack: @escaping () -> Void,
    metrics: PadLayoutMetrics = PadLayoutMetrics(mode: .compact, viewportWidth: 390)
) -> some View {
    HStack(spacing: 10) {
        Button(action: onBack) {
            OttlineLucideIcon(kind: .chevronLeft, size: 20, color: .primary)
                .frame(width: 36, height: 36)
        }
        .buttonStyle(.plain)

        Text(title)
            .font(OttlineFont.semiBold(19))
            .lineLimit(1)

        Spacer()
    }
    .ottlineContentContainer(metrics)
    .padding(.vertical, 10)
}
