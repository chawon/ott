import SwiftUI

public enum TimelineCalendarLayoutMode: Equatable, Sendable {
    case compact
    case padSpread(availableWidth: CGFloat)
    case macSpread(availableWidth: CGFloat)

    public var isTwoColumn: Bool {
        switch self {
        case .compact:
            return false
        case .padSpread:
            return true
        case .macSpread(let availableWidth):
            return availableWidth >= TimelineCalendarLayoutMode.macTwoColumnMinWidth
        }
    }

    public static let macTwoColumnMinWidth: CGFloat = 780

    public func sidePanelWidth() -> CGFloat {
        switch self {
        case .compact:
            return 0
        case .padSpread(let availableWidth):
            return min(350, max(256, availableWidth * 0.36))
        case .macSpread(let availableWidth):
            return min(380, max(300, availableWidth * 0.34))
        }
    }
}

private enum CalendarFocusTarget: Hashable {
    case day(String)
    case record(day: String, logId: String)
    case recallCard
    case closeDay
}

private struct RecallCardFramePreferenceKey: PreferenceKey {
    static var defaultValue: CGRect = .zero
    static func reduce(value: inout CGRect, nextValue: () -> CGRect) {
        let next = nextValue()
        if next != .zero {
            value = next
        }
    }
}

// MARK: - 1. List / Calendar View Toggle

public struct TimelineViewModeToggle: View {
    public var mode: TimelineViewMode
    public var minHeight: CGFloat
    public var onSelect: (TimelineViewMode) -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale

    public init(
        mode: TimelineViewMode,
        minHeight: CGFloat = 38,
        onSelect: @escaping (TimelineViewMode) -> Void
    ) {
        self.mode = mode
        self.minHeight = minHeight
        self.onSelect = onSelect
    }

    public var body: some View {
        HStack(spacing: 4) {
            toggleButton(
                target: .list,
                icon: .list,
                label: OttlineStrings.tr("목록", "List", locale: locale)
            )
            toggleButton(
                target: .calendar,
                icon: .calendar,
                label: OttlineStrings.tr("달력", "Calendar", locale: locale)
            )
        }
        .padding(3)
        .background(palette.paperStrong)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
        .accessibilityElement(children: .contain)
        .accessibilityLabel(OttlineStrings.tr("타임라인 보기", "Timeline view", locale: locale))
    }

    private func toggleButton(target: TimelineViewMode, icon: OttlineLucideIconKind, label: String) -> some View {
        let selected = (mode == target)
        return Button {
            onSelect(target)
        } label: {
            HStack(spacing: 5) {
                OttlineLucideIcon(
                    kind: icon,
                    size: 13.5,
                    color: selected ? palette.primaryAccent : palette.mutedInk,
                    strokeWidth: 2.0
                )
                Text(label)
                    .font(selected ? OttlineFont.semiBold(13) : OttlineFont.medium(13))
                    .foregroundStyle(selected ? palette.primaryAccent : palette.mutedInk)
                    .lineLimit(1)
            }
            .padding(.horizontal, 11)
            .frame(minHeight: max(32, minHeight - 6))
            .background(selected ? palette.card : Color.clear)
            .clipShape(RoundedRectangle(cornerRadius: 6))
            .overlay {
                if selected {
                    RoundedRectangle(cornerRadius: 6)
                        .stroke(palette.border, lineWidth: 1)
                }
            }
            .contentShape(RoundedRectangle(cornerRadius: 6))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
    }
}

// MARK: - 2. Recall Card

public struct RecallViewportExposureTracker: Equatable, Sendable {
    public private(set) var lastCardFrame: CGRect?
    public private(set) var isInViewport: Bool = false
    public private(set) var reportedEvaluationIds: Set<String> = []

    public init() {}

    @discardableResult
    public mutating func evaluate(
        evaluationId: String,
        isVisible: Bool,
        tracksViewport: Bool,
        cardFrame: CGRect? = nil,
        viewportHeight: CGFloat
    ) -> String? {
        if let cardFrame {
            lastCardFrame = cardFrame
        }

        let viewportAllowed: Bool
        if tracksViewport {
            if viewportHeight > 0, let frame = lastCardFrame {
                isInViewport = TimelineCalendarHelper.isCardVisibleInViewport(
                    cardMinY: Double(frame.minY),
                    cardMaxY: Double(frame.maxY),
                    viewportHeight: Double(viewportHeight)
                )
            } else {
                isInViewport = false
            }
            viewportAllowed = isInViewport
        } else {
            isInViewport = true
            viewportAllowed = true
        }

        guard isVisible, viewportAllowed, !reportedEvaluationIds.contains(evaluationId) else {
            return nil
        }
        reportedEvaluationIds.insert(evaluationId)
        return evaluationId
    }
}

public struct TimelineRecallCardView: View {
    public let model: RecallUiModel
    public let timeZone: TimeZone
    public let isVisible: Bool
    public let restoreFocusToken: Int
    public let scrollCoordinateSpaceName: String?
    public let viewportHeight: CGFloat
    public let onCardAppeared: (String) -> Void
    public let onOpenDetail: (RecallUiModel) -> Void
    public let onDismiss: () -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale
    @FocusState private var isCardFocused: Bool
    @State private var exposureTracker = RecallViewportExposureTracker()

