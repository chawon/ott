package app.ottline

import android.app.Application
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.SyncState
import app.ottline.data.SyncStatus
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.BrowserHandoffState
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.remote.OttlineApiClient
import app.ottline.model.LogStatus
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.ui.HomeRecordState
import app.ottline.ui.homeRecordState
import app.ottline.ui.recentlySavedTitles
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import app.ottline.ui.layout.LocalAdaptiveLayoutMetrics
import app.ottline.ui.screens.HomeScreen
import app.ottline.ui.theme.DarkOttlinePalette
import app.ottline.ui.theme.LightOttlinePalette
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.theme.ottlineColorScheme
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-mdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class HomeRecordStateTest {
    @get:Rule val compose = createComposeRule()
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private lateinit var db: OttlineDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var repository: OttlineRepository
    private val logs = mutableStateOf(emptyList<WatchLog>())
    private val restoring = mutableStateOf(false)
    private var opened = ""
    private val allowLatest = CountDownLatch(1)
    private var latest = "[]"
    private var status = 200

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests.add(request)
                return if (request.path.orEmpty().contains("/discussions/latest")) {
                    allowLatest.await(10, TimeUnit.SECONDS)
                    MockResponse().setResponseCode(status).setBody(latest)
                } else MockResponse().setBody("[]")
            }
        }
        server.start()
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ottline.native_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = AppPreferences(context)
        prefs.setDebugApiBaseUrl(server.url("/").toString().trimEnd('/'))
        db = Room.inMemoryDatabaseBuilder(context, OttlineDatabase::class.java)
            .setDriver(JdbcSqliteDriver()).allowMainThreadQueries().build()
        repository = OttlineRepository(
            appContext = context, db = db, prefs = prefs, api = OttlineApiClient(prefs),
            scheduleBackgroundSync = {}
        )
    }

    @After
    fun tearDown() {
        allowLatest.countDown()
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        repository.api.httpClient.connectionPool.evictAll()
        db.close()
        server.shutdown()
    }

    private fun log(day: Int, state: LogStatus = LogStatus.WISHLIST) = WatchLog(
        id = "log-$day",
        title = Title(id = "title-$day", name = "Title $day", type = if (day % 2 == 0) TitleType.BOOK else TitleType.MOVIE),
        status = state, watchedAt = "2025-01-01", createdAt = "2025-01-0${day}T01:00:00Z"
    )

    private fun show(width: Int = 412, locale: String = "ko", dark: Boolean = false) {
        compose.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides if (dark) DarkOttlinePalette else LightOttlinePalette,
                LocalAppLocale provides locale,
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics.resolve(width)
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(dark)) {
                    HomeScreen(
                        logs = logs.value, prefsSnapshot = prefs.current, syncState = SyncState(),
                        homeState = homeRecordState(logs.value, prefs.current, SyncState(), restoring.value),
                        outboxCount = 0, repository = repository,
                        onOpenQuickRecord = {}, onOpenTitleDetail = { opened = it },
                        onOpenTimeline = { opened = "timeline" }, onOpenTogether = { opened = "together" },
                        onOpenDiscussion = { opened = it }, onOpenTimelineWithMoment = { _, _ -> },
                        onOpenMySpacePairing = {}, onOpenWatchReminderSettings = {}
                    )
                }
            }
        }
    }

    private fun scroll(text: String) {
        compose.onNode(
            hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        ).performScrollToNode(hasText(text))
    }

    private fun absent(text: String) =
        assertTrue(compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty())

    private fun count(path: String) = requests.count { it.path.orEmpty().contains(path) }

    @Test
    fun distinguishUnresolvedLocalStateAndRecoveryFromEmpty() {
        val p = prefs.current
        val none = emptyList<WatchLog>()
        assertEquals(HomeRecordState.LOADING, homeRecordState(null, p, SyncState(), false))
        assertEquals(HomeRecordState.LOADING, homeRecordState(none, p, SyncState(), true))
        assertEquals(HomeRecordState.LOADING, homeRecordState(none, p, SyncState(SyncStatus.SYNCING), false))
        for (pending in listOf(
            p.copy(pendingFullPull = true), p.copy(pairedAwaitingFullSync = true),
            p.copy(pendingSameDeviceRestoreUserId = "pending"),
            p.copy(browserHandoffState = BrowserHandoffState.PENDING)
        )) {
            assertEquals(HomeRecordState.LOADING, homeRecordState(none, pending, SyncState(), false))
        }
        assertEquals(HomeRecordState.EMPTY, homeRecordState(none, p, SyncState(), false))
        for (sync in SyncStatus.entries) {
            val saved = listOf(log(1))
            assertEquals(HomeRecordState.SAVED_ONLY, homeRecordState(saved, p, SyncState(sync), false))
            for (state in listOf(LogStatus.IN_PROGRESS, LogStatus.DONE)) {
                assertEquals(HomeRecordState.PERSONAL, homeRecordState(saved + log(2, state), p, SyncState(sync), false))
            }
        }
        assertEquals(listOf("log-6", "log-5", "log-4", "log-3"),
            recentlySavedTitles((1..6).map { log(it) } + log(6)).map { it.id })
    }

    @Test
    fun loadingThenFirstSaveIgnoresLateResponseAndResetFetchesAgain() {
        restoring.value = true
        latest = """[{"id":"public-1","titleId":"other","titleName":"Public title","commentCount":2}]"""
        show()
        scroll("기록을 확인하고 있어요.")
        absent("하나만 골라볼까요?")
        assertEquals(0, count("/discussions/latest"))
        compose.runOnIdle { restoring.value = false }
        compose.waitForIdle()
        compose.waitUntil(5000) { count("/discussions/latest") == 1 }
        compose.runOnIdle { logs.value = listOf(log(2).copy(syncStatus = "pending")) }
        scroll("아껴둔 이야기")
        allowLatest.countDown()
        scroll("Title 2")
        compose.onNodeWithText("Title 2").performClick()
        assertEquals("title-2", opened)
        absent("함께 만나는 이야기")
        absent("하나만 골라볼까요?")
        compose.runOnIdle { logs.value = listOf(log(2, LogStatus.IN_PROGRESS)) }
        scroll("아직 못다 한 이야기")
        absent("아껴둔 이야기")
        assertEquals(1, count("/discussions/latest"))
        assertEquals(0, count("/titles/popular"))
        compose.runOnIdle { logs.value = emptyList() }
        compose.waitForIdle()
        compose.waitUntil(5000) { count("/titles/popular") == 1 }
        scroll("함께 만나는 이야기")
        scroll("댓글 2개")
        compose.onNodeWithText("댓글 2개").performClick()
        assertEquals("public-1", opened)
        assertEquals(2, count("/discussions/latest"))
    }

    @Test
    @Config(qualifiers = "w700dp-h960dp-mdpi")
    fun tabletSavedOnlyThenCompletedDoesNotLoadPublicFeed() {
        logs.value = (1..5).map { log(it) }
        show(700, "en", dark = true)
        scroll("Saved for later")
        scroll("Title 4")
        compose.onNodeWithText("Title 4").performClick()
        assertEquals("title-4", opened)
        scroll("Open your timeline")
        compose.onNodeWithText("Open your timeline").performClick()
        assertEquals("timeline", opened)
        absent("Title 1")
        compose.runOnIdle { logs.value = logs.value + log(6, LogStatus.DONE) }
        compose.waitForIdle()
        absent("Saved for later")
        absent("Stories to share")
        assertEquals(0, count("/discussions/latest"))
        assertEquals(0, count("/titles/popular"))
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        val click = requests.single { it.body.clone().readUtf8().contains("home_wishlist_click") }
        val body = click.body.clone().readUtf8()
        assertTrue(body.contains(""""titleType":"book""""))
        assertFalse(body.contains("Title 4") || body.contains("title-4"))
    }

    @Test
    @Config(qualifiers = "w850dp-h1100dp-mdpi")
    fun tabletEmptyCapsPreviewAtFourWithoutRequestingUnneededPopularTitles() {
        latest = (1..6).joinToString(prefix = "[", postfix = "]") {
            """{"id":"discussion-$it","titleId":"title-$it","titleName":"Film $it","commentCount":$it}"""
        }
        allowLatest.countDown()
        show(850, "ko", dark = true)
        compose.waitUntil(5000) { count("/discussions/latest") == 1 }
        scroll("함께 만나는 이야기")
        scroll("댓글 4개")
        absent("댓글 5개")
        absent("댓글 6개")
        compose.onNodeWithText("전체 보기").performClick()
        assertEquals("together", opened)
        assertEquals(0, count("/titles/popular"))
    }

    @Test
    fun emptyWithNoThreadsAndDismissedStarterHasOnlyTheTogetherLink() {
        allowLatest.countDown()
        show(412, "en")
        compose.waitUntil(5000) { count("/titles/popular") == 1 }
        scroll("Pick one to start")
        absent("Stories to share")
        compose.onNodeWithContentDescription("Close start panel").performClick()
        scroll("Explore Together")
        absent("Pick one to start")
        assertEquals(1, count("/discussions/latest"))
        assertEquals(1, count("/titles/popular"))
    }

    @Test
    fun pairedEmptyFeedFailureHasOneTogetherLinkAndNoFiller() {
        prefs.saveAuth("user", "device", "pair")
        status = 503
        allowLatest.countDown()
        show(412, "en", dark = true)
        compose.waitUntil(5000) { count("/discussions/latest") == 1 }
        compose.waitForIdle()
        scroll("Explore Together")
        compose.onNodeWithText("Explore Together").performClick()
        assertEquals("together", opened)
        absent("Pick one to start")
        absent("Stories to share")
        assertEquals(0, count("/titles/popular"))
    }
}
