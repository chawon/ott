package app.ottline

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.SyncFailureReason
import app.ottline.data.SyncState
import app.ottline.data.SyncStatus
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.BrowserHandoffState
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.local.TitleEntity
import app.ottline.data.local.WatchLogEntity
import app.ottline.data.remote.OttlineApiClient
import app.ottline.model.DiscussionListItem
import app.ottline.model.DiscussionReactionSummary
import app.ottline.model.LogStatus
import app.ottline.model.Occasion
import app.ottline.model.Place
import app.ottline.model.Provider
import app.ottline.model.Title
import app.ottline.model.TitleSearchItem
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.ui.HOME_TOGETHER_PREVIEW_LIMIT
import app.ottline.ui.HomeDisplayState
import app.ottline.ui.LaunchCommand
import app.ottline.ui.OttlineAppRoot
import app.ottline.ui.formatHomeDiscussionActivity
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import app.ottline.ui.layout.AdaptiveWindowMode
import app.ottline.ui.layout.LocalAdaptiveLayoutMetrics
import app.ottline.ui.resolveHomeDisplayState
import app.ottline.ui.resolveTogetherRecordState
import app.ottline.ui.screens.HomeScreen
import app.ottline.ui.selectHomeWishlistLogs
import app.ottline.ui.theme.DarkOttlinePalette
import app.ottline.ui.theme.LightOttlinePalette
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.theme.ottlineColorScheme
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class Home305Test {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var db: OttlineDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var api: OttlineApiClient
    private lateinit var repository: OttlineRepository

    private val discussionsRequests = AtomicInteger(0)
    private val popularRequests = AtomicInteger(0)
    private val recordedAnalyticsPayloads = CopyOnWriteArrayList<String>()

    private var discussionsJson: String = "[]"
    private var discussionsStatusCode: Int = 200
    private var popularJson: String = "[]"
    private var discussionsGate: CountDownLatch? = null

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Before
    fun setUp() {
        discussionsRequests.set(0)
        popularRequests.set(0)
        recordedAnalyticsPayloads.clear()
        discussionsJson = "[]"
        discussionsStatusCode = 200
        popularJson = "[]"
        discussionsGate = null

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path.contains("/discussions/latest") -> {
                        discussionsRequests.incrementAndGet()
                        discussionsGate?.await(5, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(discussionsStatusCode).setBody(discussionsJson)
                    }
                    path.contains("/titles/popular") -> {
                        popularRequests.incrementAndGet()
                        MockResponse().setResponseCode(200).setBody(popularJson)
                    }
                    path.contains("/auth/devices") -> {
                        MockResponse().setResponseCode(200).setBody("[]")
                    }
                    path.contains("/nalytic/events") -> {
                        recordedAnalyticsPayloads.add(body)
                        MockResponse().setResponseCode(202).setBody("""{"eventId":"evt-1","inserted":true}""")
                    }
                    path.contains("/sync/pull") -> {
                        MockResponse().setResponseCode(200).setBody("""{"serverTime":"2026-12-15T12:00:00Z","changes":{"logs":[],"titles":[],"history":[]}}""")
                    }
                    path.contains("/recommendations") -> {
                        MockResponse().setResponseCode(200).setBody("[]")
                    }
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }
        server.start()

        context = ApplicationProvider.getApplicationContext()
        setOnline(true)
        context.getSharedPreferences("ottline.native_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ottline.revisit_reminder", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ottline.android_install_token", Context.MODE_PRIVATE).edit().clear().commit()

        val baseUrl = server.url("/").toString().trimEnd('/')
        RevisitReminderApiClient.apiBaseUrlOverride = baseUrl
        RevisitReminderApiClient.httpClientOverride = null

        db = Room.inMemoryDatabaseBuilder(context, OttlineDatabase::class.java)
            .setDriver(JdbcSqliteDriver())
            .allowMainThreadQueries()
            .build()
        prefs = AppPreferences(context)
        prefs.setDebugApiBaseUrl(baseUrl)
        prefs.markInstallReferrerChecked("direct")
        api = OttlineApiClient(prefs)
        repository = OttlineRepository(
            appContext = context,
            db = db,
            prefs = prefs,
            api = api,
            scheduleBackgroundSync = {}
        )
    }

    @After
    fun tearDown() {
        discussionsGate?.countDown()
        setOnline(true)
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        api.httpClient.connectionPool.evictAll()
        api.httpClient.dispatcher.executorService.shutdown()
        RevisitReminderApiClient.apiBaseUrlOverride = null
        db.close()
        server.shutdown()
    }

    private fun setOnline(online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = ShadowNetworkCapabilities.newInstance()
        if (online) {
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    private fun verticalScrollMatcher(): SemanticsMatcher =
        hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun renderHomeEnv(
        locale: String = "ko",
        dark: Boolean = false,
        spread: Boolean = false,
        content: @androidx.compose.runtime.Composable () -> Unit
    ) {
        val palette = if (dark) DarkOttlinePalette else LightOttlinePalette
        val metrics = if (spread) {
            AdaptiveLayoutMetrics(AdaptiveWindowMode.TABLET_WIDE, 900)
        } else {
            AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
        }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLocale provides locale,
                LocalOttlinePalette provides palette,
                LocalAdaptiveLayoutMetrics provides metrics
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(dark)) {
                    content()
                }
            }
        }
    }

    private fun sampleLog(
        id: String,
        titleId: String,
        name: String,
        type: TitleType = TitleType.MOVIE,
        status: LogStatus = LogStatus.DONE,
        watchedAt: String = "2026-12-10T12:00:00+09:00",
        createdAt: String = watchedAt,
        updatedAt: String = createdAt
    ): WatchLog = WatchLog(
        id = id,
        title = Title(
            id = titleId,
            type = type,
            name = name,
            year = 2026,
            posterUrl = null,
            provider = Provider.TMDB,
            providerId = titleId
        ),
        status = status,
        rating = if (status == LogStatus.DONE) 5.0 else null,
        watchedAt = watchedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        place = Place.HOME,
        occasion = Occasion.ALONE
    )

    private fun sampleDiscussions(count: Int): List<DiscussionListItem> =
        (1..count).map { idx ->
            DiscussionListItem(
                id = "disc-$idx",
                titleId = "disc-title-$idx",
                titleProvider = Provider.TMDB,
                titleProviderId = "tp-$idx",
                titleName = "공개 이야기 작품 $idx",
                titleType = if (idx % 2 == 0) TitleType.BOOK else TitleType.MOVIE,
                titleYear = 2020 + idx,
                posterUrl = null,
                commentCount = idx,
                createdAt = "2026-12-1${idx.coerceAtMost(5)}T10:00:00Z",
                reactionSummary = DiscussionReactionSummary(done = 1, curious = idx % 2, save = 0)
            )
        }

    private fun samplePopularTitles(count: Int): List<TitleSearchItem> =
        (1..count).map { idx ->
            TitleSearchItem(
                provider = Provider.TMDB,
                providerId = "pop-$idx",
                titleId = "pop-title-$idx",
                type = TitleType.MOVIE,
                name = "인기작 전용 타이틀 $idx",
                year = 2025
            )
        }

    private fun analyticsEventsNamed(name: String): List<Map<String, String>> {
        composeRule.waitForIdle()
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 1_000L) {
            if (recordedAnalyticsPayloads.any { it.contains("\"$name\"") }) break
            Thread.sleep(25)
        }
        return recordedAnalyticsPayloads.mapNotNull { raw ->
            val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return@mapNotNull null
            if (obj["eventName"]?.jsonPrimitive?.content != name) return@mapNotNull null
            val propsObj = obj["properties"]?.jsonObject ?: return@mapNotNull emptyMap()
            propsObj.mapValues { (_, v) -> v.jsonPrimitive.content }
        }
    }

    @Test
    fun homeRecordState_boundaryStateMachineHandlesAllGuardsAndTransitions() {
        val basePrefs = prefs.current
        val wishlistLog = sampleLog("w-1", "tw-1", "담은 영화", status = LogStatus.WISHLIST, updatedAt = "2026-12-12T00:00:00Z")
        val doneLog = sampleLog("d-1", "td-1", "완료 영화", status = LogStatus.DONE)
        val inProgressLog = sampleLog("p-1", "tp-1", "보는 중 시리즈", type = TitleType.SERIES, status = LogStatus.IN_PROGRESS)

        // Indeterminate empty states NEVER collapse to CONFIRMED_EMPTY
        assertEquals(
            HomeDisplayState.LOADING_OR_RESTORING,
            resolveHomeDisplayState(emptyList(), false, true, basePrefs, SyncState(), false, false)
        )
        assertEquals(
            HomeDisplayState.LOADING_OR_RESTORING,
            resolveHomeDisplayState(emptyList(), true, false, basePrefs, SyncState(), false, false)
        )
        assertEquals(
            HomeDisplayState.LOADING_OR_RESTORING,
            resolveHomeDisplayState(emptyList(), true, true, basePrefs, SyncState(), hasActiveRecoveryPrompt = true, browserHandoffInProgress = false)
        )
        assertEquals(
            HomeDisplayState.LOADING_OR_RESTORING,
            resolveHomeDisplayState(emptyList(), true, true, basePrefs, SyncState(), hasActiveRecoveryPrompt = false, browserHandoffInProgress = true)
        )
        assertEquals(
            HomeDisplayState.LOADING_OR_RESTORING,
            resolveHomeDisplayState(emptyList(), true, true, basePrefs.copy(browserHandoffState = BrowserHandoffState.PENDING), SyncState(), false, false)
        )
        assertEquals(
            HomeDisplayState.LOADING_OR_RESTORING,
            resolveHomeDisplayState(emptyList(), true, true, basePrefs.copy(pendingFullPull = true), SyncState(), false, false)
        )
        assertEquals(
            HomeDisplayState.LOADING_OR_RESTORING,
            resolveHomeDisplayState(emptyList(), true, true, basePrefs, SyncState(SyncStatus.SYNCING), false, false)
        )
        assertNull(resolveTogetherRecordState(HomeDisplayState.LOADING_OR_RESTORING))

        // Confirmed empty
        assertEquals(
            HomeDisplayState.CONFIRMED_EMPTY,
            resolveHomeDisplayState(emptyList(), true, true, basePrefs, SyncState(SyncStatus.FAILED, SyncFailureReason.REQUEST), false, false)
        )
        assertEquals("empty", resolveTogetherRecordState(HomeDisplayState.CONFIRMED_EMPTY))

        // Existing local logs preserve personal home even during active sync/recovery
        assertEquals(
            HomeDisplayState.WISHLIST_ONLY,
            resolveHomeDisplayState(listOf(wishlistLog), true, false, basePrefs.copy(pendingFullPull = true), SyncState(SyncStatus.SYNCING), false, false)
        )
        assertEquals("has_records", resolveTogetherRecordState(HomeDisplayState.WISHLIST_ONLY))
        assertEquals(
            HomeDisplayState.PERSONAL_TIMELINE,
            resolveHomeDisplayState(listOf(wishlistLog, inProgressLog), true, true, basePrefs, SyncState(), false, false)
        )
        assertEquals(
            HomeDisplayState.PERSONAL_TIMELINE,
            resolveHomeDisplayState(listOf(wishlistLog, doneLog), true, true, basePrefs, SyncState(), false, false)
        )
        assertEquals("has_records", resolveTogetherRecordState(HomeDisplayState.PERSONAL_TIMELINE))

        // Wishlist sorting & 4-item limit (`createdAt` descending, matching Web; note edits only update `updatedAt`)
        val fiveWish = (1..5).map { idx ->
            val editedAt = when (idx) {
                1 -> "2026-12-20T10:00:00Z"
                2 -> "2026-12-19T10:00:00Z"
                else -> "2026-12-1${idx}T10:00:00Z"
            }
            sampleLog(
                id = "w-$idx",
                titleId = "tw-$idx",
                name = "위시 $idx",
                status = LogStatus.WISHLIST,
                createdAt = "2026-12-1${idx}T10:00:00Z",
                updatedAt = editedAt
            )
        }
        val picked = selectHomeWishlistLogs(fiveWish + doneLog, limit = 4)
        assertEquals(listOf("위시 5", "위시 4", "위시 3", "위시 2"), picked.map { it.title.name })

        // Activity formatting omits body text and handles KO/EN
        val item = DiscussionListItem(
            id = "d1",
            titleId = "t1",
            titleName = "작품",
            commentCount = 2,
            reactionSummary = DiscussionReactionSummary(done = 3, curious = 1, save = 0)
        )
        assertEquals("반응 4 · 댓글 2", formatHomeDiscussionActivity(item, "ko"))
        assertEquals("4 reactions · 2 comments", formatHomeDiscussionActivity(item, "en"))
    }

    @Test
    fun homeScreen_loadingOrRestoringHidesActivationAndTogetherAndSkipsRequests() {
        discussionsJson = json.encodeToString(sampleDiscussions(4))
        popularJson = json.encodeToString(samplePopularTitles(4))

        renderHomeEnv("ko") {
            HomeScreen(
                logs = emptyList(),
                localLogsLoaded = false,
                coldStartCheckCompleted = false,
                hasActiveRecoveryPrompt = false,
                browserHandoffInProgress = false,
                prefsSnapshot = prefs.current,
                syncState = SyncState(SyncStatus.SYNCING),
                outboxCount = 0,
                repository = repository,
                onOpenQuickRecord = {},
                onOpenTitleDetail = {},
                onOpenTimelineWithMoment = { _, _ -> },
                onOpenMySpacePairing = {},
                onOpenWatchReminderSettings = {}
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("기록을 불러오고 있어요.").assertIsDisplayed()
        composeRule.onNodeWithText("처음 남길 기록").assertDoesNotExist()
        composeRule.onNodeWithText("함께 만나는 이야기").assertDoesNotExist()
        composeRule.onNodeWithText("아껴둔 이야기").assertDoesNotExist()
        assertEquals(0, discussionsRequests.get())
        assertEquals(0, popularRequests.get())
    }

    @Test
    fun homeScreen_confirmedEmptyCapsDiscussionsAtFourOmitsFillersAndTracksTelemetry() {
        val mixedSix = sampleDiscussions(6).mapIndexed { index, item ->
            if (index >= 4) item.copy(titleType = TitleType.BOOK) else item
        }
        discussionsJson = json.encodeToString(mixedSix)
        popularJson = json.encodeToString(samplePopularTitles(4))

        var openedDiscussionId: String? = null
        var openedTogetherCount = 0

        renderHomeEnv(locale = "ko", dark = false, spread = false) {
            HomeScreen(
                logs = emptyList(),
                localLogsLoaded = true,
                coldStartCheckCompleted = true,
                prefsSnapshot = prefs.current,
                syncState = SyncState(),
                outboxCount = 0,
                repository = repository,
                onOpenQuickRecord = {},
                onOpenTitleDetail = {},
                onOpenTogether = { openedTogetherCount += 1 },
                onOpenDiscussion = { openedDiscussionId = it },
                onOpenTimelineWithMoment = { _, _ -> },
                onOpenMySpacePairing = {},
                onOpenWatchReminderSettings = {}
            )
        }
        composeRule.waitForIdle()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            discussionsRequests.get() >= 1 &&
                runCatching {
                    composeRule.onNode(verticalScrollMatcher()).performScrollToNode(hasText("함께 만나는 이야기"))
                }.isSuccess
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("함께 만나는 이야기").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("공개 이야기 작품 1").onLast().performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("공개 이야기 작품 4").onLast().performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText("공개 이야기 작품 5").assertCountEquals(0)
        composeRule.onAllNodesWithText("공개 이야기 작품 6").assertCountEquals(0)
        composeRule.onNodeWithText("인기 작품").assertDoesNotExist()

        composeRule.onAllNodesWithText("공개 이야기 작품 1").onLast().performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("disc-1", openedDiscussionId)

        composeRule.onNodeWithText("전체 보기").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(1, openedTogetherCount)

        runBlocking { repository.awaitAnalyticsIdleForTest() }
        val events = analyticsEventsNamed("together_open")
        assertEquals(2, events.size)
        assertEquals("home_preview", events[0]["source"])
        assertEquals("empty", events[0]["recordState"])
        assertEquals("home_view_all", events[1]["source"])
        assertEquals("empty", events[1]["recordState"])
        events.forEach { props ->
            assertFalse(props.containsKey("titleId"))
            assertFalse(props.containsKey("titleName"))
            assertFalse(props.containsKey("userId"))
            assertFalse(props.containsKey("totalLogs"))
        }
    }

    @Test
    fun homeScreen_emptyOrFailedDiscussionsHideListWhenActivationVisibleAndShowLinkWhenDismissed() {
        discussionsStatusCode = 500
        discussionsJson = "[]"

        renderHomeEnv(locale = "en", dark = true, spread = true) {
            HomeScreen(
                logs = emptyList(),
                localLogsLoaded = true,
                coldStartCheckCompleted = true,
                prefsSnapshot = prefs.current,
                syncState = SyncState(),
                outboxCount = 0,
                repository = repository,
                onOpenQuickRecord = {},
                onOpenTitleDetail = {},
                onOpenTimelineWithMoment = { _, _ -> },
                onOpenMySpacePairing = {},
                onOpenWatchReminderSettings = {}
            )
        }
        composeRule.waitForIdle()

        // Both activation card visible & error/empty discussions -> bottom list & link hidden
        composeRule.onNodeWithText("First record").assertIsDisplayed()
        composeRule.onNodeWithText("Stories to share").assertDoesNotExist()
        composeRule.onNodeWithText("Browse stories in Together").assertDoesNotExist()
        composeRule.onNodeWithText("Could not load shared stories", substring = true).assertDoesNotExist()

        // Dismiss starter card -> fallback link to Together appears without any filler/error card
        composeRule.onNodeWithContentDescription("Close start panel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First record").assertDoesNotExist()
        composeRule.onNodeWithText("Browse stories in Together").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun homeScreen_offlineFirstLocalSaveHidesTogetherImmediatelyAndIgnoresLateResponse() {
        val gate = CountDownLatch(1)
        discussionsGate = gate
        discussionsJson = json.encodeToString(sampleDiscussions(4))

        val logsState = mutableStateOf<List<WatchLog>>(emptyList())
        val syncState = mutableStateOf(SyncState())
        val outboxState = mutableIntStateOf(0)

        renderHomeEnv("ko") {
            HomeScreen(
                logs = logsState.value,
                localLogsLoaded = true,
                coldStartCheckCompleted = true,
                prefsSnapshot = prefs.current,
                syncState = syncState.value,
                outboxCount = outboxState.intValue,
                repository = repository,
                onOpenQuickRecord = {},
                onOpenTitleDetail = {},
                onOpenTimelineWithMoment = { _, _ -> },
                onOpenMySpacePairing = {},
                onOpenWatchReminderSettings = {}
            )
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            discussionsRequests.get() == 1
        }
        composeRule.waitForIdle()

        val initialRequests = discussionsRequests.get()
        assertEquals(1, initialRequests)

        // Offline local save arrives BEFORE the slow discussions response returns
        composeRule.runOnIdle {
            setOnline(false)
            logsState.value = listOf(sampleLog("w-off", "tw-off", "오프라인 첫 담은 작품", status = LogStatus.WISHLIST))
            syncState.value = SyncState(SyncStatus.OFFLINE)
            outboxState.intValue = 1
        }
        composeRule.waitForIdle()

        // Release late server response and verify it cannot resurrect Home Together
        gate.countDown()
        Thread.sleep(150)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("아껴둔 이야기").assertIsDisplayed()
        composeRule.onAllNodesWithText("오프라인 첫 담은 작품").onLast().assertIsDisplayed()
        composeRule.onNodeWithText("함께 만나는 이야기").assertDoesNotExist()
        composeRule.onNodeWithText("‘함께’에서 이야기 둘러보기").assertDoesNotExist()
        assertEquals(initialRequests, discussionsRequests.get())
        assertEquals(0, popularRequests.get())
    }

    @Test
    fun homeScreen_wishlistOnlyDisplaysSavedForLaterAndTracksClickWithoutHomePreviewRequests() {
        val fiveWishLogs = listOf(
            sampleLog(
                "w1",
                "t-w1",
                "첫째 책",
                TitleType.BOOK,
                LogStatus.WISHLIST,
                createdAt = "2026-12-10T01:00:00Z",
                updatedAt = "2026-12-20T09:00:00Z"
            ),
            sampleLog(
                "w2",
                "t-w2",
                "둘째 영화",
                TitleType.MOVIE,
                LogStatus.WISHLIST,
                createdAt = "2026-12-11T01:00:00Z",
                updatedAt = "2026-12-19T09:00:00Z"
            ),
            sampleLog("w3", "t-w3", "셋째 책", TitleType.BOOK, LogStatus.WISHLIST, createdAt = "2026-12-12T01:00:00Z"),
            sampleLog("w4", "t-w4", "넷째 시리즈", TitleType.SERIES, LogStatus.WISHLIST, createdAt = "2026-12-13T01:00:00Z"),
            sampleLog("w5", "t-w5", "다섯째 영화", TitleType.MOVIE, LogStatus.WISHLIST, createdAt = "2026-12-14T01:00:00Z")
        )
        val clickedTitles = CopyOnWriteArrayList<String>()

        renderHomeEnv(locale = "ko", dark = false, spread = false) {
            HomeScreen(
                logs = fiveWishLogs,
                localLogsLoaded = true,
                coldStartCheckCompleted = true,
                prefsSnapshot = prefs.current,
                syncState = SyncState(),
                outboxCount = 0,
                repository = repository,
                onOpenQuickRecord = {},
                onOpenTitleDetail = { clickedTitles.add(it) },
                onOpenTimelineWithMoment = { _, _ -> },
                onOpenMySpacePairing = {},
                onOpenWatchReminderSettings = {}
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("아껴둔 이야기").assertIsDisplayed()
        assertEquals(
            listOf("다섯째 영화", "넷째 시리즈", "셋째 책", "둘째 영화"),
            selectHomeWishlistLogs(fiveWishLogs).map { it.title.name }
        )
        val compactTops = listOf("다섯째 영화", "넷째 시리즈", "셋째 책", "둘째 영화").map { label ->
            composeRule.onAllNodesWithText(label).onLast().fetchSemanticsNode().boundsInRoot.top
        }
        assertTrue("Expected compact E->D->C->B vertical order, got $compactTops", compactTops.zipWithNext().all { (a, b) -> a < b })
        listOf("다섯째 영화", "넷째 시리즈", "셋째 책", "둘째 영화").forEach { label ->
            composeRule.onAllNodesWithText(label).onLast().performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithText("첫째 책").assertDoesNotExist() // capped at 4 by createdAt descending
        composeRule.onNodeWithText("내 타임라인 펼치기").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("함께 만나는 이야기").assertDoesNotExist()
        assertEquals(0, discussionsRequests.get())
        assertEquals(0, popularRequests.get())

        composeRule.onAllNodesWithText("다섯째 영화").onLast().performScrollTo().performClick()
        composeRule.waitForIdle()
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        val firstWishEvents = analyticsEventsNamed("home_wishlist_click")
        assertEquals(1, firstWishEvents.size)
        assertEquals("movie", firstWishEvents[0]["titleType"])

        composeRule.onAllNodesWithText("셋째 책").onLast().performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("t-w5", "t-w3"), clickedTitles)

        runBlocking { repository.awaitAnalyticsIdleForTest() }
        val wishEvents = analyticsEventsNamed("home_wishlist_click")
        assertEquals(2, wishEvents.size)
        assertEquals("movie", wishEvents[0]["titleType"])
        assertEquals("book", wishEvents[1]["titleType"])
        wishEvents.forEach { props ->
            assertFalse(props.containsKey("titleId"))
            assertFalse(props.containsKey("titleName"))
            assertFalse(props.containsKey("totalLogs"))
        }
    }

    @Test
    fun homeScreen_wishlistOnlyEnDarkSpreadRendersSavedForLaterAndOmitsTogether() {
        val fiveWishLogs = listOf(
            sampleLog(
                "w1",
                "t-w1",
                "첫째 책",
                TitleType.BOOK,
                LogStatus.WISHLIST,
                createdAt = "2026-12-10T01:00:00Z",
                updatedAt = "2026-12-20T09:00:00Z"
            ),
            sampleLog(
                "w2",
                "t-w2",
                "둘째 영화",
                TitleType.MOVIE,
                LogStatus.WISHLIST,
                createdAt = "2026-12-11T01:00:00Z",
                updatedAt = "2026-12-19T09:00:00Z"
            ),
            sampleLog("w3", "t-w3", "셋째 책", TitleType.BOOK, LogStatus.WISHLIST, createdAt = "2026-12-12T01:00:00Z"),
            sampleLog("w4", "t-w4", "넷째 시리즈", TitleType.SERIES, LogStatus.WISHLIST, createdAt = "2026-12-13T01:00:00Z"),
            sampleLog("w5", "t-w5", "다섯째 영화", TitleType.MOVIE, LogStatus.WISHLIST, createdAt = "2026-12-14T01:00:00Z")
        )
        renderHomeEnv(locale = "en", dark = true, spread = true) {
            HomeScreen(
                logs = fiveWishLogs,
                localLogsLoaded = true,
                coldStartCheckCompleted = true,
                prefsSnapshot = prefs.current,
                syncState = SyncState(),
                outboxCount = 0,
                repository = repository,
                onOpenQuickRecord = {},
                onOpenTitleDetail = {},
                onOpenTimelineWithMoment = { _, _ -> },
                onOpenMySpacePairing = {},
                onOpenWatchReminderSettings = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Saved for later").assertIsDisplayed()
        composeRule.onNodeWithText("Open your timeline").assertIsDisplayed()
        composeRule.onNodeWithText("Stories to share").assertDoesNotExist()
        listOf("다섯째 영화", "넷째 시리즈", "셋째 책", "둘째 영화").forEach { label ->
            composeRule.onAllNodesWithText(label).onLast().assertIsDisplayed()
        }
        composeRule.onNodeWithText("첫째 책").assertDoesNotExist()

        val b5 = composeRule.onAllNodesWithText("다섯째 영화").onLast().fetchSemanticsNode().boundsInRoot
        val b4 = composeRule.onAllNodesWithText("넷째 시리즈").onLast().fetchSemanticsNode().boundsInRoot
        val b3 = composeRule.onAllNodesWithText("셋째 책").onLast().fetchSemanticsNode().boundsInRoot
        val b2 = composeRule.onAllNodesWithText("둘째 영화").onLast().fetchSemanticsNode().boundsInRoot
        assertTrue(b5.left < b4.left)
        assertTrue(b3.left < b2.left)
        assertTrue(b5.top < b3.top)
        assertTrue(b4.top < b2.top)
        assertEquals(0, discussionsRequests.get())
    }

    @Test
    fun homeScreen_inProgressDoneAndResetBackToEmptyRestoreTransitionCleanly() {
        discussionsJson = json.encodeToString(sampleDiscussions(2))

        val logsState = mutableStateOf(
            listOf(sampleLog("p1", "tp1", "이어보는 시리즈", TitleType.SERIES, LogStatus.IN_PROGRESS))
        )

        renderHomeEnv("ko") {
            HomeScreen(
                logs = logsState.value,
                localLogsLoaded = true,
                coldStartCheckCompleted = true,
                prefsSnapshot = prefs.current,
                syncState = SyncState(),
                outboxCount = 0,
                repository = repository,
                onOpenQuickRecord = {},
                onOpenTitleDetail = {},
                onOpenTimelineWithMoment = { _, _ -> },
                onOpenMySpacePairing = {},
                onOpenWatchReminderSettings = {}
            )
        }
        composeRule.waitForIdle()

        // IN_PROGRESS keeps existing layout and omits Saved for later & Together
        composeRule.onNodeWithText("아직 못다 한 이야기").assertIsDisplayed()
        composeRule.onNodeWithText("아껴둔 이야기").assertDoesNotExist()
        composeRule.onNodeWithText("함께 만나는 이야기").assertDoesNotExist()
        assertEquals(0, discussionsRequests.get())

        // Convert to DONE -> still keeps personal Home and 0 preview requests
        composeRule.runOnIdle {
            logsState.value = listOf(sampleLog("d1", "td1", "완독한 영화", TitleType.MOVIE, LogStatus.DONE))
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("내 시간 위에 쌓인 이야기").assertIsDisplayed()
        composeRule.onNodeWithText("함께 만나는 이야기").assertDoesNotExist()
        assertEquals(0, discussionsRequests.get())

        // Reset / tombstone restore back to confirmed 0 records -> Together preview returns
        composeRule.runOnIdle {
            logsState.value = emptyList()
        }
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            discussionsRequests.get() >= 1 &&
                composeRule.onAllNodesWithText("공개 이야기 작품 1").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(verticalScrollMatcher()).performScrollToNode(hasText("함께 만나는 이야기"))
        composeRule.onNodeWithText("함께 만나는 이야기").assertIsDisplayed()
        composeRule.onAllNodesWithText("공개 이야기 작품 1").onFirst().assertIsDisplayed()
        assertTrue(discussionsRequests.get() >= 1)
    }

    @Test
    fun ottlineAppRoot_togetherNavigationEmitsNonDuplicateTelemetryForEmptyAndHasRecords() {
        discussionsJson = json.encodeToString(sampleDiscussions(3))
        prefs.setLocale("ko")
        prefs.saveAuth("user-305", "dev-305", null)

        composeRule.setContent {
            OttlineAppRoot(
                repository = repository,
                pendingCommand = null,
                onConsumeCommand = {}
            )
        }
        // Wait for intro splash fade (dismiss via splash tap), cold-start check, and HomeTogetherSection render
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("나만의 감상 기록 수첩").fetchSemanticsNodes().firstOrNull()?.let {
            composeRule.onAllNodesWithText("나만의 감상 기록 수첩").onLast().performClick()
        }
        composeRule.waitUntil(timeoutMillis = 12_000) {
            val splashGone = composeRule.onAllNodesWithText("나만의 감상 기록 수첩").fetchSemanticsNodes().isEmpty()
            if (!splashGone || discussionsRequests.get() < 1) {
                Thread.sleep(20)
                false
            } else {
                val scrolled = runCatching {
                    composeRule.onNode(verticalScrollMatcher()).performScrollToNode(hasText("전체 보기"))
                    true
                }.getOrDefault(false)
                if (!scrolled) Thread.sleep(20)
                scrolled
            }
        }
        composeRule.waitForIdle()

        // Empty state: click Home `전체 보기` -> single `together_open` with `source=home_view_all, recordState=empty`
        composeRule.onNodeWithText("전체 보기").performScrollTo().performClick()
        composeRule.waitForIdle()

        runBlocking { repository.awaitAnalyticsIdleForTest() }
        val emptyEvents = analyticsEventsNamed("together_open")
        assertEquals(1, emptyEvents.size)
        assertEquals("home_view_all", emptyEvents[0]["source"])
        assertEquals("empty", emptyEvents[0]["recordState"])

        // Return Home, add 1 wishlist record, and switch to Together via Bottom Bar tab
        composeRule.onNode(hasClickAction() and hasText("홈")).performClick()
        composeRule.waitForIdle()

        runBlocking {
            val wish = sampleLog("w-root-1", "tw-root-1", "루트 담은 영화", status = LogStatus.WISHLIST)
            db.titleDao().upsert(TitleEntity.fromModel(wish.title))
            db.watchLogDao().upsert(WatchLogEntity.fromModel(wish))
        }
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodesWithText("아껴둔 이야기").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasClickAction() and hasText("함께")).performClick()
        composeRule.waitForIdle()

        runBlocking { repository.awaitAnalyticsIdleForTest() }
        val allEvents = analyticsEventsNamed("together_open")
        assertEquals(2, allEvents.size)
        assertEquals("tab", allEvents[1]["source"])
        assertEquals("has_records", allEvents[1]["recordState"])
    }
}