    public init(
        model: RecallUiModel,
        timeZone: TimeZone,
        isVisible: Bool,
        restoreFocusToken: Int = 0,
        scrollCoordinateSpaceName: String? = nil,
        viewportHeight: CGFloat = 0,
        onCardAppeared: @escaping (String) -> Void,
        onOpenDetail: @escaping (RecallUiModel) -> Void,
        onDismiss: @escaping () -> Void
    ) {
        self.model = model
        self.timeZone = timeZone
        self.isVisible = isVisible
        self.restoreFocusToken = restoreFocusToken
        self.scrollCoordinateSpaceName = scrollCoordinateSpaceName
        self.viewportHeight = viewportHeight
        self.onCardAppeared = onCardAppeared
        self.onOpenDetail = onOpenDetail
        self.onDismiss = onDismiss
    }

    public var body: some View {
        let log = model.record
        let isBook = log.title.type == .book
        let localDay = TimelineCalendarHelper.localDateString(fromIso: log.watchedAt, timeZone: timeZone)
        let dateText = localDay.map { TimelineCalendarHelper.formatDayPanelHeading($0, locale: locale) }
            ?? RecordDate.formatDisplayDate(log.watchedAt, locale: locale)
        let windowLabel = TimelineCalendarHelper.recallWindowLabel(model.window, locale: locale)
        let note = log.note?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let momentLabels = [
            log.ott?.trimmingCharacters(in: .whitespacesAndNewlines),
            log.place.map { OttlineStrings.placeLabel($0, locale: locale) },
            log.occasion.map { OttlineStrings.occasionLabel($0, locale: locale) }
        ].compactMap { $0 }.filter { !$0.isEmpty }

        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .center, spacing: 8) {
                HStack(spacing: 6) {
                    OttlineLucideIcon(kind: .clock3, size: 13.5, color: palette.primaryAccent, strokeWidth: 2.0)
                    Text(OttlineStrings.tr("다시 꺼내 보는 기억", "A memory from your timeline", locale: locale))
                        .font(OttlineFont.semiBold(12.5))
                        .foregroundStyle(palette.primaryAccent)
                }

                Text(windowLabel)
                    .font(OttlineFont.medium(11.5))
                    .foregroundStyle(palette.mutedInk)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(palette.background)
                    .clipShape(Capsule())
                    .overlay(Capsule().stroke(palette.border, lineWidth: 1))

                Spacer(minLength: 4)

                Button(action: onDismiss) {
                    OttlineLucideIcon(kind: .x, size: 15, color: palette.mutedInk, strokeWidth: 2.0)
                        .frame(width: 30, height: 30)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(OttlineStrings.tr("회상 카드 닫기", "Dismiss memory card", locale: locale))
            }

            Button {
                onOpenDetail(model)
            } label: {
                HStack(alignment: .top, spacing: 12) {
                    PosterImage(
                        posterUrl: TimelineCalendarHelper.resolvedPosterUrl(log),
                        titleName: log.title.name,
                        titleType: log.title.type,
                        width: 56,
                        height: 84,
                        cornerRadius: 6
                    )

                    VStack(alignment: .leading, spacing: 5) {
                        Text(log.title.name)
                            .font(OttlineFont.bold(15.5))
                            .foregroundStyle(palette.ink)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)

                        HStack(spacing: 6) {
                            Text(dateText)
                                .font(OttlineFont.regular(12))
                                .foregroundStyle(palette.subtleInk)
                            Text("·")
                                .font(OttlineFont.regular(12))
                                .foregroundStyle(palette.subtleInk)
                            Text(OttlineStrings.statusLabel(log.status, type: log.title.type, locale: locale))
                                .font(OttlineFont.medium(12))
                                .foregroundStyle(palette.primaryAccent)
                            RecordFeelingBadge(rating: log.rating, isBook: isBook, compact: true)
                        }

                        if !momentLabels.isEmpty {
                            FlowLayout(horizontalSpacing: 5, verticalSpacing: 4) {
                                ForEach(Array(momentLabels.enumerated()), id: \.offset) { _, label in
                                    Text(label)
                                        .font(OttlineFont.medium(11))
                                        .foregroundStyle(palette.mutedInk)
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(palette.background)
                                        .clipShape(RoundedRectangle(cornerRadius: 5))
                                        .overlay(RoundedRectangle(cornerRadius: 5).stroke(palette.border, lineWidth: 1))
                                }
                            }
                        }

                        if log.spoiler {
                            Text(OttlineStrings.tr(
                                "스포일러가 포함된 메모는 상세 보기에서 볼 수 있어요.",
                                "Spoiler note hidden here — open details to read.",
                                locale: locale
                            ))
                            .font(OttlineFont.regular(12.5))
                            .foregroundStyle(palette.subtleInk)
                            .lineLimit(2)
                        } else if !note.isEmpty {
                            InlineNoteText(text: note, fontSize: 13.5, lineLimit: 2, preserveNewlines: true, lineSpacing: 4)
                        }
                    }

                    Spacer(minLength: 4)

                    OttlineLucideIcon(kind: .chevronRight, size: 15, color: palette.subtleInk, strokeWidth: 2.0)
                        .padding(.top, 2)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .focused($isCardFocused)
            .accessibilityHint(OttlineStrings.tr("상세 기록을 열어요", "Opens record details", locale: locale))
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.paperStrong)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(
            RoundedRectangle(cornerRadius: 8)
                .stroke(isCardFocused ? palette.primaryAccent : palette.border, lineWidth: isCardFocused ? 1.5 : 1)
        )
        .background(
            GeometryReader { geo in
                Color.clear.preference(
                    key: RecallCardFramePreferenceKey.self,
                    value: scrollCoordinateSpaceName.map { geo.frame(in: .named($0)) } ?? .zero
                )
            }
        )
        .onPreferenceChange(RecallCardFramePreferenceKey.self) { frame in
            guard scrollCoordinateSpaceName != nil else { return }
            evaluateExposure(
                evaluationId: model.evaluationId,
                isVisible: isVisible,
                cardFrame: frame,
                viewportHeight: viewportHeight
            )
        }
        .onAppear {
            evaluateExposure(
                evaluationId: model.evaluationId,
                isVisible: isVisible,
                viewportHeight: viewportHeight
            )
        }
        .onChange(of: viewportHeight) { nextHeight in
            evaluateExposure(
                evaluationId: model.evaluationId,
                isVisible: isVisible,
                viewportHeight: nextHeight
            )
        }
        .onChange(of: isVisible) { nowVisible in
            evaluateExposure(
                evaluationId: model.evaluationId,
                isVisible: nowVisible,
                viewportHeight: viewportHeight
            )
        }
        .onChange(of: model.evaluationId) { nextId in
            evaluateExposure(
                evaluationId: nextId,
                isVisible: isVisible,
                viewportHeight: viewportHeight
            )
        }
        .onChange(of: restoreFocusToken) { _ in
            if isVisible {
                DispatchQueue.main.async {
                    isCardFocused = true
                }
            }
        }
    }

