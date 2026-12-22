package app.ottline

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.RecallUiModel
import app.ottline.data.TimelineCalendarCoordinator
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.local.OutboxEntity
import app.ottline.data.local.ThemeMode
import app.ottline.data.local.TitleEntity
import app.ottline.data.local.WatchLogEntity
import app.ottline.data.remote.OttlineApiClient
import app.ottline.domain.CalendarLoadState
import app.ottline.domain.CalendarMedia
import app.ottline.domain.RecordDate
import app.ottline.domain.TimelineCalendarHelper
import app.ottline.model.CalendarMonthPageResponse
import app.ottline.model.LogDraft
import app.ottline.model.LogStatus
import app.ottline.model.Occasion
import app.ottline.model.Place
import app.ottline.model.Provider
import app.ottline.model.RecallCandidateDto
import app.ottline.model.RecallEvaluationResponse
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.ui.OttlineMainViewModel
import app.ottline.ui.TimelineFilterState
import app.ottline.ui.TitleDetailNavContext
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import app.ottline.ui.layout.LocalAdaptiveLayoutMetrics
import app.ottline.ui.screens.CalendarViewSwitch
import app.ottline.ui.screens.TimelineScreen
import app.ottline.ui.screens.TitleDetailScreen
import app.ottline.ui.theme.OttlineTheme
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class TimelineCalendar345Test {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var db: OttlineDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var api: OttlineApiClient
    private lateinit var repository: OttlineRepository

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private data class RecordedAnalyticsCall(
        val headers: Map<String, String>,
        val body: String
    )

    private val analyticsCalls = CopyOnWriteArrayList<RecordedAnalyticsCall>()
    private val monthRequestPaths = CopyOnWriteArrayList<String>()
    private var monthHandler: (RecordedRequest) -> MockResponse = { req ->
        val month = req.requestUrl?.queryParameter("month") ?: "2026-12"
        val tz = req.requestUrl?.queryParameter("timeZone") ?: "Asia/Seoul"
        val (fromMs, toMs) = TimelineCalendarHelper.calendarMonthBoundsMillis(month, ZoneId.of(tz))
        MockResponse().setResponseCode(200).setBody(
            json.encodeToString(
                CalendarMonthPageResponse(
                    items = emptyList(),
                    from = Instant.ofEpochMilli(fromMs).toString(),
                    to = Instant.ofEpochMilli(toMs).toString(),
                    asOf = "2026-12-21T06:00:00Z",
                    complete = true,
                    nextCursor = null
                )
            )
        )
    }
    private var recallHandler: (RecordedRequest) -> MockResponse = {
        MockResponse().setResponseCode(200).setBody(
            json.encodeToString(
                RecallEvaluationResponse(
                    eligibility = "ineligible",
                    evaluationId = UUID.randomUUID().toString().lowercase(),
                    policyVersion = "v1",
                    evaluatedAt = "2026-12-21T06:00:00Z",
                    localDate = "2026-12-21",
                    weekStart = "2026-12-21",
                    candidate = null
                )
            )
        )
    }
    private var analyticsHandler: (RecordedRequest, String) -> MockResponse = { _, body ->
        val eventId = runCatching {
            json.parseToJsonElement(body).jsonObject["eventId"]?.jsonPrimitive?.content
        }.getOrNull() ?: UUID.randomUUID().toString().lowercase()
        MockResponse().setResponseCode(200).setBody(
            """{"eventId":"$eventId","accepted":true,"occurredAt":"2026-12-21T06:00:00Z"}"""
        )
    }

    @Before
    fun setUp() {
        analyticsCalls.clear()
        monthRequestPaths.clear()

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path.contains("/logs/calendar/month") -> {
                        monthRequestPaths.add(path)
                        monthHandler(request)
                    }
                    path.contains("/logs/calendar/recall") -> recallHandler(request)
                    path.contains("/nalytic/events") -> {
                        val headerMap = mutableMapOf<String, String>()
                        for (name in request.headers.names()) {
                            headerMap[name.lowercase()] = request.headers[name].orEmpty()
                        }
                        analyticsCalls.add(RecordedAnalyticsCall(headerMap, body))
                        analyticsHandler(request, body)
                    }
                    path.contains("/logs/page") -> MockResponse().setResponseCode(200)
                        .setBody("""{"items":[],"nextCursor":null}""")
                    path.contains("/logs/by-title") -> MockResponse().setResponseCode(200).setBody("[]")
                    path.contains("/titles/") -> MockResponse().setResponseCode(404).setBody("{}")
                    path.contains("/sync/push") -> MockResponse().setResponseCode(200)
                        .setBody("""{"serverTime":"2026-12-21T06:05:00Z","accepted":[],"rejected":[]}""")
                    path.contains("/sync/pull") -> MockResponse().setResponseCode(200)
                        .setBody("""{"serverTime":"2026-12-21T06:05:00Z","changes":{"logs":[],"titles":[]}}""")
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }
        server.start()

        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("ottline.native_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ottline.calendar_recall", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ottline.calendar_analytics", Context.MODE_PRIVATE).edit().clear().commit()

        prefs = AppPreferences(context)
        prefs.setDebugApiBaseUrl(server.url("/").toString().trimEnd('/'))
        prefs.saveAuth("user-calendar-1", "device-calendar-1", "PAIR-345")
        prefs.setLocale("ko")

        db = Room.inMemoryDatabaseBuilder(context, OttlineDatabase::class.java)
            .setDriver(JdbcSqliteDriver())
            .allowMainThreadQueries()
            .build()
        api = OttlineApiClient(prefs)
        repository = OttlineRepository(
            appContext = context,
            db = db,
            prefs = prefs,
            api = api,
            scheduleBackgroundSync = {}
        )
        repository.calendar.zoneProvider = { ZoneId.of("Asia/Seoul") }
        repository.calendar.nowProvider = { Instant.parse("2026-12-21T06:00:00Z") }
        setNetworkOnline(true)
    }

    @After
    fun tearDown() {
        setNetworkOnline(true)
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        api.httpClient.connectionPool.evictAll()
        api.httpClient.dispatcher.executorService.shutdown()
        db.close()
        server.shutdown()
    }

    private fun setNetworkOnline(online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        if (network != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            if (online) {
                shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
            shadowOf(cm).setNetworkCapabilities(network, caps)
        }
    }

    private fun makeLog(
        id: String,
        titleId: String,
        titleName: String,
        type: TitleType,
        status: LogStatus,
        watchedAt: String,
        updatedAt: String = watchedAt,
        posterUrl: String? = null,
        note: String? = null,
        place: Place? = null,
        occasion: Occasion? = null,
        ott: String? = null
    ): WatchLog = WatchLog(
        id = id,
        title = Title(
            id = titleId,
            type = type,
            name = titleName,
            year = 2025,
            posterUrl = posterUrl,
            provider = Provider.TMDB,
            providerId = "p-$titleId"
        ),
        status = status,
        note = note,
        ott = ott,
        syncStatus = "synced",
        watchedAt = watchedAt,
        place = place,
        occasion = occasion,
        createdAt = watchedAt,
        updatedAt = updatedAt
    )

    private suspend fun seedLocalLogs(vararg logs: WatchLog) {
        for (log in logs) {
            db.titleDao().upsert(TitleEntity.fromModel(log.title))
            db.watchLogDao().upsert(WatchLogEntity.fromModel(log))
        }
    }

    @Test
    fun wishlistToggleUpdatesSameDayCountFromTwoToThreeInKoreanAndEnglish() {
        val doneMovie = makeLog(
            id = "log-done-movie",
            titleId = "title-movie-1",
            titleName = "Seoul Midnight",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2026-12-10T11:00:00+09:00",
            ott = "Netflix"
        )
        val readingBook = makeLog(
            id = "log-reading-book",
            titleId = "title-book-1",
            titleName = "Paper Notes",
            type = TitleType.BOOK,
            status = LogStatus.IN_PROGRESS,
            watchedAt = "2026-12-10T14:00:00+09:00"
        )
        val savedSeries = makeLog(
            id = "log-wishlist-series",
            titleId = "title-series-1",
            titleName = "Future Orbit",
            type = TitleType.SERIES,
            status = LogStatus.WISHLIST,
            watchedAt = "2026-12-10T18:00:00+09:00"
        )
        val allThree = listOf(doneMovie, readingBook, savedSeries)
        runBlocking { seedLocalLogs(*allThree.toTypedArray()) }

        monthHandler = { req ->
            val includeWishlist = req.requestUrl?.queryParameter("includeWishlist") == "true"
            val (fromMs, toMs) = TimelineCalendarHelper.calendarMonthBoundsMillis("2026-12", ZoneId.of("Asia/Seoul"))
            val items = if (includeWishlist) allThree else listOf(doneMovie, readingBook)
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    CalendarMonthPageResponse(
                        items = items,
                        from = Instant.ofEpochMilli(fromMs).toString(),
                        to = Instant.ofEpochMilli(toMs).toString(),
                        asOf = "2026-12-21T06:00:00Z",
                        complete = true,
                        nextCursor = null
                    )
                )
            )
        }

        var filterState by mutableStateOf(
            TimelineFilterState(
                viewMode = "CALENDAR",
                calendarMonth = "2026-12",
                selectedCalendarDay = "2026-12-10",
                includeWishlist = false
            )
        )
        var locale by mutableStateOf("ko")

        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLocale provides locale,
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(412)
            ) {
                OttlineTheme(themeMode = ThemeMode.LIGHT) {
                    TimelineScreen(
                        allLogs = allThree,
                        classifications = emptyList(),
                        prefsSnapshot = prefs.current.copy(locale = locale),
                        repository = repository,
                        filterState = filterState,
                        onUpdateFilter = { transform -> filterState = transform(filterState) },
                        onOpenQuickRecord = {},
                        onOpenTitleDetail = {},
                        onOpenReport = {},
                        onOpenBookshelf = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Default: DONE + IN_PROGRESS => 2 records (+1), TalkBack reads "2026년 12월 10일 목요일, 기록 2건"
        composeRule.onNodeWithContentDescription("2026년 12월 10일 목요일, 기록 2건").assertIsDisplayed()
        composeRule.onNodeWithText("+1", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("아껴둔 이야기 포함").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_day_panel").performScrollTo()
        composeRule.onNodeWithText("Seoul Midnight").assertExists()
        composeRule.onNodeWithText("Paper Notes").assertExists()
        assertEquals(0, composeRule.onAllNodesWithText("Future Orbit").fetchSemanticsNodes().size)

        // Toggle "아껴둔 이야기 포함" ON => 3 records (+2), TalkBack reads "기록 3건"
        composeRule.onNodeWithTag("calendar_include_wishlist").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("2026년 12월 10일 목요일, 기록 3건").assertIsDisplayed()
        composeRule.onNodeWithText("+2", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("calendar_day_panel").performScrollTo()
        composeRule.onNodeWithText("Future Orbit").assertExists()

        // Switch locale to English and verify exact Planning copy ("Include saved for later", "3 records")
        composeRule.runOnIdle { locale = "en" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_single_pane")
            .performScrollToNode(hasTestTag("calendar_include_wishlist"))
        composeRule.onNodeWithText("Include saved for later").assertExists()
        composeRule.onNodeWithTag("calendar_single_pane")
            .performScrollToNode(hasTestTag("monthly_calendar_card"))
        composeRule.onNodeWithContentDescription("Thursday, December 10, 2026, 3 records").assertExists()
    }

    @Test
    @Config(qualifiers = "w840dp-h1000dp-xhdpi")
    fun responsiveBreakpointSwitchesAt700dpAndPreservesStateAcrossResizeAndDetailReturn() {
        val logWithCover = makeLog(
            id = "log-cover",
            titleId = "title-cover",
            titleName = "Hidden Cover Title",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2026-12-12T12:00:00+09:00",
            posterUrl = "local-test-cover://ignored"
        )
        val logNoCover = makeLog(
            id = "log-nocover",
            titleId = "title-nocover",
            titleName = "Fallback Title",
            type = TitleType.BOOK,
            status = LogStatus.DONE,
            watchedAt = "2026-12-13T12:00:00+09:00",
            posterUrl = null
        )
        val logs = listOf(logWithCover, logNoCover)
        runBlocking { seedLocalLogs(*logs.toTypedArray()) }

        monthHandler = {
            val (fromMs, toMs) = TimelineCalendarHelper.calendarMonthBoundsMillis("2026-12", ZoneId.of("Asia/Seoul"))
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    CalendarMonthPageResponse(
                        items = logs,
                        from = Instant.ofEpochMilli(fromMs).toString(),
                        to = Instant.ofEpochMilli(toMs).toString(),
                        asOf = "2026-12-21T06:00:00Z",
                        complete = true,
                        nextCursor = null
                    )
                )
            )
        }

        val vm = OttlineMainViewModel(SavedStateHandle())
        vm.updateTimelineFilter {
            it.copy(
                viewMode = "CALENDAR",
                calendarMonth = "2026-12",
                selectedCalendarDay = "2026-12-13",
                includeWishlist = true
            )
        }

        var viewportWidthDp by mutableIntStateOf(699)
        var showingDetailTitleId by mutableStateOf<String?>(null)

        composeRule.setContent {
            val filter by vm.timelineFilter.collectAsState()
            val navCtx by vm.titleDetailNavContext.collectAsState()
            CompositionLocalProvider(
                LocalAppLocale provides "ko",
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(viewportWidthDp)
            ) {
                OttlineTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(viewportWidthDp.dp).fillMaxHeight()) {
                        if (showingDetailTitleId != null) {
                            TitleDetailScreen(
                                titleId = showingDetailTitleId!!,
                                allLogs = logs,
                                prefsSnapshot = prefs.current,
                                repository = repository,
                                onBack = { showingDetailTitleId = null },
                                onOpenQuickRecord = {},
                                onNavigateToTitle = {},
                                onReportContent = {},
                                returnToCalendar = navCtx?.titleId == showingDetailTitleId && navCtx?.fromCalendar == true
                            )
                        } else {
                            TimelineScreen(
                                allLogs = logs,
                                classifications = emptyList(),
                                prefsSnapshot = prefs.current,
                                repository = repository,
                                filterState = filter,
                                onUpdateFilter = { vm.updateTimelineFilter(it) },
                                onOpenQuickRecord = {},
                                onOpenTitleDetail = { id ->
                                    vm.setTitleDetailNavContext(TitleDetailNavContext(id, fromCalendar = false))
                                    showingDetailTitleId = id
                                },
                                onOpenCalendarTitleDetail = { id ->
                                    vm.setTitleDetailNavContext(TitleDetailNavContext(id, fromCalendar = true))
                                    showingDetailTitleId = id
                                },
                                onOpenReport = {},
                                onOpenBookshelf = {}
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        // At 699dp: single-pane layout; coverless cell renders fallback title inside cell
        composeRule.onNodeWithTag("calendar_single_pane").assertExists()
        composeRule.onNode(
            hasText("Fallback Title") and hasAnyAncestor(hasTestTag("calendar_day_2026-12-13")),
            useUnmergedTree = true
        ).assertExists()

        // Expand to 700dp (tablet / unfolded foldable): switches to two-pane side-by-side preserving month, day, wishlist
        composeRule.runOnIdle { viewportWidthDp = 700 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_two_pane").assertExists()
        val leftBounds = composeRule.onNodeWithTag("calendar_left_pane").getUnclippedBoundsInRoot()
        val rightBounds = composeRule.onNodeWithTag("calendar_right_pane").getUnclippedBoundsInRoot()
        assertTrue("Expected calendar left pane (${leftBounds.right}) left of day panel (${rightBounds.left})", leftBounds.right <= rightBounds.left + 1.dp)
        composeRule.onNodeWithTag("calendar_day_2026-12-13").assertIsSelected()

        // Open detail from calendar day panel -> verify "달력으로 돌아가기" back bar, then return and verify preserved state
        composeRule.onNodeWithTag("calendar_right_pane")
            .performScrollToNode(hasTestTag("calendar_record_log-nocover"))
        composeRule.onNodeWithTag("calendar_record_log-nocover").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("달력으로 돌아가기").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("CALENDAR", vm.timelineFilter.value.viewMode)
        assertEquals("2026-12", vm.timelineFilter.value.calendarMonth)
        assertEquals("2026-12-13", vm.timelineFilter.value.selectedCalendarDay)
        assertTrue(vm.timelineFilter.value.includeWishlist)
        composeRule.onNodeWithTag("calendar_day_2026-12-13").assertIsSelected()
    }

    @Test
    fun timezoneMonthBoundariesSeoulVsLosAngelesAndCrossMonthDateEdit() {
        val boundaryLog = makeLog(
            id = "log-boundary",
            titleId = "title-boundary",
            titleName = "Boundary Film",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2026-11-30T15:00:00Z"
        )

        // Seoul (KST +09:00): 2026-11-30 15:00 UTC == 2026-12-01 00:00 KST
        val seoulZone = ZoneId.of("Asia/Seoul")
        assertEquals("2026-12-01", RecordDate.recordDateInput(boundaryLog.watchedAt, seoulZone))
        val (seoulNovFrom, seoulNovTo) = TimelineCalendarHelper.calendarMonthBoundsMillis("2026-11", seoulZone)
        assertEquals(Instant.parse("2026-10-31T15:00:00Z").toEpochMilli(), seoulNovFrom)
        assertEquals(Instant.parse("2026-11-30T15:00:00Z").toEpochMilli(), seoulNovTo)
        assertTrue(TimelineCalendarHelper.groupCalendarRecords(listOf(boundaryLog), "2026-11", seoulZone).isEmpty())
        assertEquals(1, TimelineCalendarHelper.groupCalendarRecords(listOf(boundaryLog), "2026-12", seoulZone)["2026-12-01"]?.size)

        // Los Angeles (PST/PDT with DST end in Nov): 2026-11-30 15:00 UTC == 2026-11-30 07:00 PST
        val laZone = ZoneId.of("America/Los_Angeles")
        assertEquals("2026-11-30", RecordDate.recordDateInput(boundaryLog.watchedAt, laZone))
        val (laNovFrom, laNovTo) = TimelineCalendarHelper.calendarMonthBoundsMillis("2026-11", laZone)
        assertEquals(Instant.parse("2026-11-01T07:00:00Z").toEpochMilli(), laNovFrom)
        assertEquals(Instant.parse("2026-12-01T08:00:00Z").toEpochMilli(), laNovTo)
        assertEquals(1, TimelineCalendarHelper.groupCalendarRecords(listOf(boundaryLog), "2026-11", laZone)["2026-11-30"]?.size)
        assertTrue(TimelineCalendarHelper.groupCalendarRecords(listOf(boundaryLog), "2026-12", laZone).isEmpty())

        // Cross-month edit (11/30 -> 12/01) preserves log ID, history, and outbox while moving date cleanly
        runBlocking {
            setNetworkOnline(false)
            val saved = repository.saveLogForTitle(
                rawTitle = boundaryLog.title,
                draft = LogDraft(
                    status = LogStatus.DONE,
                    watchedAt = RecordDate.resolveWatchedAt("2026-11-30", zone = seoulZone)
                ),
                awaitSync = false
            )
            val edited = repository.saveLogForTitle(
                rawTitle = saved.title,
                draft = LogDraft(
                    status = LogStatus.DONE,
                    watchedAt = RecordDate.resolveWatchedAt("2026-12-01", previousIso = saved.watchedAt, zone = seoulZone)
                ),
                awaitSync = false,
                existingLogId = saved.id
            )
            assertEquals(saved.id, edited.id)
            assertTrue(db.outboxDao().getAll().any { it.targetLogId == saved.id })
            assertEquals(2, db.watchLogHistoryDao().getAllByLogId(saved.id).size)

            val novOffline = repository.calendar.loadMonth("2026-11", CalendarMedia.ALL, false)
            val decOffline = repository.calendar.loadMonth("2026-12", CalendarMedia.ALL, false)
            assertEquals(CalendarLoadState.OFFLINE, novOffline.state)
            assertTrue(novOffline.records.none { it.id == saved.id })
            assertTrue(decOffline.records.any { it.id == saved.id })
        }
    }

    @Test
    fun pagination51ItemsAnd409CursorStaleRestartAndPartialVsEmptyDistinction() = runBlocking {
        val seoulZone = ZoneId.of("Asia/Seoul")
        val (fromMs, toMs) = TimelineCalendarHelper.calendarMonthBoundsMillis("2026-12", seoulZone)
        val fromIso = Instant.ofEpochMilli(fromMs).toString()
        val toIso = Instant.ofEpochMilli(toMs).toString()

        val logs51 = (1..51).map { i ->
            val day = "%02d".format(((i - 1) % 28) + 1)
            makeLog(
                id = "log-p-$i",
                titleId = "title-p-$i",
                titleName = "Film $i",
                type = TitleType.MOVIE,
                status = LogStatus.DONE,
                watchedAt = "2026-12-${day}T12:00:00+09:00"
            )
        }

        // 1) 50 -> 51 pagination + 409 cursor_stale on first page-2 attempt -> automatic restart from page 1
        val page2Calls = AtomicInteger(0)
        monthHandler = { req ->
            val cursor = req.requestUrl?.queryParameter("cursor")
            if (cursor == null) {
                MockResponse().setResponseCode(200).setBody(
                    json.encodeToString(
                        CalendarMonthPageResponse(
                            items = logs51.take(50),
                            from = fromIso,
                            to = toIso,
                            asOf = if (page2Calls.get() == 0) "2026-12-21T06:00:00Z" else "2026-12-21T06:01:00Z",
                            complete = false,
                            nextCursor = "cursor-page-2"
                        )
                    )
                )
            } else if (page2Calls.getAndIncrement() == 0) {
                MockResponse().setResponseCode(409).setBody("""{"error":"cursor_stale"}""")
            } else {
                MockResponse().setResponseCode(200).setBody(
                    json.encodeToString(
                        CalendarMonthPageResponse(
                            items = logs51.drop(50),
                            from = fromIso,
                            to = toIso,
                            asOf = "2026-12-21T06:01:00Z",
                            complete = true,
                            nextCursor = null
                        )
                    )
                )
            }
        }

        val result51 = repository.calendar.loadMonth("2026-12", CalendarMedia.ALL, false)
        assertEquals(CalendarLoadState.COMPLETE, result51.state)
        assertEquals(51, result51.records.size)
        assertEquals(2, page2Calls.get())

        // 2) Mid-pagination 500 error -> PARTIAL (never falsely COMPLETE / emptyMonth)
        monthHandler = { req ->
            val cursor = req.requestUrl?.queryParameter("cursor")
            if (cursor == null) {
                MockResponse().setResponseCode(200).setBody(
                    json.encodeToString(
                        CalendarMonthPageResponse(
                            items = emptyList(),
                            from = fromIso,
                            to = toIso,
                            asOf = "2026-12-21T06:02:00Z",
                            complete = false,
                            nextCursor = "cursor-fail"
                        )
                    )
                )
            } else {
                MockResponse().setResponseCode(500).setBody("""{"error":"boom"}""")
            }
        }
        val partial = repository.calendar.loadMonth("2026-12", CalendarMedia.ALL, false)
        assertEquals(CalendarLoadState.PARTIAL, partial.state)

        // 3) Confirmed empty month (complete=true, nextCursor=null, 0 items)
        val (janFrom, janTo) = TimelineCalendarHelper.calendarMonthBoundsMillis("2026-01", seoulZone)
        monthHandler = {
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    CalendarMonthPageResponse(
                        items = emptyList(),
                        from = Instant.ofEpochMilli(janFrom).toString(),
                        to = Instant.ofEpochMilli(janTo).toString(),
                        asOf = "2026-12-21T06:03:00Z",
                        complete = true,
                        nextCursor = null
                    )
                )
            )
        }
        val emptyJan = repository.calendar.loadMonth("2026-01", CalendarMedia.ALL, false)
        assertEquals(CalendarLoadState.COMPLETE, emptyJan.state)
        assertTrue(emptyJan.records.isEmpty())

        // 4) Stale response from previous account is discarded if account switches mid-flight
        val startedLatch = CountDownLatch(1)
        val releaseLatch = CountDownLatch(1)
        val foreignLog = makeLog(
            id = "log-foreign-account",
            titleId = "title-foreign",
            titleName = "Previous Account Movie",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2026-01-15T12:00:00+09:00"
        )
        monthHandler = {
            startedLatch.countDown()
            releaseLatch.await(5, TimeUnit.SECONDS)
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    CalendarMonthPageResponse(
                        items = listOf(foreignLog),
                        from = Instant.ofEpochMilli(janFrom).toString(),
                        to = Instant.ofEpochMilli(janTo).toString(),
                        asOf = "2026-12-21T06:04:00Z",
                        complete = true,
                        nextCursor = null
                    )
                )
            )
        }
        val inFlight = async(Dispatchers.IO) { repository.calendar.loadMonth("2026-01", CalendarMedia.ALL, false) }
        assertTrue(startedLatch.await(5, TimeUnit.SECONDS))
        prefs.saveAuth("user-calendar-2", "device-calendar-2", "PAIR-NEW")
        releaseLatch.countDown()
        val staleResult = inFlight.await()
        assertTrue(staleResult.records.none { it.id == foreignLog.id })
        assertNull(db.watchLogDao().getById(foreignLog.id))
    }

    @Test
    fun recallWindowsWeeklyAccountScopedDismissalAndOfflineOutboxSuppression() {
        val evalId = "11111111-1111-4111-8111-111111111111"
        val recallLog = makeLog(
            id = "log-recall-1",
            titleId = "title-recall-1",
            titleName = "Winter Letter",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2025-12-21T12:00:00+09:00",
            updatedAt = "2025-12-21T12:00:00+09:00",
            note = "Warm winter night",
            place = Place.HOME,
            occasion = Occasion.ALONE
        )

        var activeWindow = "year"
        var activeWeekStart = "2026-12-21"
        recallHandler = {
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    RecallEvaluationResponse(
                        eligibility = "eligible",
                        evaluationId = evalId,
                        policyVersion = "v1",
                        evaluatedAt = "2026-12-21T06:00:00Z",
                        localDate = "2026-12-21",
                        weekStart = activeWeekStart,
                        candidate = RecallCandidateDto(window = activeWindow, record = recallLog)
                    )
                )
            )
        }

        // Verify all 3 window labels in KO & EN
        assertEquals("1년 전 이맘때", TimelineCalendarHelper.recallWindowLabel("year", "ko"))
        assertEquals("반년 전 이맘때", TimelineCalendarHelper.recallWindowLabel("six_months", "ko"))
        assertEquals("한 달 전 이맘때", TimelineCalendarHelper.recallWindowLabel("month", "ko"))
        assertEquals("Around a year ago", TimelineCalendarHelper.recallWindowLabel("year", "en"))
        assertEquals("Around six months ago", TimelineCalendarHelper.recallWindowLabel("six_months", "en"))
        assertEquals("Around a month ago", TimelineCalendarHelper.recallWindowLabel("month", "en"))

        // Offline -> recall hidden (unknown)
        setNetworkOnline(false)
        runBlocking {
            assertNull(repository.calendar.loadRecall(revision = 0L))
        }
        setNetworkOnline(true)

        // Pending outbox -> recall hidden (unknown)
        runBlocking {
            db.outboxDao().upsert(
                OutboxEntity(
                    id = "outbox-1",
                    type = "update_log",
                    targetLogId = "some-other-log",
                    logChangeJson = "{}",
                    createdAt = "2026-12-21T06:00:00Z"
                )
            )
            assertNull(repository.calendar.loadRecall(revision = 1L))
            db.outboxDao().clearAll()
        }

        // Online + clean outbox -> eligible recall shown in UI with exact KO/EN copy and dismiss button
        var locale by mutableStateOf("ko")
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLocale provides locale,
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(412)
            ) {
                OttlineTheme(themeMode = ThemeMode.LIGHT) {
                    TimelineScreen(
                        allLogs = listOf(recallLog),
                        classifications = emptyList(),
                        prefsSnapshot = prefs.current.copy(locale = locale),
                        repository = repository,
                        filterState = TimelineFilterState(viewMode = "LIST"),
                        onUpdateFilter = {},
                        onOpenQuickRecord = {},
                        onOpenTitleDetail = {},
                        onOpenReport = {},
                        onOpenBookshelf = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("다시 꺼내 보는 기억").assertIsDisplayed()
        composeRule.onNodeWithText("1년 전 이맘때").assertIsDisplayed()
        composeRule.onAllNodes(
            hasText("Winter Letter") and hasAnyAncestor(hasTestTag("timeline_recall_card")),
            useUnmergedTree = true
        )[0].assertIsDisplayed()

        // Switch to English copy check
        composeRule.runOnIdle { locale = "en" }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("A memory from your timeline").assertIsDisplayed()
        composeRule.onNodeWithText("Around a year ago").assertIsDisplayed()

        // Dismiss -> hidden immediately and stays suppressed for same account + weekStart
        composeRule.onNodeWithContentDescription("Dismiss memory card").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("A memory from your timeline").fetchSemanticsNodes().size)

        runBlocking {
            assertNull(repository.calendar.loadRecall(revision = 2L))
            // New weekStart -> shown again
            activeWeekStart = "2026-12-28"
            activeWindow = "six_months"
            repository.calendar.invalidateCheckedMonths()
            val nextWeekRecall = repository.calendar.loadRecall(revision = 3L)
            assertNotNull(nextWeekRecall)
            assertEquals("six_months", nextWeekRecall?.window)

            // Different userId -> not suppressed by account 1's dismissal
            activeWeekStart = "2026-12-21"
            prefs.saveAuth("user-calendar-other", "device-calendar-other", "PAIR-OTHER")
            repository.calendar.invalidateCheckedMonths()
            assertNotNull(repository.calendar.loadRecall(revision = 4L))
        }
    }

    @Test
    fun nativeCalendarAnalyticsProductionGateRetryIdempotencyAndCrossAccountGuard() = runBlocking {
        // 1) Default production gate (CALENDAR_NATIVE_ANALYTICS_ENABLED == false):
        //    calendar/recall events and dedupe keys are NOT persisted while disabled,
        //    while general "twa" events, outbox rows, and recall dismissals remain intact.
        assertFalse(BuildConfig.CALENDAR_NATIVE_ANALYTICS_ENABLED)
        assertFalse(repository.calendar.remoteAnalyticsEnabled)
        val disabledEvalId = "44444444-4444-4444-8444-444444444444"
        val disabledRecallLog = makeLog(
            id = "log-disabled-recall",
            titleId = "title-disabled-recall",
            titleName = "Disabled Period Film",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2025-12-21T12:00:00+09:00",
            updatedAt = "2025-12-21T12:00:00+09:00"
        )
        recallHandler = {
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    RecallEvaluationResponse(
                        eligibility = "eligible",
                        evaluationId = disabledEvalId,
                        policyVersion = "v1",
                        evaluatedAt = "2026-12-21T06:00:00Z",
                        localDate = "2026-12-21",
                        weekStart = "2026-12-21",
                        candidate = RecallCandidateDto(window = "year", record = disabledRecallLog)
                    )
                )
            )
        }
        repository.calendar.trackCalendarOpen()
        repository.calendar.trackMonthChange()
        repository.calendar.trackDaySelect()
        assertNotNull(repository.calendar.loadRecall(revision = 0L))
        repository.calendar.trackRecallImpression(disabledEvalId)
        repository.calendar.trackRecallDetailOpened(disabledEvalId)
        repository.calendar.flushCalendarEventsNow()
        assertEquals(0, analyticsCalls.size)
        assertTrue(repository.calendar.pendingQueuedEventsForTest().isEmpty())
        assertTrue(repository.calendar.persistedSeenKeysForTest().isEmpty())

        // Record a recall dismissal and a Room outbox row that must survive restart
        repository.calendar.dismissRecall("user-calendar-1", "2026-12-21", "log-dismissed-keep")
        db.outboxDao().upsert(
            OutboxEntity(
                id = "outbox-keep-1",
                type = "update_log",
                targetLogId = "log-keep-1",
                logChangeJson = "{}",
                createdAt = "2026-12-21T06:00:00Z"
            )
        )

        repository.trackEvent("bookshelf_open")
        repository.awaitAnalyticsIdleForTest()
        assertEquals(1, analyticsCalls.size)
        val generalPayload = json.parseToJsonElement(analyticsCalls[0].body).jsonObject
        assertEquals("twa", generalPayload["platform"]?.jsonPrimitive?.content)

        // 2) Simulate app restart with remoteAnalyticsEnabled = true WITHOUT clearing storage:
        //    0 events from disabled period flush, dismissal/outbox remain preserved,
        //    and new actions (including same evaluationId!) send exactly once.
        analyticsCalls.clear()
        val restartedCoordinator = TimelineCalendarCoordinator(
            appContext = context,
            db = db,
            prefs = prefs,
            api = api,
            repoScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO),
            sessionId = "session-restarted-1",
            isNetworkOnline = { repository.isNetworkOnline() },
            isAccountProtected = { prefs.current.authRevokedReconnectPending },
            upsertLogsFromServerPage = { repository.upsertLogsFromServerPage(it) },
            zoneProvider = { ZoneId.of("Asia/Seoul") },
            nowProvider = { Instant.parse("2026-12-21T06:00:00Z") },
            initialRemoteAnalyticsEnabled = true
        )
        restartedCoordinator.flushCalendarEventsNow()
        assertEquals(0, analyticsCalls.size)
        assertTrue(restartedCoordinator.isRecallDismissed("user-calendar-1", "2026-12-21", "log-dismissed-keep"))
        assertEquals(1, db.outboxDao().getAll().size)

        restartedCoordinator.trackMonthChange()
        restartedCoordinator.trackRecallImpression(disabledEvalId)
        restartedCoordinator.flushCalendarEventsNow()
        val postEnableNames = analyticsCalls.map {
            json.parseToJsonElement(it.body).jsonObject["eventName"]?.jsonPrimitive?.content
        }
        assertEquals(1, postEnableNames.count { it == TimelineCalendarCoordinator.EVENT_CALENDAR_MONTH_CHANGE })
        assertEquals(1, postEnableNames.count { it == TimelineCalendarCoordinator.EVENT_RECALL_IMPRESSION })

        db.outboxDao().clearAll()

        // 3) Isolated verification (remoteAnalyticsEnabled = true):
        //    verifies X-Client-Platform=android_native, body platform=android_native,
        //    500 retry reusing the exact same eventId & occurredAt, strict property allowlist,
        //    recall_eligibility -> recall_impression -> recall_detail_open evaluationId link,
        //    400 drop without infinite loop, and cross-account offline attribution guard!
        analyticsCalls.clear()
        repository.calendar.remoteAnalyticsEnabled = true

        val attemptCounter = AtomicInteger(0)
        analyticsHandler = { _, body ->
            val obj = json.parseToJsonElement(body).jsonObject
            val eventId = obj["eventId"]?.jsonPrimitive?.content.orEmpty()
            val eventName = obj["eventName"]?.jsonPrimitive?.content.orEmpty()
            if (eventName == TimelineCalendarCoordinator.EVENT_CALENDAR_OPEN && attemptCounter.getAndIncrement() == 0) {
                MockResponse().setResponseCode(500).setBody("""{"error":"temporary"}""")
            } else if (eventName == TimelineCalendarCoordinator.EVENT_CALENDAR_MONTH_CHANGE) {
                MockResponse().setResponseCode(400)
                    .setBody("""{"error":"BAD_REQUEST","message":"Invalid calendar analytics event"}""")
            } else {
                MockResponse().setResponseCode(200)
                    .setBody("""{"eventId":"$eventId","accepted":true,"occurredAt":"2026-12-21T06:00:00Z"}""")
            }
        }

        // First flush fails with 500 on calendar_open -> kept in persistent queue
        setNetworkOnline(false)
        repository.calendar.trackCalendarOpen() // queues entry_impression + calendar_open
        val queuedBeforeRetry = repository.calendar.pendingQueuedEventsForTest()
        val originalOpenEvent = queuedBeforeRetry.first { it.eventName == TimelineCalendarCoordinator.EVENT_CALENDAR_OPEN }
        setNetworkOnline(true)
        repository.calendar.flushCalendarEventsNow()

        // Retry succeeds with exact same eventId & occurredAt
        repository.calendar.flushCalendarEventsNow()
        val openCalls = analyticsCalls.filter {
            json.parseToJsonElement(it.body).jsonObject["eventName"]?.jsonPrimitive?.content ==
                TimelineCalendarCoordinator.EVENT_CALENDAR_OPEN
        }
        assertEquals(2, openCalls.size)
        for (call in openCalls) {
            assertEquals("android_native", call.headers["x-client-platform"])
            assertEquals("user-calendar-1", call.headers["x-user-id"])
            val payload = json.parseToJsonElement(call.body).jsonObject
            assertEquals("android_native", payload["platform"]?.jsonPrimitive?.content)
            assertEquals(originalOpenEvent.eventId, payload["eventId"]?.jsonPrimitive?.content)
            assertEquals(originalOpenEvent.occurredAt, payload["occurredAt"]?.jsonPrimitive?.content)
            assertTrue(payload["properties"]?.jsonObject?.isEmpty() == true)
        }

        // 400 response drops malformed event without looping
        repository.calendar.trackMonthChange()
        repository.calendar.flushCalendarEventsNow()
        assertTrue(repository.calendar.pendingQueuedEventsForTest().none {
            it.eventName == TimelineCalendarCoordinator.EVENT_CALENDAR_MONTH_CHANGE
        })

        // Recall eligibility -> impression -> detail_open linked by lowercase UUID evaluationId
        val evalId = "22222222-2222-4222-8222-222222222222"
        val recallLog = makeLog(
            id = "log-recall-track",
            titleId = "title-recall-track",
            titleName = "Memory Track",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2025-12-21T12:00:00+09:00",
            updatedAt = "2025-12-21T12:00:00+09:00"
        )
        recallHandler = {
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    RecallEvaluationResponse(
                        eligibility = "eligible",
                        evaluationId = evalId,
                        policyVersion = "v1",
                        evaluatedAt = "2026-12-21T06:00:00Z",
                        localDate = "2026-12-21",
                        weekStart = "2026-12-21",
                        candidate = RecallCandidateDto(window = "year", record = recallLog)
                    )
                )
            )
        }
        analyticsCalls.clear()
        val recall = repository.calendar.loadRecall(revision = 10L)
        assertNotNull(recall)
        repository.calendar.trackRecallImpression(evalId)
        repository.calendar.trackRecallDetailOpened(evalId)
        repository.calendar.flushCalendarEventsNow()

        val recallEvents = analyticsCalls.map { json.parseToJsonElement(it.body).jsonObject }
        val eligEvent = recallEvents.first { it["eventName"]?.jsonPrimitive?.content == "recall_eligibility" }
        val impEvent = recallEvents.first { it["eventName"]?.jsonPrimitive?.content == "recall_impression" }
        val detailEvent = recallEvents.first { it["eventName"]?.jsonPrimitive?.content == "recall_detail_open" }

        assertEquals(evalId, eligEvent["properties"]?.jsonObject?.get("evaluationId")?.jsonPrimitive?.content)
        assertEquals("v1", eligEvent["properties"]?.jsonObject?.get("policyVersion")?.jsonPrimitive?.content)
        assertEquals("eligible", eligEvent["properties"]?.jsonObject?.get("eligibility")?.jsonPrimitive?.content)
        assertEquals("server", eligEvent["properties"]?.jsonObject?.get("source")?.jsonPrimitive?.content)
        assertEquals(true, eligEvent["properties"]?.jsonObject?.get("complete")?.jsonPrimitive?.booleanOrNull)
        assertEquals(setOf("evaluationId", "policyVersion", "eligibility", "source", "complete"), eligEvent["properties"]?.jsonObject?.keys)
        assertEquals(setOf("evaluationId", "policyVersion"), impEvent["properties"]?.jsonObject?.keys)
        assertEquals(setOf("evaluationId", "policyVersion"), detailEvent["properties"]?.jsonObject?.keys)

        // Cross-account offline guard: event created while Account A is active offline MUST NOT be sent under Account B!
        analyticsCalls.clear()
        setNetworkOnline(false)
        repository.calendar.trackDaySelect()
        assertTrue(repository.calendar.pendingQueuedEventsForTest().any {
            it.eventName == TimelineCalendarCoordinator.EVENT_CALENDAR_DAY_SELECT && it.ownerUserId == "user-calendar-1"
        })
        // Switch active account to Account B and come online
        prefs.saveAuth("user-calendar-B", "device-calendar-B", "PAIR-B")
        setNetworkOnline(true)
        repository.calendar.flushCalendarEventsNow()
        assertEquals(0, analyticsCalls.size)
    }

    @Test
    fun calendarStatusBannersTalkBackControlsAndRecallDetailOpenFlow() {
        val evalId = "33333333-3333-4333-8333-333333333333"
        val recallLog = makeLog(
            id = "log-recall-flow",
            titleId = "title-recall-flow",
            titleName = "Autumn Train",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2025-12-21T12:00:00+09:00",
            updatedAt = "2025-12-21T12:00:00+09:00"
        )
        runBlocking { seedLocalLogs(recallLog) }

        // Confirmed empty month in 2026-12 + eligible recall from 2025-12-21
        monthHandler = { req ->
            val month = req.requestUrl?.queryParameter("month") ?: "2026-12"
            val (fromMs, toMs) = TimelineCalendarHelper.calendarMonthBoundsMillis(month, ZoneId.of("Asia/Seoul"))
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    CalendarMonthPageResponse(
                        items = emptyList(),
                        from = Instant.ofEpochMilli(fromMs).toString(),
                        to = Instant.ofEpochMilli(toMs).toString(),
                        asOf = "2026-12-21T06:00:00Z",
                        complete = true,
                        nextCursor = null
                    )
                )
            )
        }
        recallHandler = {
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    RecallEvaluationResponse(
                        eligibility = "eligible",
                        evaluationId = evalId,
                        policyVersion = "v1",
                        evaluatedAt = "2026-12-21T06:00:00Z",
                        localDate = "2026-12-21",
                        weekStart = "2026-12-21",
                        candidate = RecallCandidateDto(window = "month", record = recallLog)
                    )
                )
            )
        }
        repository.calendar.remoteAnalyticsEnabled = true

        val vm = OttlineMainViewModel(SavedStateHandle())
        vm.updateTimelineFilter {
            it.copy(
                viewMode = "CALENDAR",
                calendarMonth = "2026-12",
                selectedCalendarDay = "2026-12-21"
            )
        }
        var activeDetailTitleId by mutableStateOf<String?>(null)
        var locale by mutableStateOf("ko")

        composeRule.setContent {
            val filter by vm.timelineFilter.collectAsState()
            val navCtx by vm.titleDetailNavContext.collectAsState()
            CompositionLocalProvider(
                LocalAppLocale provides locale,
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(412)
            ) {
                OttlineTheme(themeMode = ThemeMode.LIGHT) {
                    if (activeDetailTitleId != null) {
                        val tid = activeDetailTitleId!!
                        TitleDetailScreen(
                            titleId = tid,
                            allLogs = listOf(recallLog),
                            prefsSnapshot = prefs.current.copy(locale = locale),
                            repository = repository,
                            onBack = { activeDetailTitleId = null },
                            onOpenQuickRecord = {},
                            onNavigateToTitle = {},
                            onReportContent = {},
                            returnToCalendar = navCtx?.titleId == tid && navCtx?.fromCalendar == true,
                            onLoadedActiveLogId = { loadedId ->
                                vm.consumeRecallDetailContext(tid, loadedId, prefs.current.userId)?.let { id ->
                                    repository.calendar.trackRecallDetailOpened(id)
                                }
                            }
                        )
                    } else {
                        TimelineScreen(
                            allLogs = listOf(recallLog),
                            classifications = emptyList(),
                            prefsSnapshot = prefs.current.copy(locale = locale),
                            repository = repository,
                            filterState = filter,
                            onUpdateFilter = { vm.updateTimelineFilter(it) },
                            onOpenQuickRecord = {},
                            onOpenTitleDetail = {},
                            onOpenCalendarTitleDetail = {},
                            onOpenRecallTitleDetail = { recall, fromCalendar ->
                                vm.setTitleDetailNavContext(
                                    TitleDetailNavContext(
                                        titleId = recall.record.title.id,
                                        fromCalendar = fromCalendar,
                                        recallLogId = recall.record.id,
                                        recallEvaluationId = recall.evaluationId,
                                        recallUserId = prefs.current.userId
                                    )
                                )
                                activeDetailTitleId = recall.record.title.id
                            },
                            onOpenReport = {},
                            onOpenBookshelf = {}
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        // TalkBack labels on month controls, day close, empty month, empty day, and recall card
        composeRule.onNodeWithContentDescription("이전 달").assertExists()
        composeRule.onNodeWithContentDescription("이달로 이동").assertExists()
        composeRule.onNodeWithContentDescription("다음 달").assertExists()
        composeRule.onNodeWithText("이달에 남겨둔 기록이 아직 없어요.").assertExists()
        composeRule.onNodeWithTag("calendar_single_pane")
            .performScrollToNode(hasTestTag("calendar_day_panel"))
        composeRule.onNodeWithContentDescription("날짜별 기록 닫기").assertExists()
        composeRule.onNodeWithText("이날에 남겨둔 기록이 아직 없어요.").assertExists()

        // Scroll to recall card, check "한 달 전 이맘때" & open detail -> verify "Back to calendar" in EN + recall_detail_open fired!
        composeRule.onNodeWithTag("calendar_single_pane")
            .performScrollToNode(hasTestTag("timeline_recall_card"))
        composeRule.onNodeWithText("한 달 전 이맘때").assertExists()
        composeRule.onNodeWithContentDescription("회상 카드 닫기").assertExists()
        composeRule.onNodeWithTag("timeline_recall_open").performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle { locale = "en" }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Back to calendar").assertIsDisplayed()

        runBlocking { repository.calendar.flushCalendarEventsNow() }
        val sentEventNames = analyticsCalls.map {
            json.parseToJsonElement(it.body).jsonObject["eventName"]?.jsonPrimitive?.content
        }
        assertTrue("Expected recall_eligibility in $sentEventNames", "recall_eligibility" in sentEventNames)
        assertTrue("Expected recall_impression in $sentEventNames", "recall_impression" in sentEventNames)
        assertTrue("Expected recall_detail_open in $sentEventNames", "recall_detail_open" in sentEventNames)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun shortLandscapeTwoPaneCalendarRemainsVisibleAndInteractive() {
        val logsNov = (1..8).map { i ->
            makeLog(
                id = "log-land-$i",
                titleId = "title-land-$i",
                titleName = "Landscape Horizon $i",
                type = TitleType.MOVIE,
                status = LogStatus.DONE,
                watchedAt = "2026-11-14T12:0${i}:00+09:00",
                posterUrl = null,
                note = "Memo line $i for long day panel scrolling verification."
            )
        }
        runBlocking { seedLocalLogs(*logsNov.toTypedArray()) }

        monthHandler = { req ->
            val month = req.requestUrl?.queryParameter("month") ?: "2026-11"
            val (fromMs, toMs) = TimelineCalendarHelper.calendarMonthBoundsMillis(month, ZoneId.of("Asia/Seoul"))
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    CalendarMonthPageResponse(
                        items = if (month == "2026-11") logsNov else emptyList(),
                        from = Instant.ofEpochMilli(fromMs).toString(),
                        to = Instant.ofEpochMilli(toMs).toString(),
                        asOf = "2026-12-21T07:00:00Z",
                        complete = true,
                        nextCursor = null
                    )
                )
            )
        }

        val vm = OttlineMainViewModel(SavedStateHandle())
        vm.updateTimelineFilter {
            it.copy(
                viewMode = "CALENDAR",
                calendarMonth = "2026-11",
                selectedCalendarDay = "2026-11-14",
                includeWishlist = true
            )
        }
        var viewportWidthDp by mutableIntStateOf(891)
        var showingDetailTitleId by mutableStateOf<String?>(null)

        composeRule.setContent {
            val filter by vm.timelineFilter.collectAsState()
            val navCtx by vm.titleDetailNavContext.collectAsState()
            CompositionLocalProvider(
                LocalAppLocale provides "ko",
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(viewportWidthDp)
            ) {
                OttlineTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(viewportWidthDp.dp).fillMaxHeight()) {
                        if (showingDetailTitleId != null) {
                            val tid = showingDetailTitleId!!
                            TitleDetailScreen(
                                titleId = tid,
                                allLogs = logsNov,
                                prefsSnapshot = prefs.current,
                                repository = repository,
                                onBack = { showingDetailTitleId = null },
                                onOpenQuickRecord = {},
                                onNavigateToTitle = {},
                                onReportContent = {},
                                returnToCalendar = navCtx?.titleId == tid && navCtx?.fromCalendar == true
                            )
                        } else {
                            TimelineScreen(
                                allLogs = logsNov,
                                classifications = emptyList(),
                                prefsSnapshot = prefs.current,
                                repository = repository,
                                filterState = filter,
                                onUpdateFilter = { vm.updateTimelineFilter(it) },
                                onOpenQuickRecord = {},
                                onOpenTitleDetail = {},
                                onOpenCalendarTitleDetail = { id ->
                                    vm.setTitleDetailNavContext(TitleDetailNavContext(id, fromCalendar = true))
                                    showingDetailTitleId = id
                                },
                                onOpenReport = {},
                                onOpenBookshelf = {}
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_two_pane").assertExists()
        val leftBounds = composeRule.onNodeWithTag("calendar_left_pane").getUnclippedBoundsInRoot()
        val rightBounds = composeRule.onNodeWithTag("calendar_right_pane").getUnclippedBoundsInRoot()
        assertTrue("Expected left pane (${leftBounds.right}) left of right pane (${rightBounds.left})", leftBounds.right <= rightBounds.left + 1.dp)

        val monthBounds = composeRule.onNodeWithTag("monthly_calendar_card").getUnclippedBoundsInRoot()
        val panelBounds = composeRule.onNodeWithTag("calendar_day_panel").getUnclippedBoundsInRoot()
        assertTrue("Expected monthly_calendar_card height >= 100.dp, got ${monthBounds.bottom - monthBounds.top}", (monthBounds.bottom - monthBounds.top) >= 100.dp)
        assertTrue("Expected calendar_day_panel height >= 100.dp, got ${panelBounds.bottom - panelBounds.top}", (panelBounds.bottom - panelBounds.top) >= 100.dp)

        // Scroll to the bottom record (8th item), open detail, return via "달력으로 돌아가기"
        composeRule.onNodeWithTag("calendar_record_log-land-1").performScrollTo()
        composeRule.waitForIdle()
        assertTrue("Expected compactLandscapeScrollOffset > 0 after scrolling", vm.timelineFilter.value.compactLandscapeScrollOffset > 0)
        composeRule.onNodeWithTag("calendar_record_log-land-1").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("달력으로 돌아가기").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_record_log-land-1").assertIsDisplayed()

        // Rotate Landscape (891dp) -> Portrait (411dp) -> Landscape (891dp) and verify same bottom record still visible without scrolling
        composeRule.runOnIdle { viewportWidthDp = 411 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_single_pane").assertExists()
        composeRule.runOnIdle { viewportWidthDp = 891 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_two_pane").assertExists()
        composeRule.onNodeWithTag("calendar_record_log-land-1").assertIsDisplayed()
        assertEquals("CALENDAR", vm.timelineFilter.value.viewMode)
        assertEquals("2026-11", vm.timelineFilter.value.calendarMonth)
        assertEquals("2026-11-14", vm.timelineFilter.value.selectedCalendarDay)
        assertTrue(vm.timelineFilter.value.includeWishlist)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun offScreenRecallAndEntryImpressionOnlyFireWhenVisibleIn891x411dp() {
        val evalId = "55555555-5555-4555-8555-555555555555"
        val recallLog = makeLog(
            id = "log-recall-vis",
            titleId = "title-recall-vis",
            titleName = "Visible Memory",
            type = TitleType.MOVIE,
            status = LogStatus.DONE,
            watchedAt = "2025-12-21T12:00:00+09:00",
            updatedAt = "2025-12-21T12:00:00+09:00",
            note = "Remembered only when scrolled into view"
        )
        runBlocking { seedLocalLogs(recallLog) }
        recallHandler = {
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    RecallEvaluationResponse(
                        eligibility = "eligible",
                        evaluationId = evalId,
                        policyVersion = "v1",
                        evaluatedAt = "2026-12-21T06:00:00Z",
                        localDate = "2026-12-21",
                        weekStart = "2026-12-21",
                        candidate = RecallCandidateDto(window = "year", record = recallLog)
                    )
                )
            )
        }
        repository.calendar.remoteAnalyticsEnabled = true

        val vm = OttlineMainViewModel(SavedStateHandle())
        vm.updateTimelineFilter {
            it.copy(viewMode = "CALENDAR", calendarMonth = "2026-12")
        }
        var viewportWidthDp by mutableIntStateOf(891)
        var activeDetailTitleId by mutableStateOf<String?>(null)

        composeRule.setContent {
            val filter by vm.timelineFilter.collectAsState()
            val navCtx by vm.titleDetailNavContext.collectAsState()
            CompositionLocalProvider(
                LocalAppLocale provides "ko",
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(viewportWidthDp)
            ) {
                OttlineTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(viewportWidthDp.dp).fillMaxHeight()) {
                        if (activeDetailTitleId != null) {
                            val tid = activeDetailTitleId!!
                            TitleDetailScreen(
                                titleId = tid,
                                allLogs = listOf(recallLog),
                                prefsSnapshot = prefs.current,
                                repository = repository,
                                onBack = { activeDetailTitleId = null },
                                onOpenQuickRecord = {},
                                onNavigateToTitle = {},
                                onReportContent = {},
                                returnToCalendar = navCtx?.titleId == tid && navCtx?.fromCalendar == true,
                                onLoadedActiveLogId = { loadedId ->
                                    vm.consumeRecallDetailContext(tid, loadedId, prefs.current.userId)?.let { id ->
                                        repository.calendar.trackRecallDetailOpened(id)
                                    }
                                }
                            )
                        } else {
                            TimelineScreen(
                                allLogs = listOf(recallLog),
                                classifications = emptyList(),
                                prefsSnapshot = prefs.current,
                                repository = repository,
                                filterState = filter,
                                onUpdateFilter = { vm.updateTimelineFilter(it) },
                                onOpenQuickRecord = {},
                                onOpenTitleDetail = {},
                                onOpenCalendarTitleDetail = {},
                                onOpenRecallTitleDetail = { recall, fromCalendar ->
                                    vm.setTitleDetailNavContext(
                                        TitleDetailNavContext(
                                            titleId = recall.record.title.id,
                                            fromCalendar = fromCalendar,
                                            recallLogId = recall.record.id,
                                            recallEvaluationId = recall.evaluationId,
                                            recallUserId = prefs.current.userId
                                        )
                                    )
                                    activeDetailTitleId = recall.record.title.id
                                },
                                onOpenReport = {},
                                onOpenBookshelf = {}
                            )
                        }
                    }
                }
            }
        }

        fun eventCounts(): Map<String, Int> {
            runBlocking { repository.calendar.flushCalendarEventsNow() }
            return analyticsCalls
                .mapNotNull { json.parseToJsonElement(it.body).jsonObject["eventName"]?.jsonPrimitive?.content }
                .groupingBy { it }
                .eachCount()
        }

        // Before scrolling: recall card is composed off-screen below calendar -> eligibility=1, impression=0!
        composeRule.waitForIdle()
        val beforeScroll = eventCounts()
        assertEquals(1, beforeScroll[TimelineCalendarCoordinator.EVENT_CALENDAR_ENTRY_IMPRESSION])
        assertEquals(1, beforeScroll[TimelineCalendarCoordinator.EVENT_RECALL_ELIGIBILITY])
        assertEquals(0, beforeScroll[TimelineCalendarCoordinator.EVENT_RECALL_IMPRESSION] ?: 0)
        assertEquals(0, beforeScroll[TimelineCalendarCoordinator.EVENT_RECALL_DETAIL_OPEN] ?: 0)

        // Scroll recall card into viewport -> impression=1!
        composeRule.onNodeWithTag("timeline_recall_card").performScrollTo()
        composeRule.waitForIdle()
        val afterScroll = eventCounts()
        assertEquals(1, afterScroll[TimelineCalendarCoordinator.EVENT_RECALL_IMPRESSION])

        // Rotate Landscape -> Portrait -> Landscape for same evaluationId -> still impression=1 (0 duplicates)!
        composeRule.runOnIdle { viewportWidthDp = 411 }
        composeRule.waitForIdle()
        composeRule.runOnIdle { viewportWidthDp = 891 }
        composeRule.waitForIdle()
        val afterRotate = eventCounts()
        assertEquals(1, afterRotate[TimelineCalendarCoordinator.EVENT_RECALL_IMPRESSION])

        // Open detail from recall card -> detail_open=1 (and impression remains 1)!
        composeRule.onNodeWithTag("timeline_recall_open").performScrollTo().performClick()
        composeRule.waitForIdle()
        val afterDetail = eventCounts()
        assertEquals(1, afterDetail[TimelineCalendarCoordinator.EVENT_RECALL_DETAIL_OPEN])
        assertEquals(1, afterDetail[TimelineCalendarCoordinator.EVENT_RECALL_IMPRESSION])
    }

    @Test
    fun calendarViewSwitchOffScreenDoesNotFireEntryImpressionUntilVisible() {
        repository.calendar.remoteAnalyticsEnabled = true
        val focusRequester = FocusRequester()
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLocale provides "ko",
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(412)
            ) {
                OttlineTheme(themeMode = ThemeMode.LIGHT) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Spacer(modifier = Modifier.height(1200.dp))
                        CalendarViewSwitch(
                            isCalendarMode = false,
                            onSelectCalendarMode = {},
                            onVisible = { repository.calendar.trackEntryImpression() },
                            activeFocusRequester = focusRequester
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        runBlocking { repository.calendar.flushCalendarEventsNow() }
        assertEquals(
            0,
            analyticsCalls.count {
                json.parseToJsonElement(it.body).jsonObject["eventName"]?.jsonPrimitive?.content ==
                    TimelineCalendarCoordinator.EVENT_CALENDAR_ENTRY_IMPRESSION
            }
        )

        composeRule.onNodeWithTag("calendar_view_switch").performScrollTo()
        composeRule.waitForIdle()
        runBlocking { repository.calendar.flushCalendarEventsNow() }
        assertEquals(
            1,
            analyticsCalls.count {
                json.parseToJsonElement(it.body).jsonObject["eventName"]?.jsonPrimitive?.content ==
                    TimelineCalendarCoordinator.EVENT_CALENDAR_ENTRY_IMPRESSION
            }
        )
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun shortLandscapeScrollTopRoundTripAndMonthChangeReset() {
        val logsNov = (1..8).map { i ->
            makeLog(
                id = "log-top-$i",
                titleId = "title-top-$i",
                titleName = "Top Roundtrip Film $i",
                type = TitleType.MOVIE,
                status = LogStatus.DONE,
                watchedAt = "2026-11-14T12:0${i}:00+09:00",
                posterUrl = null,
                note = "Memo line $i for top roundtrip verification."
            )
        }
        runBlocking { seedLocalLogs(*logsNov.toTypedArray()) }

        monthHandler = { req ->
            val month = req.requestUrl?.queryParameter("month") ?: "2026-11"
            val (fromMs, toMs) = TimelineCalendarHelper.calendarMonthBoundsMillis(month, ZoneId.of("Asia/Seoul"))
            MockResponse().setResponseCode(200).setBody(
                json.encodeToString(
                    CalendarMonthPageResponse(
                        items = if (month == "2026-11") logsNov else emptyList(),
                        from = Instant.ofEpochMilli(fromMs).toString(),
                        to = Instant.ofEpochMilli(toMs).toString(),
                        asOf = "2026-12-21T07:00:00Z",
                        complete = true,
                        nextCursor = null
                    )
                )
            )
        }

        val vm = OttlineMainViewModel(SavedStateHandle())
        vm.updateTimelineFilter {
            it.copy(
                viewMode = "CALENDAR",
                calendarMonth = "2026-11",
                selectedCalendarDay = "2026-11-14",
                includeWishlist = false
            )
        }
        var viewportWidthDp by mutableIntStateOf(891)

        composeRule.setContent {
            val filter by vm.timelineFilter.collectAsState()
            CompositionLocalProvider(
                LocalAppLocale provides "ko",
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(viewportWidthDp)
            ) {
                OttlineTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(viewportWidthDp.dp).fillMaxHeight()) {
                        TimelineScreen(
                            allLogs = logsNov,
                            classifications = emptyList(),
                            prefsSnapshot = prefs.current,
                            repository = repository,
                            filterState = filter,
                            onUpdateFilter = { vm.updateTimelineFilter(it) },
                            onOpenQuickRecord = {},
                            onOpenTitleDetail = {},
                            onOpenReport = {},
                            onOpenBookshelf = {}
                        )
                    }
                }
            }
        }

        // Start at top (0) -> scroll down (> 0) -> scroll back up to top (0)
        composeRule.waitForIdle()
        assertEquals(0, vm.timelineFilter.value.compactLandscapeScrollOffset)
        composeRule.onNodeWithText("남겨둔 이야기").assertIsDisplayed()

        composeRule.onNodeWithTag("calendar_record_log-top-1").performScrollTo()
        composeRule.waitForIdle()
        assertTrue("Expected scroll offset > 0 at bottom", vm.timelineFilter.value.compactLandscapeScrollOffset > 0)

        composeRule.onNodeWithTag("calendar_two_pane").performTouchInput {
            swipeDown(startY = centerY, endY = bottom * 4f)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_two_pane").performTouchInput {
            swipeDown(startY = centerY, endY = bottom * 4f)
        }
        composeRule.waitForIdle()
        assertEquals("Expected scroll offset to reset back to 0 when scrolled to top", 0, vm.timelineFilter.value.compactLandscapeScrollOffset)
        composeRule.onNodeWithText("남겨둔 이야기").assertIsDisplayed()

        // Rotate Landscape (891) -> Portrait (411) -> Landscape (891): must remain at top (0)
        composeRule.runOnIdle { viewportWidthDp = 411 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_single_pane").assertExists()
        composeRule.runOnIdle { viewportWidthDp = 891 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calendar_two_pane").assertExists()
        assertEquals(0, vm.timelineFilter.value.compactLandscapeScrollOffset)
        composeRule.onNodeWithText("남겨둔 이야기").assertIsDisplayed()

        // Scroll down again (> 0), then change month while scrolled down -> both stored offset and visible scroll reset to 0
        composeRule.onNodeWithTag("calendar_record_log-top-1").performScrollTo()
        composeRule.waitForIdle()
        assertTrue(vm.timelineFilter.value.compactLandscapeScrollOffset > 0)

        composeRule.onNodeWithTag("calendar_next_month").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals("2026-12", vm.timelineFilter.value.calendarMonth)
        assertEquals(0, vm.timelineFilter.value.compactLandscapeScrollOffset)
        composeRule.onNodeWithText("남겨둔 이야기").assertIsDisplayed()
    }

    @Test
    fun recreatedCalendarWithDelayedLocalLogsAndApiPreservesPopulatedMonthAndRespects300msLoading() {
        val novLogs = listOf(
            makeLog(
                id = "log-delay-1",
                titleId = "title-delay-1",
                titleName = "Delayed Film 1",
                type = TitleType.MOVIE,
                status = LogStatus.DONE,
                watchedAt = "2026-11-14T12:00:00+09:00"
            ),
            makeLog(
                id = "log-delay-2",
                titleId = "title-delay-2",
                titleName = "Delayed Film 2",
                type = TitleType.BOOK,
                status = LogStatus.DONE,
                watchedAt = "2026-11-14T18:00:00+09:00"
            )
        )
        runBlocking { seedLocalLogs(*novLogs.toTypedArray()) }

        val recreateApiLatch = CountDownLatch(1)
        val octStartedLatch = CountDownLatch(1)
        val slowOctLatch = CountDownLatch(1)
        var blockNov = false
        var failOct = true
        val octRequests = AtomicInteger(0)

        try {
            monthHandler = { req ->
                val month = req.requestUrl?.queryParameter("month") ?: "2026-11"
                val (fromMs, toMs) = TimelineCalendarHelper.calendarMonthBoundsMillis(month, ZoneId.of("Asia/Seoul"))
                when (month) {
                    "2026-11" -> {
                        if (blockNov) recreateApiLatch.await(5, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            json.encodeToString(
                                CalendarMonthPageResponse(
                                    items = novLogs,
                                    from = Instant.ofEpochMilli(fromMs).toString(),
                                    to = Instant.ofEpochMilli(toMs).toString(),
                                    asOf = "2026-12-21T07:00:00Z",
                                    complete = true,
                                    nextCursor = null
                                )
                            )
                        )
                    }
                    "2026-10" -> {
                        octRequests.incrementAndGet()
                        octStartedLatch.countDown()
                        slowOctLatch.await(5, TimeUnit.SECONDS)
                        if (failOct) {
                            MockResponse().setResponseCode(500).setBody("""{"error":"server_error"}""")
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                json.encodeToString(
                                    CalendarMonthPageResponse(
                                        items = emptyList(),
                                        from = Instant.ofEpochMilli(fromMs).toString(),
                                        to = Instant.ofEpochMilli(toMs).toString(),
                                        asOf = "2026-12-21T07:01:00Z",
                                        complete = true,
                                        nextCursor = null
                                    )
                                )
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(200).setBody(
                        json.encodeToString(
                            CalendarMonthPageResponse(
                                items = emptyList(),
                                from = Instant.ofEpochMilli(fromMs).toString(),
                                to = Instant.ofEpochMilli(toMs).toString(),
                                asOf = "2026-12-21T07:02:00Z",
                                complete = true,
                                nextCursor = null
                            )
                        )
                    )
                }
            }

            val vm = OttlineMainViewModel(SavedStateHandle())
            vm.updateTimelineFilter {
                it.copy(viewMode = "CALENDAR", calendarMonth = "2026-11")
            }
            var recreateKey by mutableIntStateOf(0)
            var displayedLogs by mutableStateOf(novLogs)
            var localLogsLoaded by mutableStateOf(true)

            composeRule.setContent {
                val filter by vm.timelineFilter.collectAsState()
                CompositionLocalProvider(
                    LocalAppLocale provides "ko",
                    LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(412)
                ) {
                    OttlineTheme(themeMode = ThemeMode.LIGHT) {
                        key(recreateKey) {
                            TimelineScreen(
                                allLogs = displayedLogs,
                                classifications = emptyList(),
                                prefsSnapshot = prefs.current,
                                repository = repository,
                                filterState = filter,
                                onUpdateFilter = { vm.updateTimelineFilter(it) },
                                onOpenQuickRecord = {},
                                onOpenTitleDetail = {},
                                onOpenReport = {},
                                onOpenBookshelf = {},
                                localLogsLoaded = localLogsLoaded
                            )
                        }
                    }
                }
            }

            // Initial load populates 2026-11 cache (2 records)
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("2026년 11월 14일 토요일, 기록 2건").assertExists()

            // Part A: Recreate screen while local logs are not yet loaded AND API is delayed
            // -> must keep intact 2 records and NEVER flash false empty-month notice!
            blockNov = true
            composeRule.runOnIdle {
                localLogsLoaded = false
                displayedLogs = emptyList()
                recreateKey++
            }
            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithText("이달에 남겨둔 기록이 아직 없어요.").fetchSemanticsNodes().size)
            composeRule.onNodeWithContentDescription("2026년 11월 14일 토요일, 기록 2건").assertExists()

            recreateApiLatch.countDown()
            composeRule.runOnIdle {
                localLogsLoaded = true
                displayedLogs = novLogs
            }
            composeRule.waitForIdle()
            assertEquals(0, composeRule.onAllNodesWithText("이달에 남겨둔 기록이 아직 없어요.").fetchSemanticsNodes().size)
            composeRule.onNodeWithContentDescription("2026년 11월 14일 토요일, 기록 2건").assertExists()

            // Part B: Uncached month (2026-10) delayed > 300ms:
            //  < 300ms: no spinner, no loading banner, no empty notice
            //  >= 300ms: inline spinner shown with loading a11y label, still no empty notice
            //  500 error: unconfirmed ERROR notice shown (NOT emptyMonth)
            //  retry with complete=true items=[]: confirmed emptyMonth notice shown
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnIdle {
                vm.updateTimelineFilter { it.copy(calendarMonth = "2026-10") }
            }
            composeRule.mainClock.advanceTimeByFrame()
            assertTrue("Expected 2026-10 request to start", octStartedLatch.await(5, TimeUnit.SECONDS))
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.mainClock.advanceTimeByFrame()

            composeRule.mainClock.advanceTimeBy(100L)
            assertEquals(0, composeRule.onAllNodesWithText("이달 기록을 불러오고 있어요.").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithText("이달에 남겨둔 기록이 아직 없어요.").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("calendar_loading_indicator").assertDoesNotExist()

            composeRule.mainClock.advanceTimeBy(350L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("calendar_loading_indicator").assertExists()
            composeRule.onNodeWithContentDescription("이달 기록을 불러오고 있어요.").assertExists()
            assertEquals(0, composeRule.onAllNodesWithText("이달에 남겨둔 기록이 아직 없어요.").fetchSemanticsNodes().size)

            slowOctLatch.countDown()
            composeRule.mainClock.autoAdvance = true
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithText("이달 기록을 불러오지 못했어요. 이 기기에 저장된 기록을 보여드려요.").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("calendar_loading_indicator").assertDoesNotExist()
            assertEquals(0, composeRule.onAllNodesWithText("이달에 남겨둔 기록이 아직 없어요.").fetchSemanticsNodes().size)

            failOct = false
            composeRule.onNodeWithTag("calendar_retry_button").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithText("이달에 남겨둔 기록이 아직 없어요.").fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            recreateApiLatch.countDown()
            slowOctLatch.countDown()
            composeRule.mainClock.autoAdvance = true
        }
    }
}
