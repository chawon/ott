package app.ottline.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ottline.data.CalendarMonthResult
import app.ottline.data.OttlineRepository
import app.ottline.data.RecallUiModel
import app.ottline.data.local.PreferencesSnapshot
import app.ottline.domain.BookshelfBuilder
import app.ottline.domain.CalendarLoadState
import app.ottline.domain.CalendarMedia
import app.ottline.domain.CsvExporter
import app.ottline.domain.RecordDate
import app.ottline.domain.TimelineCalendarHelper
import app.ottline.model.BookClassification
import app.ottline.model.LogStatus
import app.ottline.model.Occasion
import app.ottline.model.Place
import app.ottline.model.RecommendationItem
import app.ottline.model.TitleSearchItem
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.ui.TimelineFilterState
import app.ottline.ui.components.PosterImage
import app.ottline.ui.components.RecordFeelingBadge
import app.ottline.ui.components.noSwipeNav
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.i18n.OttlineStrings
import app.ottline.ui.i18n.tr
import app.ottline.ui.layout.LocalAdaptiveLayoutMetrics
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.util.CardExporter
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelineScreen(
    allLogs: List<WatchLog>,
    classifications: List<BookClassification>,
    prefsSnapshot: PreferencesSnapshot,
    repository: OttlineRepository,
    filterState: TimelineFilterState = TimelineFilterState(),
    onUpdateFilter: ((TimelineFilterState) -> TimelineFilterState) -> Unit = {},
    onOpenQuickRecord: (QuickRecordRequest) -> Unit,
    onOpenTitleDetail: (String) -> Unit,
    onOpenCalendarTitleDetail: (String) -> Unit = onOpenTitleDetail,
    onOpenRecallTitleDetail: (RecallUiModel, Boolean) -> Unit = { recall, _ ->
        onOpenTitleDetail(recall.record.title.id)
    },
    onOpenReport: () -> Unit,
    onOpenBookshelf: () -> Unit,
    localLogsLoaded: Boolean = true
) {
    val context = LocalContext.current
    val locale = LocalAppLocale.current
    val palette = LocalOttlinePalette.current
    val metrics = LocalAdaptiveLayoutMetrics.current
    val scope = rememberCoroutineScope()
    val latestFilterState by rememberUpdatedState(filterState)

    val contentTypeTab = filterState.typeFilter
    val searchQuery = filterState.query
    val statusFilter = remember(filterState.statusFilter) {
        runCatching { LogStatus.valueOf(filterState.statusFilter) }.getOrNull()
    }
    val placeFilter = filterState.placeFilter
    val occasionFilter = filterState.occasionFilter
    val isCalendarMode = filterState.viewMode == "CALENDAR"
    val calendarMedia = remember(contentTypeTab) { CalendarMedia.fromFilterKey(contentTypeTab) }
    val includeWishlist = filterState.includeWishlist

    var filterExpanded by rememberSaveable { mutableStateOf(false) }
    var platformFilter by rememberSaveable { mutableStateOf("") }
    var originFilter by rememberSaveable { mutableStateOf("ALL") }

    // Server cursor pagination state (list mode)
    var nextCursor by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf(false) }

    // Monthly calendar & low-pressure recall state (#345)
    val lifecycleOwner = LocalLifecycleOwner.current
    var futureMode by rememberSaveable { mutableStateOf(false) }
    val calendarRecordRevision by repository.calendar.recordRevision.collectAsState()
    val outboxCount by repository.outboxCountFlow.collectAsState(initial = 0)
    var calendarRefreshNonce by remember { mutableIntStateOf(0) }
    var calendarZone by remember { mutableStateOf(repository.calendar.currentZoneId()) }
    var calendarToday by remember { mutableStateOf(repository.calendar.currentLocalToday()) }
    val effectiveMonth = remember(filterState.calendarMonth, calendarToday) {
        TimelineCalendarHelper.resolveEffectiveMonth(filterState.calendarMonth, calendarToday)
    }
    val validSelectedDay = remember(filterState.selectedCalendarDay, effectiveMonth) {
        filterState.selectedCalendarDay?.takeIf {
            TimelineCalendarHelper.isValidCalendarDay(it) && it.startsWith("$effectiveMonth-")
        }
    }

    var calendarResult by remember {
        mutableStateOf(
            CalendarMonthResult(
                state = CalendarLoadState.LOADING,
                records = emptyList(),
                asOf = null
            )
        )
    }
    var recallModel by remember { mutableStateOf<RecallUiModel?>(null) }
    val viewSwitchFocusRequester = remember { FocusRequester() }

    val listScrollState = rememberLazyListState(
        initialFirstVisibleItemIndex = filterState.listScrollIndex,
        initialFirstVisibleItemScrollOffset = filterState.listScrollOffset
    )
    val calendarScrollState = rememberLazyListState(
        initialFirstVisibleItemIndex = filterState.calendarScrollIndex,
        initialFirstVisibleItemScrollOffset = filterState.calendarScrollOffset
    )
    val dayPanelScrollState = rememberLazyListState(
        initialFirstVisibleItemIndex = filterState.dayPanelScrollIndex,
        initialFirstVisibleItemScrollOffset = filterState.dayPanelScrollOffset
    )

    LaunchedEffect(listScrollState) {
        snapshotFlow { listScrollState.firstVisibleItemIndex to listScrollState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (idx, offset) ->
                if (latestFilterState.listScrollIndex != idx || latestFilterState.listScrollOffset != offset) {
                    onUpdateFilter { it.copy(listScrollIndex = idx, listScrollOffset = offset) }
                }
            }
    }
    LaunchedEffect(calendarScrollState) {
        snapshotFlow { calendarScrollState.firstVisibleItemIndex to calendarScrollState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (idx, offset) ->
                if (latestFilterState.calendarScrollIndex != idx || latestFilterState.calendarScrollOffset != offset) {
                    onUpdateFilter { it.copy(calendarScrollIndex = idx, calendarScrollOffset = offset) }
                }
            }
    }
    LaunchedEffect(dayPanelScrollState) {
        snapshotFlow { dayPanelScrollState.firstVisibleItemIndex to dayPanelScrollState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (idx, offset) ->
                if (latestFilterState.dayPanelScrollIndex != idx || latestFilterState.dayPanelScrollOffset != offset) {
                    onUpdateFilter { it.copy(dayPanelScrollIndex = idx, dayPanelScrollOffset = offset) }
                }
            }
    }

    // Refresh local clock/timezone and re-query calendar/recall on resume or network reconnect
    DisposableEffect(lifecycleOwner, futureMode) {
        if (futureMode) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    calendarZone = repository.calendar.currentZoneId()
                    calendarToday = repository.calendar.currentLocalToday()
                    calendarRefreshNonce++
                    repository.calendar.scheduleFlushCalendarEvents()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    DisposableEffect(context, futureMode) {
        if (futureMode) {
            onDispose { }
        } else {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            var skipInitialOnlineCallback = repository.isNetworkOnline()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (skipInitialOnlineCallback) {
                        skipInitialOnlineCallback = false
                    } else {
                        calendarRefreshNonce++
                        repository.calendar.scheduleFlushCalendarEvents()
                    }
                }

                override fun onLost(network: Network) {
                    skipInitialOnlineCallback = false
                    calendarRefreshNonce++
                }
            }
            val registered = runCatching {
                cm?.registerDefaultNetworkCallback(callback)
                cm != null
            }.getOrDefault(false)
            onDispose {
                if (registered) {
                    runCatching { cm?.unregisterNetworkCallback(callback) }
                }
            }
        }
    }

    LaunchedEffect(
        futureMode,
        isCalendarMode,
        effectiveMonth,
        calendarMedia,
        includeWishlist,
        calendarZone,
        prefsSnapshot.userId,
        prefsSnapshot.deviceId,
        prefsSnapshot.authRevokedReconnectPending,
        calendarRecordRevision,
        calendarRefreshNonce,
        localLogsLoaded
    ) {
        if (futureMode || !isCalendarMode) return@LaunchedEffect
        val outboxIds = runCatching {
            repository.db.outboxDao().getAll().mapTo(HashSet()) { it.targetLogId }
        }.getOrDefault(emptySet())
        val preview = repository.calendar.readLocalMonthSnapshot(
            month = effectiveMonth,
            media = calendarMedia,
            includeWishlist = includeWishlist,
            allLocalLogs = allLogs,
            outboxLogIds = outboxIds,
            localLogsLoaded = localLogsLoaded
        )
        if (repository.isNetworkOnline() &&
            !prefsSnapshot.userId.isNullOrBlank() &&
            !prefsSnapshot.deviceId.isNullOrBlank() &&
            !prefsSnapshot.authRevokedReconnectPending
        ) {
            calendarResult = CalendarMonthResult(
                state = if (preview.canTrustAsComplete) CalendarLoadState.COMPLETE else CalendarLoadState.LOADING,
                records = preview.records,
                asOf = preview.asOf
            )
        }
        calendarResult = repository.calendar.loadMonth(
            month = effectiveMonth,
            media = calendarMedia,
            includeWishlist = includeWishlist,
            allLocalLogs = if (localLogsLoaded) allLogs else null,
            outboxLogIds = outboxIds
        )
    }

    // Keep displayed local records reactive immediately on local edits/deletes without dropping load state
    val displayedCalendarRecords = remember(
        allLogs,
        calendarResult,
        effectiveMonth,
        calendarMedia,
        includeWishlist,
        calendarZone
    ) {
        if (calendarResult.state == CalendarLoadState.COMPLETE) {
            calendarResult.records
        } else {
            val localFallback = allLogs.filter { log ->
                TimelineCalendarHelper.matchesCalendarFilter(log, calendarMedia, includeWishlist) &&
                    RecordDate.recordDateInput(log.watchedAt, calendarZone).startsWith("$effectiveMonth-")
            }
            if (calendarResult.records.isEmpty()) localFallback else calendarResult.records
        }
    }

    val calendarRecordsByDay = remember(displayedCalendarRecords, effectiveMonth, calendarZone) {
        TimelineCalendarHelper.groupCalendarRecords(displayedCalendarRecords, effectiveMonth, calendarZone)
    }
    val selectedDayRecords = remember(validSelectedDay, calendarRecordsByDay) {
        validSelectedDay?.let { calendarRecordsByDay[it].orEmpty() }.orEmpty()
    }

    LaunchedEffect(
        futureMode,
        calendarZone,
        calendarToday,
        prefsSnapshot.userId,
        prefsSnapshot.deviceId,
        prefsSnapshot.authRevokedReconnectPending,
        outboxCount,
        calendarRecordRevision,
        calendarRefreshNonce
    ) {
        if (futureMode) return@LaunchedEffect
        recallModel = repository.calendar.loadRecall(revision = calendarRecordRevision)
    }

    // Future Timeline ("내 미래는?") state backed by account+locale-scoped RecommendationCoordinator
    val futureUiState by repository.recommendations.uiState.collectAsState()
    var catalogTarget by remember { mutableStateOf<RecommendationItem?>(null) }
    var catalogCandidates by remember { mutableStateOf<List<TitleSearchItem>>(emptyList()) }
    var catalogLoading by remember { mutableStateOf(false) }
    var catalogError by remember { mutableStateOf(false) }
    var catalogJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(futureMode, prefsSnapshot.userId, prefsSnapshot.deviceId, prefsSnapshot.locale) {
        repository.recommendations.syncScope(
            userId = prefsSnapshot.userId,
            deviceId = prefsSnapshot.deviceId,
            locale = prefsSnapshot.locale,
            active = futureMode
        )
    }

    DisposableEffect(lifecycleOwner, futureMode) {
        if (!futureMode) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    repository.recommendations.reconcileOnResumeOrReconnect()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
    }

    DisposableEffect(context, futureMode) {
        if (!futureMode) {
            onDispose { }
        } else {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            var skipInitialOnlineCallback = repository.isNetworkOnline()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (skipInitialOnlineCallback) {
                        skipInitialOnlineCallback = false
                    } else {
                        repository.recommendations.reconcileOnResumeOrReconnect()
                    }
                }

                override fun onLost(network: Network) {
                    skipInitialOnlineCallback = false
                }
            }
            val registered = runCatching {
                cm?.registerDefaultNetworkCallback(callback)
                cm != null
            }.getOrDefault(false)
            onDispose {
                if (registered) {
                    runCatching { cm?.unregisterNetworkCallback(callback) }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            catalogJob?.cancel()
        }
    }

    LaunchedEffect(
        isCalendarMode,
        prefsSnapshot.userId,
        contentTypeTab,
        statusFilter,
        placeFilter,
        occasionFilter,
        platformFilter,
        originFilter,
        searchQuery
    ) {
        if (isCalendarMode) return@LaunchedEffect
        if (prefsSnapshot.userId.isNullOrBlank()) {
            nextCursor = null
            return@LaunchedEffect
        }
        runCatching {
            repository.api.getLogsPage(
                limit = 50,
                contentType = contentTypeTab,
                status = statusFilter?.name,
                origin = originFilter,
                ott = platformFilter.trim().takeIf { it.isNotEmpty() },
                place = placeFilter?.name,
                occasion = occasionFilter?.name,
                query = searchQuery.trim().takeIf { it.isNotEmpty() }
            )
        }.onSuccess { page ->
            repository.upsertLogsFromServerPage(page.items)
            nextCursor = page.nextCursor
            loadMoreError = false
        }
    }

    val activeFilterCount = listOfNotNull(
        statusFilter,
        placeFilter,
        occasionFilter,
        platformFilter.takeIf { it.isNotBlank() },
        originFilter.takeIf { it != "ALL" }
    ).size

    val filteredLogs = remember(
        allLogs,
        contentTypeTab,
        searchQuery,
        statusFilter,
        placeFilter,
        occasionFilter,
        platformFilter,
        originFilter
    ) {
        val q = searchQuery.trim().lowercase()
        allLogs.filter { log ->
            val matchesContent = when (contentTypeTab) {
                "VIDEO" -> log.title.type != TitleType.BOOK
                "MOVIE" -> log.title.type == TitleType.MOVIE
                "SERIES" -> log.title.type == TitleType.SERIES
                "BOOK" -> log.title.type == TitleType.BOOK
                else -> true
            }
            val matchesStatus = statusFilter == null || log.status == statusFilter
            val matchesPlace = placeFilter == null || log.place == placeFilter
            val matchesOccasion = occasionFilter == null || log.occasion == occasionFilter
            val matchesPlatform = platformFilter.isBlank() ||
                (log.ott?.contains(platformFilter.trim(), ignoreCase = true) == true)
            val matchesOrigin = originFilter == "ALL" || (log.origin ?: "LOG") == originFilter
            val matchesQuery = q.isEmpty() ||
                log.title.name.lowercase().contains(q) ||
                (log.note?.lowercase()?.contains(q) == true) ||
                (log.title.author?.lowercase()?.contains(q) == true)
            matchesContent && matchesStatus && matchesPlace && matchesOccasion &&
                matchesPlatform && matchesOrigin && matchesQuery
        }.sortedByDescending { RecordDate.parseInstantMillis(it.watchedAt) }
    }

    val monthGroups = remember(filteredLogs) {
        filteredLogs.groupBy { RecordDate.monthKey(it.watchedAt) }.toList()
    }

    val classificationMap = remember(classifications) {
        classifications.associateBy { it.isbn13 }
    }

    val visibleFutureItems = remember(futureUiState, allLogs) {
        futureUiState.visibleItems(allLogs)
    }

    fun startCatalogLookup(item: RecommendationItem) {
        catalogJob?.cancel()
        catalogTarget = item
        catalogCandidates = emptyList()
        catalogLoading = true
        catalogError = false
        catalogJob = scope.launch {
            try {
                val results = repository.recommendations.searchCatalog(item)
                catalogCandidates = results
                catalogLoading = false
            } catch (_: CancellationException) {
                // Scope or dialog dismissed
            } catch (_: Exception) {
                catalogError = true
                catalogLoading = false
            }
        }
    }

    fun openRecommendationItem(item: RecommendationItem) {
        val prefilledCatalog = item.catalogTitle?.takeIf { it.type == item.type }
        if (item.type != TitleType.BOOK && prefilledCatalog != null) {
            onOpenQuickRecord(
                QuickRecordRequest(
                    initialTypeTab = item.type.wireValue,
                    preselectedSearchItem = prefilledCatalog,
                    preferredStatus = LogStatus.WISHLIST,
                    selectSource = "recommendation",
                    autoFocusSearch = false
                )
            )
        } else {
            startCatalogLookup(item)
        }
    }

    fun handleSwitchView(toCalendar: Boolean) {
        if (toCalendar == isCalendarMode) return
        if (toCalendar) {
            val normalizedType = CalendarMedia.fromFilterKey(filterState.typeFilter).filterKey
            val resolvedMonth = TimelineCalendarHelper.resolveEffectiveMonth(
                filterState.calendarMonth,
                calendarToday
            )
            onUpdateFilter {
                it.copy(
                    viewMode = "CALENDAR",
                    typeFilter = normalizedType,
                    calendarMonth = resolvedMonth
                )
            }
            repository.calendar.trackCalendarOpen()
        } else {
            onUpdateFilter { it.copy(viewMode = "LIST") }
        }
    }

    fun handleChangeCalendarMonth(nextMonth: String) {
        if (nextMonth == effectiveMonth) return
        onUpdateFilter {
            it.copy(
                calendarMonth = nextMonth,
                selectedCalendarDay = null,
                dayPanelScrollIndex = 0,
                dayPanelScrollOffset = 0,
                compactLandscapeScrollOffset = 0
            )
        }
        repository.calendar.trackMonthChange()
    }

    fun handleSelectCalendarDay(day: String) {
        val isNewSelection = validSelectedDay != day
        onUpdateFilter {
            it.copy(
                calendarMonth = effectiveMonth,
                selectedCalendarDay = day,
                dayPanelScrollIndex = 0,
                dayPanelScrollOffset = 0
            )
        }
        if (isNewSelection) {
            repository.calendar.trackDaySelect()
        }
    }

    fun handleDismissRecall(recall: RecallUiModel) {
        val uid = prefsSnapshot.userId ?: return
        repository.calendar.dismissRecall(uid, recall.weekStart, recall.record.id)
        recallModel = null
        runCatching { viewSwitchFocusRequester.requestFocus() }
    }

    @Composable
    fun TimelineHeaderAndTools() {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = tr("남겨둔 이야기", "THE STORIES YOU KEPT"),
                style = MaterialTheme.typography.labelSmall,
                color = palette.mutedInk
            )
            Text(
                text = if (futureMode) {
                    tr("미래의 타임라인", "Future timeline")
                } else if (!prefsSnapshot.nickname.isNullOrBlank()) {
                    tr("${prefsSnapshot.nickname}님의 타임라인", "${prefsSnapshot.nickname}'s timeline")
                } else {
                    tr("나의 타임라인", "My timeline")
                },
                style = MaterialTheme.typography.headlineMedium,
                color = palette.ink
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .noSwipeNav()
                    .horizontalScroll(rememberScrollState())
            ) {
                AssistChip(
                    onClick = onOpenReport,
                    shape = RoundedCornerShape(8.dp),
                    leadingIcon = { Icon(Icons.Outlined.BarChart, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(tr("내 이용 리포트", "My report")) }
                )
                AssistChip(
                    onClick = onOpenBookshelf,
                    shape = RoundedCornerShape(8.dp),
                    leadingIcon = { Icon(Icons.Outlined.AutoStories, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(tr("내 서가", "Bookshelf")) }
                )
                if (!prefsSnapshot.userId.isNullOrBlank()) {
                    AssistChip(
                        onClick = {
                            val nextFuture = !futureMode
                            futureMode = nextFuture
                            if (nextFuture) {
                                repository.trackEvent("recommendation_open")
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = {
                            Text(if (futureMode) tr("타임라인으로 돌아가기", "Back to timeline") else tr("내 미래는?", "What's my future?"))
                        }
                    )
                }
                if (filteredLogs.isNotEmpty() && !futureMode && !isCalendarMode) {
                    val csvChooser = tr("CSV 내보내기", "Export CSV")
                    AssistChip(
                        onClick = {
                            scope.launch {
                                val csv = CsvExporter.buildCsv(filteredLogs, locale)
                                CardExporter.shareCsvText(
                                    context = context,
                                    csvContent = csv,
                                    fileName = "ottline-timeline-${RecordDate.todayInputDate()}.csv",
                                    chooserTitle = csvChooser
                                )
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("CSV") }
                    )
                }
            }
        }
    }

    if (!futureMode && isCalendarMode && metrics.isSpread) {
        // 700dp+ tablet / unfolded foldable / phone landscape two-pane calendar layout
        @Composable
        fun SpreadCalendarToolbar() {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                CalendarViewSwitch(
                    isCalendarMode = true,
                    onSelectCalendarMode = { handleSwitchView(it) },
                    onVisible = { repository.calendar.trackEntryImpression() },
                    activeFocusRequester = viewSwitchFocusRequester,
                    fillWidth = false,
                    modifier = Modifier
                        .width(248.dp)
                        .align(Alignment.CenterVertically)
                )
                CalendarFilterRow(
                    media = calendarMedia,
                    includeWishlist = includeWishlist,
                    onSelectMedia = { nextMedia ->
                        onUpdateFilter { it.copy(typeFilter = nextMedia.filterKey) }
                    },
                    onToggleWishlist = { nextWishlist ->
                        onUpdateFilter { it.copy(includeWishlist = nextWishlist) }
                    },
                    fillWidth = false,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }
        }

        @Composable
        fun SpreadCalendarCardContent() {
            MonthlyCalendarCard(
                month = effectiveMonth,
                today = calendarToday,
                selectedDay = validSelectedDay,
                records = displayedCalendarRecords,
                loadState = calendarResult.state,
                asOf = calendarResult.asOf,
                zoneId = calendarZone,
                onPreviousMonth = {
                    handleChangeCalendarMonth(
                        TimelineCalendarHelper.shiftCalendarMonth(effectiveMonth, -1)
                    )
                },
                onCurrentMonth = {
                    handleChangeCalendarMonth(calendarToday.take(7))
                },
                onNextMonth = {
                    handleChangeCalendarMonth(
                        TimelineCalendarHelper.shiftCalendarMonth(effectiveMonth, 1)
                    )
                },
                onSelectDay = { handleSelectCalendarDay(it) },
                onRetry = { calendarRefreshNonce++ },
                onLeaveRecord = { onOpenQuickRecord(QuickRecordRequest()) }
            )
        }

        @Composable
        fun SpreadDayPanelContent() {
            CalendarDayDetailPanel(
                selectedDay = validSelectedDay,
                items = selectedDayRecords,
                loadState = calendarResult.state,
                onCloseDay = {
                    onUpdateFilter { it.copy(selectedCalendarDay = null) }
                },
                onOpenRecord = { log -> onOpenCalendarTitleDetail(log.title.id) }
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            if (maxHeight >= 520.dp) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = metrics.horizontalPadding, vertical = 16.dp)
                        .testTag("calendar_two_pane")
                ) {
                    TimelineHeaderAndTools()
                    SpreadCalendarToolbar()
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        LazyColumn(
                            state = calendarScrollState,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = Modifier
                                .weight(1.12f)
                                .fillMaxHeight()
                                .testTag("calendar_left_pane")
                        ) {
                            item(key = "calendar_month") {
                                SpreadCalendarCardContent()
                            }
                            recallModel?.let { activeRecall ->
                                item(key = "calendar_recall_${activeRecall.evaluationId}") {
                                    TimelineRecallCard(
                                        recall = activeRecall,
                                        zoneId = calendarZone,
                                        onVisible = { repository.calendar.trackRecallImpression(it) },
                                        onOpen = { onOpenRecallTitleDetail(it, true) },
                                        onDismiss = { handleDismissRecall(it) }
                                    )
                                }
                            }
                        }

                        LazyColumn(
                            state = dayPanelScrollState,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = Modifier
                                .weight(0.88f)
                                .fillMaxHeight()
                                .testTag("calendar_right_pane")
                        ) {
                            item(key = "calendar_day_detail") {
                                SpreadDayPanelContent()
                            }
                        }
                    }
                }
            } else {
                // Short wide viewport (phone landscape / horizontal split-screen): scroll chrome with both panes
                val compactLandscapeScrollState = rememberScrollState(
                    initial = filterState.compactLandscapeScrollOffset
                )
                var compactScrollUserInteracted by remember { mutableStateOf(false) }
                var compactScrollObservedPositive by remember { mutableStateOf(false) }
                var previousCompactMonth by remember { mutableStateOf(effectiveMonth) }

                LaunchedEffect(effectiveMonth) {
                    if (previousCompactMonth != effectiveMonth) {
                        previousCompactMonth = effectiveMonth
                        compactScrollUserInteracted = false
                        compactScrollObservedPositive = false
                        compactLandscapeScrollState.scrollTo(0)
                        if (latestFilterState.compactLandscapeScrollOffset != 0) {
                            onUpdateFilter { it.copy(compactLandscapeScrollOffset = 0) }
                        }
                    }
                }

                LaunchedEffect(compactLandscapeScrollState) {
                    snapshotFlow {
                        Triple(
                            compactLandscapeScrollState.value,
                            compactLandscapeScrollState.maxValue,
                            compactLandscapeScrollState.isScrollInProgress
                        )
                    }
                        .distinctUntilChanged()
                        .collect { (value, maxVal, inProgress) ->
                            if (inProgress) {
                                compactScrollUserInteracted = true
                            }
                            if (maxVal > 0 && value > 0) {
                                compactScrollObservedPositive = true
                            }
                            if ((compactScrollUserInteracted || compactScrollObservedPositive) &&
                                latestFilterState.compactLandscapeScrollOffset != value
                            ) {
                                onUpdateFilter { it.copy(compactLandscapeScrollOffset = value) }
                            }
                        }
                }

                LaunchedEffect(compactLandscapeScrollState.maxValue, selectedDayRecords.size) {
                    val target = latestFilterState.compactLandscapeScrollOffset
                    if (!compactScrollUserInteracted &&
                        !compactScrollObservedPositive &&
                        target > 0 &&
                        compactLandscapeScrollState.value < target &&
                        compactLandscapeScrollState.maxValue >= target
                    ) {
                        compactLandscapeScrollState.scrollTo(target)
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(compactLandscapeScrollState)
                        .padding(horizontal = metrics.horizontalPadding, vertical = 12.dp)
                        .testTag("calendar_two_pane")
                ) {
                    TimelineHeaderAndTools()
                    SpreadCalendarToolbar()
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(1.12f)
                                .testTag("calendar_left_pane")
                        ) {
                            SpreadCalendarCardContent()
                            recallModel?.let { activeRecall ->
                                TimelineRecallCard(
                                    recall = activeRecall,
                                    zoneId = calendarZone,
                                    onVisible = { repository.calendar.trackRecallImpression(it) },
                                    onOpen = { onOpenRecallTitleDetail(it, true) },
                                    onDismiss = { handleDismissRecall(it) }
                                )
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .weight(0.88f)
                                .testTag("calendar_right_pane")
                        ) {
                            SpreadDayPanelContent()
                        }
                    }
                }
            }
        }
    } else if (!futureMode && isCalendarMode) {
        // < 700dp compact phone / folded foldable single-column calendar layout
        LazyColumn(
            state = calendarScrollState,
            contentPadding = PaddingValues(horizontal = metrics.horizontalPadding, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("calendar_single_pane")
        ) {
            item(key = "calendar_header") {
                TimelineHeaderAndTools()
            }
            item(key = "calendar_switch") {
                CalendarViewSwitch(
                    isCalendarMode = true,
                    onSelectCalendarMode = { handleSwitchView(it) },
                    onVisible = { repository.calendar.trackEntryImpression() },
                    activeFocusRequester = viewSwitchFocusRequester
                )
            }
            item(key = "calendar_filters") {
                CalendarFilterRow(
                    media = calendarMedia,
                    includeWishlist = includeWishlist,
                    onSelectMedia = { nextMedia ->
                        onUpdateFilter { it.copy(typeFilter = nextMedia.filterKey) }
                    },
                    onToggleWishlist = { nextWishlist ->
                        onUpdateFilter { it.copy(includeWishlist = nextWishlist) }
                    }
                )
            }
            item(key = "calendar_month") {
                MonthlyCalendarCard(
                    month = effectiveMonth,
                    today = calendarToday,
                    selectedDay = validSelectedDay,
                    records = displayedCalendarRecords,
                    loadState = calendarResult.state,
                    asOf = calendarResult.asOf,
                    zoneId = calendarZone,
                    onPreviousMonth = {
                        handleChangeCalendarMonth(
                            TimelineCalendarHelper.shiftCalendarMonth(effectiveMonth, -1)
                        )
                    },
                    onCurrentMonth = {
                        handleChangeCalendarMonth(calendarToday.take(7))
                    },
                    onNextMonth = {
                        handleChangeCalendarMonth(
                            TimelineCalendarHelper.shiftCalendarMonth(effectiveMonth, 1)
                        )
                    },
                    onSelectDay = { handleSelectCalendarDay(it) },
                    onRetry = { calendarRefreshNonce++ },
                    onLeaveRecord = { onOpenQuickRecord(QuickRecordRequest()) }
                )
            }
            item(key = "calendar_day_detail") {
                CalendarDayDetailPanel(
                    selectedDay = validSelectedDay,
                    items = selectedDayRecords,
                    loadState = calendarResult.state,
                    onCloseDay = {
                        onUpdateFilter { it.copy(selectedCalendarDay = null) }
                    },
                    onOpenRecord = { log -> onOpenCalendarTitleDetail(log.title.id) }
                )
            }
            recallModel?.let { activeRecall ->
                item(key = "calendar_recall_${activeRecall.evaluationId}") {
                    TimelineRecallCard(
                        recall = activeRecall,
                        zoneId = calendarZone,
                        onVisible = { repository.calendar.trackRecallImpression(it) },
                        onOpen = { onOpenRecallTitleDetail(it, true) },
                        onDismiss = { handleDismissRecall(it) }
                    )
                }
            }
        }
    } else {
    LazyColumn(
        state = listScrollState,
        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Heading & Tools
        item {
            TimelineHeaderAndTools()
        }

        if (futureMode) {
            futureTimelineItems(
                state = futureUiState,
                visibleItems = visibleFutureItems,
                onGenerate = { repository.recommendations.generate() },
                onRetry = { repository.recommendations.retry() },
                onSyncRetry = { repository.recommendations.reload(retryPending = false) },
                onOpenItem = { openRecommendationItem(it) },
                onDismissItem = { repository.recommendations.dismiss(it) },
                onUndoDismiss = { repository.recommendations.undoDismiss() }
            )
        } else {
            item(key = "list_view_switch") {
                CalendarViewSwitch(
                    isCalendarMode = false,
                    onSelectCalendarMode = { handleSwitchView(it) },
                    onVisible = { repository.calendar.trackEntryImpression() },
                    activeFocusRequester = viewSwitchFocusRequester
                )
            }
            recallModel?.let { activeRecall ->
                item(key = "list_recall_${activeRecall.evaluationId}") {
                    TimelineRecallCard(
                        recall = activeRecall,
                        zoneId = calendarZone,
                        onVisible = { repository.calendar.trackRecallImpression(it) },
                        onOpen = { onOpenRecallTitleDetail(it, false) },
                        onDismiss = { handleDismissRecall(it) }
                    )
                }
            }
            // Search + Content Tabs + Foldable "그날의 순간으로 찾기"
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { q -> onUpdateFilter { it.copy(query = q) } },
                        placeholder = { Text(tr("제목, 저자, 남겨둔 문장으로 검색", "Search title, author, or note")) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onUpdateFilter { it.copy(query = "") } }) {
                                    Icon(Icons.Outlined.Close, contentDescription = tr("지우기", "Clear"))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "ALL" to tr("전체", "All"),
                            "VIDEO" to tr("영상", "Video"),
                            "BOOK" to tr("책", "Book")
                        ).forEach { (key, label) ->
                            val tabSelected = contentTypeTab == key || (key == "VIDEO" && contentTypeTab in listOf("MOVIE", "SERIES"))
                            FilterChip(
                                selected = tabSelected,
                                onClick = { onUpdateFilter { it.copy(typeFilter = key) } },
                                shape = RoundedCornerShape(8.dp),
                                label = {
                                    Text(
                                        text = label,
                                        fontWeight = if (tabSelected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = palette.card,
                                    labelColor = palette.mutedInk,
                                    selectedContainerColor = palette.paperStrong,
                                    selectedLabelColor = palette.brandNavy
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = tabSelected,
                                    borderColor = palette.border,
                                    selectedBorderColor = palette.brandNavy,
                                    borderWidth = 1.dp,
                                    selectedBorderWidth = 1.dp
                                )
                            )
                        }

                        FilterChip(
                            selected = filterExpanded || activeFilterCount > 0,
                            onClick = { filterExpanded = !filterExpanded },
                            shape = RoundedCornerShape(8.dp),
                            leadingIcon = {
                                Icon(Icons.Outlined.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                val badge = if (activeFilterCount > 0) " ($activeFilterCount)" else ""
                                Text(tr("그날의 순간으로 찾기$badge", "Moments$badge"))
                            }
                        )
                    }

                    // Active moment chips banner when collapsed so deep-linked filters are immediately visible
                    if (!filterExpanded && activeFilterCount > 0) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            placeFilter?.let { p ->
                                AssistChip(
                                    onClick = { onUpdateFilter { it.copy(placeFilter = null) } },
                                    shape = RoundedCornerShape(8.dp),
                                    label = { Text("${OttlineStrings.placeLabel(p, locale)} ✕") }
                                )
                            }
                            occasionFilter?.let { o ->
                                AssistChip(
                                    onClick = { onUpdateFilter { it.copy(occasionFilter = null) } },
                                    shape = RoundedCornerShape(8.dp),
                                    label = { Text("${OttlineStrings.occasionLabel(o, locale)} ✕") }
                                )
                            }
                            statusFilter?.let { st ->
                                AssistChip(
                                    onClick = { onUpdateFilter { it.copy(statusFilter = "ALL") } },
                                    shape = RoundedCornerShape(8.dp),
                                    label = { Text("${OttlineStrings.statusLabel(st, TitleType.MOVIE, locale)} ✕") }
                                )
                            }
                        }
                    }

                    if (filterExpanded) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.card,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = tr("그날의 순간으로 찾기", "Find by the moment"),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.brandNavy
                                    )
                                    if (activeFilterCount > 0) {
                                        TextButton(
                                            onClick = {
                                                onUpdateFilter {
                                                    it.copy(
                                                        statusFilter = "ALL",
                                                        placeFilter = null,
                                                        occasionFilter = null
                                                    )
                                                }
                                                platformFilter = ""
                                                originFilter = "ALL"
                                            },
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Text(tr("조건 지우기", "Clear all"), color = palette.danger)
                                        }
                                    }
                                }

                                Text(tr("상태", "Status"), style = MaterialTheme.typography.labelMedium, color = palette.mutedInk)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val filterTitleType = if (contentTypeTab == "BOOK") TitleType.BOOK else TitleType.MOVIE
                                    LogStatus.entries.forEach { st ->
                                        FilterChip(
                                            selected = statusFilter == st,
                                            onClick = {
                                                onUpdateFilter {
                                                    it.copy(statusFilter = if (statusFilter == st) "ALL" else st.name)
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            label = { Text(OttlineStrings.statusLabel(st, filterTitleType, locale)) }
                                        )
                                    }
                                }

                                Text(tr("머문 장소", "Place"), style = MaterialTheme.typography.labelMedium, color = palette.mutedInk)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Place.entries.forEach { p ->
                                        FilterChip(
                                            selected = placeFilter == p,
                                            onClick = {
                                                onUpdateFilter {
                                                    it.copy(placeFilter = if (placeFilter == p) null else p)
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            label = { Text(OttlineStrings.placeLabel(p, locale)) }
                                        )
                                    }
                                }

                                Text(tr("함께한 순간", "Occasion"), style = MaterialTheme.typography.labelMedium, color = palette.mutedInk)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Occasion.entries.forEach { occ ->
                                        FilterChip(
                                            selected = occasionFilter == occ,
                                            onClick = {
                                                onUpdateFilter {
                                                    it.copy(occasionFilter = if (occasionFilter == occ) null else occ)
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            label = { Text(OttlineStrings.occasionLabel(occ, locale)) }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = platformFilter,
                                    onValueChange = { platformFilter = it },
                                    placeholder = { Text(tr("플랫폼·서점 이름 필터 (예: 넷플릭스, 교보)", "Platform or bookstore filter")) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            if (filteredLogs.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.card,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Text(
                                text = if (activeFilterCount > 0 || searchQuery.isNotBlank()) {
                                    tr("고른 순간과 일치하는 기록이 아직 없어요.", "No records match these filters.")
                                } else {
                                    tr("아직 남겨둔 타임라인이 없어요.", "Your timeline is waiting for its first story.")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.mutedInk
                            )
                            Button(
                                onClick = { onOpenQuickRecord(QuickRecordRequest()) },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.brandOrange,
                                    contentColor = Color(0xFF0F0F0F)
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(tr("기록 남기기", "Leave a record"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                monthGroups.forEach { (mk, itemsInMonth) ->
                    item(key = "hdr_$mk") {
                        Text(
                            text = "${RecordDate.formatMonthLabel(mk, locale)} · ${itemsInMonth.size}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.brandNavy,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(itemsInMonth, key = { it.id }) { log ->
                        val kdcLabel = if (locale == "ko" && log.title.type == TitleType.BOOK) {
                            BookshelfBuilder.normalizeBookIsbn13(log.title)
                                ?.let { classificationMap[it] }
                                ?.takeIf { it.status == "RESOLVED" && it.kdcMajor != null }
                                ?.let { OttlineStrings.kdcCategoryTitle(it.kdcMajor!!, locale) }
                        } else null

                        TimelineReadingLogRow(
                            log = log,
                            kdcBadge = kdcLabel,
                            onClick = { onOpenTitleDetail(log.title.id) }
                        )
                    }
                }

                if (nextCursor != null) {
                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            if (loadMoreError) {
                                Text(
                                    text = tr("이전 기록을 불러오지 못했어요.", "Could not load older records."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.danger
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    val cursor = nextCursor ?: return@OutlinedButton
                                    scope.launch {
                                        loadingMore = true
                                        loadMoreError = false
                                        runCatching {
                                            repository.api.getLogsPage(
                                                limit = 50,
                                                cursor = cursor,
                                                contentType = contentTypeTab,
                                                status = statusFilter?.name,
                                                origin = originFilter,
                                                ott = platformFilter.trim().takeIf { it.isNotEmpty() },
                                                place = placeFilter?.name,
                                                occasion = occasionFilter?.name,
                                                query = searchQuery.trim().takeIf { it.isNotEmpty() }
                                            )
                                        }.onSuccess { resp ->
                                            repository.upsertLogsFromServerPage(resp.items)
                                            nextCursor = resp.nextCursor
                                            loadingMore = false
                                        }.onFailure {
                                            loadMoreError = true
                                            loadingMore = false
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                enabled = !loadingMore,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(if (loadingMore) tr("불러오는 중…", "Loading…") else tr("이전 기록 더 불러오기", "Load older records"))
                            }
                        }
                    }
                }
            }
        }
    }
    }

    catalogTarget?.let { target ->
        FutureCatalogPickerDialog(
            targetItem = target,
            candidates = catalogCandidates,
            loading = catalogLoading,
            error = catalogError,
            onRetry = { startCatalogLookup(target) },
            onSelectCandidate = { chosen ->
                catalogJob?.cancel()
                catalogTarget = null
                onOpenQuickRecord(
                    QuickRecordRequest(
                        initialTypeTab = target.type.wireValue,
                        preselectedSearchItem = chosen,
                        preferredStatus = LogStatus.WISHLIST,
                        selectSource = "recommendation",
                        autoFocusSearch = false
                    )
                )
            },
            onSearchManually = {
                catalogJob?.cancel()
                catalogTarget = null
                onOpenQuickRecord(
                    QuickRecordRequest(
                        initialQuery = target.name,
                        initialTypeTab = target.type.wireValue,
                        preferredStatus = LogStatus.WISHLIST,
                        selectSource = "recommendation",
                        autoFocusSearch = true
                    )
                )
            },
            onDismiss = {
                catalogJob?.cancel()
                catalogTarget = null
            }
        )
    }
}

/**
 * Full chronological reading-archive row aligned with `timeline.module.css` (`≤767.98px`):
 * - Independent left date column (weekday + bold day-of-month)
 * - 58×84 poster
 * - Multi-line wrapped Status/Feeling + `FlowRow` Moment items + readable Note paragraph (safe at 320dp & 200% font scale).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelineReadingLogRow(
    log: WatchLog,
    onClick: () -> Unit,
    kdcBadge: String? = null
) {
    val palette = LocalOttlinePalette.current
    val locale = LocalAppLocale.current
    var spoilerRevealed by rememberSaveable(log.id) { mutableStateOf(false) }

    val parsedDate = remember(log.watchedAt) {
        runCatching { LocalDate.parse(RecordDate.recordDateInput(log.watchedAt)) }.getOrNull()
    }
    val dayNumber = parsedDate?.dayOfMonth?.toString()?.padStart(2, '0') ?: "--"
    val dowLabel = remember(parsedDate, locale) {
        val javaLoc = if (locale == "en") Locale.ENGLISH else Locale.KOREAN
        parsedDate?.dayOfWeek?.getDisplayName(TextStyle.SHORT, javaLoc).orEmpty()
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(14.dp)
        ) {
            // Editorial Left Date Column
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(min = 40.dp)
                    .padding(top = 2.dp)
            ) {
                Text(
                    text = dayNumber,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 21.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = palette.ink,
                    maxLines = 1
                )
                if (dowLabel.isNotBlank()) {
                    Text(
                        text = dowLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.subtleInk,
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            PosterImage(
                posterUrl = log.seasonPosterUrl ?: log.title.posterUrl,
                titleName = log.title.name,
                titleType = log.title.type,
                modifier = Modifier.size(width = 58.dp, height = 84.dp),
                widthBucket = "w342"
            )

            Spacer(Modifier.width(12.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = log.title.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                val statusAccent = if (palette.isDark) palette.ink else palette.brandNavy
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = OttlineStrings.statusLabel(log.status, log.title.type, locale),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = statusAccent,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    RecordFeelingBadge(
                        rating = log.rating,
                        titleType = log.title.type,
                        iconSize = 15.dp,
                        textStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.ink,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (log.seasonNumber != null) {
                        val ep = log.episodeNumber?.let { if (locale == "en") " · E$it" else " · ${it}화" }.orEmpty()
                        Text(
                            text = (if (locale == "en") "S${log.seasonNumber}" else "시즌 ${log.seasonNumber}") + ep,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.mutedInk,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                }

                val momentChips = buildList {
                    log.place?.let { add(OttlineStrings.placeLabel(it, locale)) }
                    log.occasion?.let { add(OttlineStrings.occasionLabel(it, locale)) }
                    log.ott?.takeIf { it.isNotBlank() }?.let { add(it) }
                    if (!kdcBadge.isNullOrBlank()) add(kdcBadge)
                }
                if (momentChips.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        momentChips.forEach { chip ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = palette.paperStrong,
                                border = BorderStroke(1.dp, palette.border)
                            ) {
                                Text(
                                    text = chip,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.brandNavy,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                if (!log.note.isNullOrBlank()) {
                    if (log.spoiler && !spoilerRevealed) {
                        Text(
                            text = tr("스포일러 포함 문장 · 눌러서 보기", "Spoiler note · Tap to reveal"),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.subtleInk,
                            modifier = Modifier
                                .clickable { spoilerRevealed = true }
                                .padding(vertical = 2.dp)
                        )
                    } else {
                        Text(
                            text = log.note.trim(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.ink,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