    private func evaluateExposure(
        evaluationId: String,
        isVisible: Bool,
        cardFrame: CGRect? = nil,
        viewportHeight: CGFloat
    ) {
        if let emittedId = exposureTracker.evaluate(
            evaluationId: evaluationId,
            isVisible: isVisible,
            tracksViewport: scrollCoordinateSpaceName != nil,
            cardFrame: cardFrame,
            viewportHeight: viewportHeight
        ) {
            onCardAppeared(emittedId)
        }
    }
}

// MARK: - 3. Compact Calendar Cell Cover (Always falls back to title even below 54pt)

private struct CalendarCellCoverView: View {
    let posterUrl: String?
    let titleName: String
    let titleType: TitleType
    let isCompactDynamicLarge: Bool

    @Environment(\.ottlinePalette) private var palette
    @State private var loadedImage: OttlinePlatformImage?
    @State private var loadedUrl: URL?

    var body: some View {
        let resolvedUrl = tmdbResizeUrl(posterUrl, bucket: "w342").flatMap(URL.init(string:))
        let activeImage: OttlinePlatformImage? = {
            guard let resolvedUrl else { return nil }
            if let hit = OttlinePosterImageCache.shared.cachedImage(for: resolvedUrl) {
                return hit
            }
            if loadedUrl == resolvedUrl {
                return loadedImage
            }
            return nil
        }()

        Group {
            if let activeImage {
                OttlinePosterImageCache.swiftUIImage(activeImage)
                    .resizable()
                    .scaledToFit()
                    .clipShape(RoundedRectangle(cornerRadius: 4))
                    .overlay(
                        RoundedRectangle(cornerRadius: 4)
                            .stroke(palette.border.opacity(0.6), lineWidth: 0.5)
                    )
            } else {
                ZStack {
                    palette.paperStrong
                    Text(titleName)
                        .font(OttlineFont.medium(isCompactDynamicLarge ? 10 : 9.5))
                        .foregroundStyle(palette.mutedInk)
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                        .padding(.horizontal, 3)
                        .padding(.vertical, 2)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .aspectRatio(2.0 / 3.0, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 4))
                .overlay(
                    RoundedRectangle(cornerRadius: 4)
                        .stroke(palette.border, lineWidth: 0.75)
                )
            }
        }
        .task(id: resolvedUrl) {
            guard let resolvedUrl else {
                loadedImage = nil
                loadedUrl = nil
                return
            }
            if let hit = OttlinePosterImageCache.shared.cachedImage(for: resolvedUrl) {
                loadedImage = hit
                loadedUrl = resolvedUrl
                return
            }
            let fetched = await OttlinePosterImageCache.shared.image(for: resolvedUrl)
            if !Task.isCancelled {
                loadedImage = fetched
                loadedUrl = resolvedUrl
            }
        }
    }
}

// MARK: - 4. Monthly Calendar Section

public struct TimelineCalendarSectionView: View {
    @ObservedObject public var coordinator: TimelineCalendarCoordinator
    public let layoutMode: TimelineCalendarLayoutMode
    public let isVisible: Bool
    public let onOpenRecordDetail: (WatchLog) -> Void
    public let onOpenQuickRecord: (QuickRecordRequest) -> Void
    public let onSyncMediaFilter: (CalendarMedia) -> Void

    @Environment(\.ottlinePalette) private var palette
    @Environment(\.appLocale) private var locale
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @FocusState private var gridFocus: CalendarFocusTarget?

    public init(
        coordinator: TimelineCalendarCoordinator,
        layoutMode: TimelineCalendarLayoutMode,
        isVisible: Bool,
        onOpenRecordDetail: @escaping (WatchLog) -> Void,
        onOpenQuickRecord: @escaping (QuickRecordRequest) -> Void,
        onSyncMediaFilter: @escaping (CalendarMedia) -> Void
    ) {
        self._coordinator = ObservedObject(wrappedValue: coordinator)
        self.layoutMode = layoutMode
        self.isVisible = isVisible
        self.onOpenRecordDetail = onOpenRecordDetail
        self.onOpenQuickRecord = onOpenQuickRecord
        self.onSyncMediaFilter = onSyncMediaFilter
    }

    public var body: some View {
        let nav = coordinator.navigation
        let timeZone = coordinator.currentTimeZone()
        let today = coordinator.currentLocalToday()
        let grouped = TimelineCalendarHelper.groupRecordsByLocalDay(
            coordinator.monthResult.records,
            month: nav.month,
            timeZone: timeZone
        )
        let effectiveSelectedDay = nav.selectedDay.flatMap { $0.hasPrefix("\(nav.month)-") ? $0 : nil }
        let selectedDayRecords: [WatchLog] = effectiveSelectedDay.flatMap { grouped[$0] } ?? []

        VStack(alignment: .leading, spacing: 14) {
            calendarControlsBar(nav: nav)

            statusBannerIfNeeded(result: coordinator.monthResult, timeZone: timeZone)

            if layoutMode.isTwoColumn {
                HStack(alignment: .top, spacing: 20) {
                    calendarGridCard(month: nav.month, today: today, selectedDay: effectiveSelectedDay, grouped: grouped)
                        .frame(maxWidth: .infinity, alignment: .topLeading)

                    selectedDayPanel(
                        selectedDay: effectiveSelectedDay,
                        records: selectedDayRecords,
                        loadState: coordinator.monthResult.state,
                        timeZone: timeZone
                    )
                    .frame(width: layoutMode.sidePanelWidth(), alignment: .topLeading)
                    .id(TimelineCalendarHelper.dayPanelAnchorId)
                }
            } else {
                calendarGridCard(month: nav.month, today: today, selectedDay: effectiveSelectedDay, grouped: grouped)
                    .frame(maxWidth: .infinity, alignment: .topLeading)

                if effectiveSelectedDay != nil || !coordinator.monthResult.records.isEmpty {
                    selectedDayPanel(
                        selectedDay: effectiveSelectedDay,
                        records: selectedDayRecords,
                        loadState: coordinator.monthResult.state,
                        timeZone: timeZone
                    )
                    .frame(maxWidth: .infinity, alignment: .topLeading)
                    .id(TimelineCalendarHelper.dayPanelAnchorId)
                }
            }
        }
        .onChange(of: isVisible) { nowVisible in
            guard nowVisible, let target = coordinator.navigation.lastReturnFocusTarget else { return }
            DispatchQueue.main.async {
                switch target {
                case .day(let day):
                    gridFocus = .day(day)
                case .record(let day, let logId):
                    if selectedDayRecords.contains(where: { $0.id == logId }) {
                        gridFocus = .record(day: day, logId: logId)
                    } else {
                        gridFocus = .day(day)
                    }
                case .recallCard:
                    gridFocus = .recallCard
                case .viewToggle:
                    break
                }
            }
        }
    }

    // MARK: - Controls (Media Filter + Saved for later + Month Navigation)

    @ViewBuilder
    private func calendarControlsBar(nav: TimelineCalendarNavigationState) -> some View {
        let filterControls = FlowLayout(horizontalSpacing: 6, verticalSpacing: 8) {
            ForEach([
                (CalendarMedia.all, OttlineStrings.tr("전체", "All", locale: locale)),
                (CalendarMedia.video, OttlineStrings.tr("영상", "Video", locale: locale)),
                (CalendarMedia.book, OttlineStrings.tr("책", "Book", locale: locale))
            ], id: \.0.rawValue) { media, label in
                let selected = nav.media == media
                Button {
                    coordinator.selectMedia(media)
                    onSyncMediaFilter(media)
                } label: {
                    Text(label)
                        .font(selected ? OttlineFont.semiBold(13) : OttlineFont.medium(13))
                        .foregroundStyle(selected ? palette.primaryAccent : palette.ink)
                        .lineLimit(1)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 38)
                        .background(selected ? palette.paperStrong : palette.card)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .overlay(
                            RoundedRectangle(cornerRadius: 8)
                                .stroke(selected ? palette.primaryAccent : palette.border, lineWidth: selected ? 1.5 : 1)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selected ? [.isSelected] : [])
            }

            Button {
                coordinator.toggleIncludeWishlist()
            } label: {
                HStack(spacing: 5) {
                    if nav.includeWishlist {
                        OttlineLucideIcon(kind: .check, size: 13, color: palette.primaryAccent, strokeWidth: 2.3)
                    }
                    Text(OttlineStrings.tr("아껴둔 이야기 포함", "Include saved for later", locale: locale))
                        .font(nav.includeWishlist ? OttlineFont.semiBold(13) : OttlineFont.medium(13))
                        .foregroundStyle(nav.includeWishlist ? palette.primaryAccent : palette.ink)
                        .lineLimit(1)
                }
                .padding(.horizontal, 12)
                .frame(minHeight: 38)
                .background(nav.includeWishlist ? palette.paperStrong : palette.card)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(
                    RoundedRectangle(cornerRadius: 8)
                        .stroke(nav.includeWishlist ? palette.primaryAccent : palette.border, lineWidth: nav.includeWishlist ? 1.5 : 1)
                )
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(nav.includeWishlist ? [.isSelected] : [])
        }

        let monthNavigator = HStack(spacing: 6) {
            Button {
                coordinator.shiftMonth(by: -1)
            } label: {
                OttlineLucideIcon(kind: .chevronLeft, size: 16, color: palette.ink, strokeWidth: 2.0)
                    .frame(width: 36, height: 36)
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(OttlineStrings.tr("이전 달", "Previous month", locale: locale))

            Text(TimelineCalendarHelper.formatMonthHeading(nav.month, locale: locale))
                .font(OttlineFont.bold(16.5))
                .foregroundStyle(palette.ink)
                .lineLimit(1)
                .frame(minWidth: locale.lowercased().hasPrefix("en") ? 132 : 98, alignment: .center)

            Button {
                coordinator.shiftMonth(by: 1)
            } label: {
                OttlineLucideIcon(kind: .chevronRight, size: 16, color: palette.ink, strokeWidth: 2.0)
                    .frame(width: 36, height: 36)
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(OttlineStrings.tr("다음 달", "Next month", locale: locale))

            Button {
                coordinator.jumpToThisMonth()
            } label: {
                Text(OttlineStrings.tr("이달", "This month", locale: locale))
                    .font(OttlineFont.medium(12.5))
                    .foregroundStyle(palette.primaryAccent)
                    .padding(.horizontal, 10)
                    .frame(height: 36)
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(OttlineStrings.tr("이달로 이동", "Go to this month", locale: locale))
        }

        if layoutMode.isTwoColumn {
            HStack(alignment: .center, spacing: 12) {
                filterControls
                Spacer(minLength: 8)
                monthNavigator
            }
        } else {
            VStack(alignment: .leading, spacing: 10) {
                monthNavigator
                filterControls
            }
        }
    }

    // MARK: - Status Banner (Strictly separates loading/offline/partial/error/unconnected from confirmed emptyMonth)

    @ViewBuilder
    private func statusBannerIfNeeded(result: CalendarMonthResult, timeZone: TimeZone) -> some View {
        let lastCheckedText: String? = result.asOf.flatMap { iso in
            let formatted = TimelineCalendarHelper.formatLastChecked(iso, locale: locale, timeZone: timeZone)
            guard !formatted.isEmpty else { return nil }
            return OttlineStrings.tr("마지막 확인 \(formatted)", "Last checked \(formatted)", locale: locale)
        }

        switch result.state {
        case .loading:
            if coordinator.showDelayedLoadingBanner {
                HStack(spacing: 8) {
                    ProgressView()
                        .scaleEffect(0.8)
                    Text(OttlineStrings.tr("이달 기록을 불러오고 있어요.", "Loading records for this month.", locale: locale))
                        .font(OttlineFont.regular(13))
                        .foregroundStyle(palette.mutedInk)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.paperStrong)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
            }

        case .offline:
            bannerCard(
                message: OttlineStrings.tr(
                    "오프라인이에요. 이 기기에 저장된 기록을 보여드려요.",
                    "You’re offline. Showing records kept on this device.",
                    locale: locale
                ),
                subtext: lastCheckedText,
                showRetry: true
            )

        case .partial:
            bannerCard(
                message: OttlineStrings.tr(
                    "이달 기록을 일부만 확인했어요. 다시 확인해 주세요.",
                    "We could only check part of this month. Please try again.",
                    locale: locale
                ),
                subtext: lastCheckedText,
                showRetry: true
            )

        case .error:
            bannerCard(
                message: OttlineStrings.tr(
                    "이달 기록을 불러오지 못했어요. 이 기기에 저장된 기록을 보여드려요.",
                    "Couldn’t load this month. Showing records kept on this device.",
                    locale: locale
                ),
                subtext: lastCheckedText,
                showRetry: true
            )

        case .unconnected:
            bannerCard(
                message: OttlineStrings.tr(
                    "이 기기에 남겨둔 기록을 볼 수 있어요.",
                    "You can browse the records kept on this device.",
                    locale: locale
                ),
                subtext: nil,
                showRetry: false
            )

        case .complete:
            if result.records.isEmpty {
                VStack(alignment: .leading, spacing: 12) {
                    Text(OttlineStrings.tr(
                        "이달에 남겨둔 기록이 아직 없어요.",
                        "You haven’t kept any records this month yet.",
                        locale: locale
                    ))
                    .font(OttlineFont.medium(14.5))
                    .foregroundStyle(palette.mutedInk)

                    Button {
                        onOpenQuickRecord(QuickRecordRequest(autoFocusSearch: true))
                    } label: {
                        HStack(spacing: 6) {
                            OttlineLucideIcon(kind: .plus, size: 14, color: palette.onBrandOrange, strokeWidth: 2.2)
                            Text(OttlineStrings.tr("기록 남기기", "Leave a record", locale: locale))
                                .font(OttlineFont.semiBold(13.5))
                                .foregroundStyle(palette.onBrandOrange)
                        }
                        .padding(.horizontal, 14)
                        .frame(minHeight: 40)
                        .background(palette.brandOrange)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                    .buttonStyle(.plain)
                }
                .padding(16)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.paperStrong)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
            }
        }
    }

    private func bannerCard(message: String, subtext: String?, showRetry: Bool) -> some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(message)
                    .font(OttlineFont.medium(13))
                    .foregroundStyle(palette.ink)
                if let subtext {
                    Text(subtext)
                        .font(OttlineFont.regular(11.5))
                        .foregroundStyle(palette.subtleInk)
                }
            }
            Spacer(minLength: 8)
            if showRetry {
                Button {
                    coordinator.refreshActiveMonth(force: true)
                } label: {
                    Text(OttlineStrings.tr("다시 확인하기", "Try again", locale: locale))
                        .font(OttlineFont.semiBold(12.5))
                        .foregroundStyle(palette.primaryAccent)
                        .padding(.horizontal, 10)
                        .frame(minHeight: 34)
                        .background(palette.card)
                        .clipShape(RoundedRectangle(cornerRadius: 7))
                        .overlay(RoundedRectangle(cornerRadius: 7).stroke(palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.paperStrong)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
    }

    // MARK: - 7-Column Calendar Grid

    private func calendarGridCard(
        month: String,
        today: String,
        selectedDay: String?,
        grouped: [String: [WatchLog]]
    ) -> some View {
        let weeks = TimelineCalendarHelper.weeksInMonth(month)
        let weekdays = TimelineCalendarHelper.weekdayShortLabels(locale: locale)
        let spacing: CGFloat = layoutMode.isTwoColumn ? 6 : 4

        return VStack(spacing: spacing) {
            HStack(spacing: spacing) {
                ForEach(Array(weekdays.enumerated()), id: \.offset) { index, label in
                    Text(label)
                        .font(OttlineFont.medium(11.5))
                        .foregroundStyle(index == 0 ? palette.danger.opacity(0.85) : palette.subtleInk)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 4)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }
            }

            ForEach(Array(weeks.enumerated()), id: \.offset) { _, week in
                HStack(spacing: spacing) {
                    ForEach(0..<7, id: \.self) { idx in
                        if let day = week[idx] {
                            let dayLogs = grouped[day] ?? []
                            calendarDayCell(
                                day: day,
                                dayLogs: dayLogs,
                                isToday: day == today,
                                isSelected: day == selectedDay
                            )
                        } else {
                            Color.clear
                                .frame(maxWidth: .infinity)
                                .frame(height: cellMinHeight)
                        }
                    }
                }
            }
        }
        .padding(layoutMode.isTwoColumn ? 12 : 8)
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
        .fixedSize(horizontal: false, vertical: true)
        .background(
            GeometryReader { geo in
                Color.clear.preference(
                    key: TimelineCalendarLayoutFramesPreferenceKey.self,
                    value: ["calendar-grid-card": geo.frame(in: .global)]
                )
            }
        )
    }

    private var coverSlotHeight: CGFloat {
        if dynamicTypeSize.isAccessibilitySize {
            return layoutMode.isTwoColumn ? 64 : 44
        }
        switch layoutMode {
        case .compact: return 54
        case .padSpread: return 70
        case .macSpread: return 80
        }
    }

    private var cellMinHeight: CGFloat {
        if dynamicTypeSize.isAccessibilitySize {
            return layoutMode.isTwoColumn ? 116 : 92
        }
        switch layoutMode {
        case .compact: return 82
        case .padSpread: return 100
        case .macSpread: return 112
        }
    }

    private func calendarDayCell(
        day: String,
        dayLogs: [WatchLog],
        isToday: Bool,
        isSelected: Bool
    ) -> some View {
        let dayNum = String(Int(day.suffix(2)) ?? 0)
        let extraCount = max(0, dayLogs.count - 1)
        let representative = TimelineCalendarHelper.representativeCoverRecord(for: dayLogs)
        let isFocused = (gridFocus == .day(day))
        let isAccessibleLarge = dynamicTypeSize.isAccessibilitySize

        return Button {
            coordinator.selectDay(day)
            gridFocus = .day(day)
        } label: {
            VStack(alignment: .leading, spacing: 3) {
                if isAccessibleLarge {
                    VStack(alignment: .leading, spacing: 1) {
                        dayNumberBadge(dayNum: dayNum, isToday: isToday, isSelected: isSelected)
                        if extraCount > 0 {
                            extraCountChip(extraCount)
                        }
                    }
                } else {
                    HStack(spacing: 2) {
                        dayNumberBadge(dayNum: dayNum, isToday: isToday, isSelected: isSelected)
                        Spacer(minLength: 1)
                        if extraCount > 0 {
                            extraCountChip(extraCount)
                        }
                    }
                }

                Color.clear
                    .frame(maxWidth: .infinity)
                    .frame(height: coverSlotHeight)
                    .overlay(alignment: .center) {
                        if let rep = representative {
                            CalendarCellCoverView(
                                posterUrl: TimelineCalendarHelper.resolvedPosterUrl(rep),
                                titleName: rep.title.name,
                                titleType: rep.title.type,
                                isCompactDynamicLarge: isAccessibleLarge
                            )
                        }
                    }
            }
            .padding(layoutMode.isTwoColumn ? 5 : 4)
            .frame(maxWidth: .infinity, minHeight: cellMinHeight, alignment: .topLeading)
            .background(isSelected ? palette.paperStrong : palette.background.opacity(dayLogs.isEmpty ? 0.35 : 0.7))
            .clipShape(RoundedRectangle(cornerRadius: 6))
            .overlay(
                RoundedRectangle(cornerRadius: 6)
                    .stroke(
                        (isSelected || isFocused) ? palette.primaryAccent : palette.border,
                        lineWidth: (isSelected || isFocused) ? 1.5 : 0.8
                    )
            )
            .contentShape(RoundedRectangle(cornerRadius: 6))
        }
        .buttonStyle(.plain)
        .id("calendar-day-\(day)")
        .focused($gridFocus, equals: .day(day))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(TimelineCalendarHelper.dayAccessibilityLabel(day: day, count: dayLogs.count, locale: locale))
        .accessibilityAddTraits(isSelected ? [.isButton, .isSelected] : [.isButton])
        .modifier(CalendarCellKeyboardModifier(
            onMove: { offset in
                let nextDay = coordinator.moveFocusDay(by: offset)
                DispatchQueue.main.async {
                    gridFocus = .day(nextDay)
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) {
                    if coordinator.navigation.focusedDay == nextDay {
                        gridFocus = .day(nextDay)
                    }
                }
            },
            onShiftMonth: { offset in
                coordinator.shiftMonth(by: offset)
                let nextDay = coordinator.navigation.focusedDay ?? TimelineCalendarHelper.firstDayOfMonth(coordinator.navigation.month)
                DispatchQueue.main.async {
                    gridFocus = .day(nextDay)
                }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.05) {
                    if coordinator.navigation.focusedDay == nextDay {
                        gridFocus = .day(nextDay)
                    }
                }
            },
            onBoundary: { start in
                let nextDay = coordinator.focusMonthBoundaryDay(start: start)
                DispatchQueue.main.async {
                    gridFocus = .day(nextDay)
                }
            },
            onSelect: {
                coordinator.selectDay(day)
            },
            onEscape: {
                if let prev = coordinator.navigation.selectedDay {
                    coordinator.clearSelectedDay()
                    let target = coordinator.navigation.focusedDay ?? prev
                    DispatchQueue.main.async {
                        gridFocus = .day(target)
                    }
                }
            }
        ))
    }

    private func dayNumberBadge(dayNum: String, isToday: Bool, isSelected: Bool) -> some View {
        Text(dayNum)
            .font(isToday || isSelected ? OttlineFont.bold(11.5) : OttlineFont.medium(11.5))
            .foregroundStyle(isToday ? palette.onBrandNavy : (isSelected ? palette.primaryAccent : palette.ink))
            .lineLimit(1)
            .minimumScaleFactor(0.75)
            .padding(.horizontal, isToday ? 5 : 2)
            .padding(.vertical, 1)
            .background(isToday ? palette.brandNavy : Color.clear)
            .clipShape(Capsule())
    }

    private func extraCountChip(_ extraCount: Int) -> some View {
        Text("+\(extraCount)")
            .font(OttlineFont.semiBold(10))
            .foregroundStyle(palette.primaryAccent)
            .lineLimit(1)
            .minimumScaleFactor(0.75)
            .padding(.horizontal, 4)
            .padding(.vertical, 1)
            .background(palette.mutedBg)
            .clipShape(Capsule())
    }

    // MARK: - Selected Day Panel

    private func selectedDayPanel(
        selectedDay: String?,
        records: [WatchLog],
        loadState: CalendarLoadState,
        timeZone: TimeZone
    ) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if let day = selectedDay {
                HStack(alignment: .center, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(TimelineCalendarHelper.formatDayPanelHeading(day, locale: locale))
                            .font(OttlineFont.bold(16))
                            .foregroundStyle(palette.ink)
                        Text(
                            locale.lowercased().hasPrefix("en")
                                ? "\(records.count) \(records.count == 1 ? "record" : "records")"
                                : "기록 \(records.count)건"
                        )
                        .font(OttlineFont.regular(12))
                        .foregroundStyle(palette.mutedInk)
                    }

                    Spacer()

                    Button {
                        coordinator.clearSelectedDay()
                        let target = coordinator.navigation.focusedDay ?? day
                        DispatchQueue.main.async {
                            gridFocus = .day(target)
                        }
                    } label: {
                        OttlineLucideIcon(kind: .x, size: 15, color: palette.mutedInk, strokeWidth: 2.0)
                            .frame(width: 30, height: 30)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .focused($gridFocus, equals: .closeDay)
                    .accessibilityLabel(OttlineStrings.tr("날짜별 기록 닫기", "Close records for this day", locale: locale))
                }
                .padding(.bottom, 6)
                .overlay(alignment: .bottom) {
                    Rectangle().fill(palette.border).frame(height: 1)
                }

                if records.isEmpty {
                    let isConfirmedEmpty = (loadState == .complete || loadState == .unconnected)
                    VStack(alignment: .leading, spacing: 10) {
                        Text(
                            isConfirmedEmpty
                                ? OttlineStrings.tr(
                                    "이날에 남겨둔 기록이 아직 없어요.",
                                    "You haven’t kept any records for this day yet.",
                                    locale: locale
                                )
                                : OttlineStrings.tr(
                                    "이 날짜의 기록을 아직 모두 확인하지 못했어요.",
                                    "We haven’t checked all the records for this day yet.",
                                    locale: locale
                                )
                        )
                        .font(OttlineFont.regular(13.5))
                        .foregroundStyle(palette.mutedInk)

                        if isConfirmedEmpty {
                            Button {
                                onOpenQuickRecord(QuickRecordRequest(autoFocusSearch: true))
                            } label: {
                                HStack(spacing: 5) {
                                    OttlineLucideIcon(kind: .plus, size: 13.5, color: palette.onBrandOrange, strokeWidth: 2.2)
                                    Text(OttlineStrings.tr("기록 남기기", "Leave a record", locale: locale))
                                        .font(OttlineFont.semiBold(13))
                                        .foregroundStyle(palette.onBrandOrange)
                                }
                                .padding(.horizontal, 12)
                                .frame(minHeight: 38)
                                .background(palette.brandOrange)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 6)
                } else {
                    VStack(spacing: 10) {
                        ForEach(records) { log in
                            dayRecordRow(log, day: day)
                        }
                    }
                }
            } else {
                Text(OttlineStrings.tr(
                    "날짜를 고르면 그날 남긴 기록을 펼칠 수 있어요.",
                    "Choose a day to see the records you kept.",
                    locale: locale
                ))
                .font(OttlineFont.regular(13.5))
                .foregroundStyle(palette.mutedInk)
                .padding(.vertical, 12)
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card)
        .clipShape(RoundedRectangle(cornerRadius: 8))
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.border, lineWidth: 1))
        .background(
            GeometryReader { geo in
                Color.clear.preference(
                    key: TimelineCalendarLayoutFramesPreferenceKey.self,
                    value: ["calendar-day-panel": geo.frame(in: .global)]
                )
            }
        )
        .modifier(DayPanelEscapeModifier(enabled: selectedDay != nil) {
            guard let day = selectedDay else { return }
            coordinator.clearSelectedDay()
            let target = coordinator.navigation.focusedDay ?? day
            DispatchQueue.main.async {
                gridFocus = .day(target)
            }
        })
    }

    private func dayRecordRow(_ log: WatchLog, day: String) -> some View {
        let isBook = log.title.type == .book
        let note = log.note?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let momentLabels = [
            log.ott?.trimmingCharacters(in: .whitespacesAndNewlines),
            log.place.map { OttlineStrings.placeLabel($0, locale: locale) },
            log.occasion.map { OttlineStrings.occasionLabel($0, locale: locale) }
        ].compactMap { $0 }.filter { !$0.isEmpty }
        let editionText: String? = {
            if isBook {
                let author = log.title.author?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                return author.isEmpty ? nil : author
            }
            let parts = [
                log.seasonNumber.map { locale.lowercased().hasPrefix("en") ? "S\($0)" : "시즌 \($0)" },
                log.episodeNumber.map { locale.lowercased().hasPrefix("en") ? "E\($0)" : "\($0)화" }
            ].compactMap { $0 }
            return parts.isEmpty ? nil : parts.joined(separator: " ")
        }()

        let isRowFocused = (gridFocus == .record(day: day, logId: log.id))
        return Button {
            coordinator.prepareReturnToRecord(day: day, logId: log.id)
            onOpenRecordDetail(log)
        } label: {
            HStack(alignment: .top, spacing: 10) {
                PosterImage(
                    posterUrl: TimelineCalendarHelper.resolvedPosterUrl(log),
                    titleName: log.title.name,
                    titleType: log.title.type,
                    width: 48,
                    height: 72,
                    cornerRadius: 6
                )

                VStack(alignment: .leading, spacing: 4) {
                    Text(log.title.name)
                        .font(OttlineFont.bold(14.5))
                        .foregroundStyle(palette.ink)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)

                    HStack(spacing: 5) {
                        Text(OttlineStrings.statusLabel(log.status, type: log.title.type, locale: locale))
                            .font(OttlineFont.semiBold(11.5))
                            .foregroundStyle(palette.primaryAccent)
                        RecordFeelingBadge(rating: log.rating, isBook: isBook, compact: true)
                        if let editionText {
                            Text("· \(editionText)")
                                .font(OttlineFont.regular(11.5))
                                .foregroundStyle(palette.mutedInk)
                                .lineLimit(1)
                        }
                    }

                    if !momentLabels.isEmpty {
                        Text(momentLabels.joined(separator: " · "))
                            .font(OttlineFont.regular(11.5))
                            .foregroundStyle(palette.subtleInk)
                            .lineLimit(1)
                    }

                    if log.spoiler {
                        Text(OttlineStrings.tr(
                            "스포일러가 포함된 메모는 상세 보기에서 볼 수 있어요.",
                            "Spoiler note hidden here — open details to read.",
                            locale: locale
                        ))
                        .font(OttlineFont.regular(12))
                        .foregroundStyle(palette.subtleInk)
                        .lineLimit(2)
                    } else if !note.isEmpty {
                        InlineNoteText(text: note, fontSize: 12.5, lineLimit: 2, preserveNewlines: true, lineSpacing: 3)
                    }
                }

                Spacer(minLength: 2)

                OttlineLucideIcon(kind: .chevronRight, size: 14, color: palette.subtleInk, strokeWidth: 2.0)
                    .padding(.top, 2)
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.paperStrong.opacity(0.6))
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(isRowFocused ? palette.primaryAccent : palette.border, lineWidth: isRowFocused ? 1.5 : 1)
            )
            .contentShape(RoundedRectangle(cornerRadius: 8))
        }
        .buttonStyle(.plain)
        .id(TimelineCalendarHelper.recordRowAnchorId(logId: log.id))
        .focused($gridFocus, equals: .record(day: day, logId: log.id))
    }
}

// MARK: - 5. Keyboard Helpers (iOS 17+ / macOS 14+ guarded for iOS 16 compatibility)

private struct CalendarCellKeyboardModifier: ViewModifier {
    let onMove: (Int) -> Void
    let onShiftMonth: (Int) -> Void
    let onBoundary: (Bool) -> Void
    let onSelect: () -> Void
    let onEscape: () -> Void

    func body(content: Content) -> some View {
        if #available(iOS 17.0, macOS 14.0, *) {
            content.onKeyPress { press in
                switch press.key {
                case .leftArrow:
                    onMove(-1)
                    return .handled
                case .rightArrow:
                    onMove(1)
                    return .handled
                case .upArrow:
                    onMove(-7)
                    return .handled
                case .downArrow:
                    onMove(7)
                    return .handled
                case .pageUp:
                    onShiftMonth(-1)
                    return .handled
                case .pageDown:
                    onShiftMonth(1)
                    return .handled
                case .home:
                    onBoundary(true)
                    return .handled
                case .end:
                    onBoundary(false)
                    return .handled
                case .return, .space:
                    onSelect()
                    return .handled
                case .escape:
                    onEscape()
                    return .handled
                default:
                    return .ignored
                }
            }
        } else {
            content
        }
    }
}

public struct TimelineCalendarLayoutFramesPreferenceKey: PreferenceKey {
    public static var defaultValue: [String: CGRect] = [:]
    public static func reduce(value: inout [String: CGRect], nextValue: () -> [String: CGRect]) {
        value.merge(nextValue(), uniquingKeysWith: { _, latest in latest })
    }
}

private struct DayPanelEscapeModifier: ViewModifier {
    let enabled: Bool
    let onEscape: () -> Void

    func body(content: Content) -> some View {
        if #available(iOS 17.0, macOS 14.0, *), enabled {
            content.onKeyPress(.escape) {
                onEscape()
                return .handled
            }
        } else {
            content
        }
    }
}
