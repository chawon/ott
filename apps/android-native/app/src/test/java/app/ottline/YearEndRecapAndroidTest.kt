package app.ottline

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.SyncState
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.local.TitleEntity
import app.ottline.data.local.WatchLogEntity
import app.ottline.data.remote.OttlineApiClient
import app.ottline.domain.ResolvedYearEndRecap
import app.ottline.domain.YearEndCardTheme
import app.ottline.domain.YearEndRecapBuilder
import app.ottline.domain.YearEndRecapPeriod
import app.ottline.domain.YearEndRecapSource
import app.ottline.domain.YearEndRecordIssue
import app.ottline.model.LogDraft
import app.ottline.model.LogStatus
import app.ottline.model.Occasion
import app.ottline.model.PersonalReport
import app.ottline.model.Place
import app.ottline.model.SeasonalRecap
import app.ottline.model.SeasonalRecapPoster
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import app.ottline.ui.layout.AdaptiveWindowMode
import app.ottline.ui.layout.LocalAdaptiveLayoutMetrics
import app.ottline.ui.screens.HomeScreen
import app.ottline.ui.screens.HomeYearEndRecapNoticeCard
import app.ottline.ui.screens.ReportScreen
import app.ottline.ui.screens.YearEndRecapSection
import app.ottline.ui.theme.LightOttlinePalette
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.theme.ottlineColorScheme
import app.ottline.ui.util.YearEndShareChosenReceiver
import app.ottline.ui.util.YearEndShareCompletionRegistry
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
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
class YearEndRecapAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var server: MockWebServer
    private lateinit var db: OttlineDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var api: OttlineApiClient
    private lateinit var repository: OttlineRepository
    private val recordedRequests = CopyOnWriteArrayList<RecordedRequest>()

    @Before
    fun setUp() {
        recordedRequests.clear()
        YearEndShareCompletionRegistry.clearForTest()

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                return MockResponse().setResponseCode(404)
            }
        }
        server.start()

        val context = ApplicationProvider.getApplicationContext<Context>()
        setNetworkOnline(context, true)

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
        prefs.saveAuth("user-recap-1", "dev-recap-1", "PAIR-RECAP1")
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
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        api.httpClient.connectionPool.evictAll()
        YearEndShareCompletionRegistry.clearForTest()
        RevisitReminderApiClient.apiBaseUrlOverride = null
        db.close()
        server.shutdown()
    }

    private fun setNetworkOnline(context: Context, online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = ShadowNetworkCapabilities.newInstance()
        if (online) {
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    private fun makeLog(
        id: String,
        titleId: String,
        titleName: String,
        type: TitleType = TitleType.MOVIE,
        status: LogStatus = LogStatus.DONE,
        watchedAt: String = "2026-06-15T12:00:00+09:00",
        rating: Double? = 5.0,
        place: Place? = Place.HOME,
        occasion: Occasion? = Occasion.ALONE,
        note: String? = "비밀 메모 $id",
        posterUrl: String? = "https://image.tmdb.org/t/p/w342/$titleId.jpg"
    ): WatchLog = WatchLog(
        id = id,
        title = Title(
            id = titleId,
            type = type,
            name = titleName,
            posterUrl = posterUrl
        ),
        status = status,
        rating = rating,
        note = note,
        place = place,
        occasion = occasion,
        watchedAt = watchedAt,
        createdAt = watchedAt,
        updatedAt = watchedAt
    )

    private fun samplePngBytes(): ByteArray {
        val bmp = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    @Test
    fun kstPeriodWindow_matchesExactStartAndEndBoundaries() {
        val beforeStart = OffsetDateTime.parse("2026-11-30T23:59:59+09:00").toInstant()
        val atStart = OffsetDateTime.parse("2026-12-01T00:00:00+09:00").toInstant()
        val midDec = OffsetDateTime.parse("2026-12-15T10:30:00+09:00").toInstant()
        val janFirst = OffsetDateTime.parse("2027-01-01T00:00:00+09:00").toInstant()
        val lastVisible = OffsetDateTime.parse("2027-01-10T23:59:59+09:00").toInstant()
        val afterEnd = OffsetDateTime.parse("2027-01-11T00:00:00+09:00").toInstant()

        assertNull(YearEndRecapBuilder.period(beforeStart))

        val pStart = YearEndRecapBuilder.period(atStart)
        assertNotNull(pStart)
        assertEquals("2026-01-01", pStart!!.startDate)
        assertEquals("2026-12-01", pStart.endDate)
        assertFalse(pStart.isJanuary)

        val pMid = YearEndRecapBuilder.period(midDec)!!
        assertEquals("2026-12-15", pMid.endDate)
        assertFalse(pMid.isJanuary)

        val pJan = YearEndRecapBuilder.period(janFirst)!!
        assertEquals("2026-12-31", pJan.endDate)
        assertTrue(pJan.isJanuary)

        assertNotNull(YearEndRecapBuilder.period(lastVisible))
        assertNull(YearEndRecapBuilder.period(afterEnd))
    }

    @Test
    fun summarizeLogs_handlesEmptyWishlistSingleAndMultiRecordDeterministically() {
        val decPeriod = YearEndRecapPeriod("2026-01-01", "2026-12-15", isJanuary = false)
        val janPeriod = YearEndRecapPeriod("2026-01-01", "2026-12-31", isJanuary = true)

        // 0 records
        val empty = YearEndRecapBuilder.summarizeLogs(emptyList(), decPeriod)
        assertNull(empty.recap)
        assertFalse(empty.hasWishlist)

        // WISHLIST-only
        val wishLog = makeLog(id = "w1", titleId = "t-wish", titleName = "보고 싶은 영화", status = LogStatus.WISHLIST)
        val wishOnly = YearEndRecapBuilder.summarizeLogs(listOf(wishLog), decPeriod)
        assertNull(wishOnly.recap)
        assertTrue(wishOnly.hasWishlist)
        assertEquals(YearEndRecordIssue.WISHLIST, YearEndRecapBuilder.recordIssue(wishLog, decPeriod))

        // Date boundary issues (2025 excluded, 2027 in January flagged as NEW_YEAR)
        val old2025 = makeLog(id = "old", titleId = "t-old", titleName = "2025작", watchedAt = "2025-12-31T23:59:59+09:00")
        val new2027 = makeLog(id = "new", titleId = "t-new", titleName = "2027작", watchedAt = "2027-01-01T00:00:00+09:00")
        assertEquals(YearEndRecordIssue.OUTSIDE_YEAR, YearEndRecapBuilder.recordIssue(old2025, decPeriod))
        assertEquals(YearEndRecordIssue.NEW_YEAR, YearEndRecapBuilder.recordIssue(new2027, janPeriod))

        // 1 record
        val singleLog = makeLog(
            id = "s1",
            titleId = "t-single",
            titleName = "첫 기록 영화",
            watchedAt = "2026-01-01T00:00:00+09:00"
        )
        val single = YearEndRecapBuilder.summarizeLogs(listOf(old2025, singleLog, new2027), janPeriod)
        assertNotNull(single.recap)
        assertEquals(1, single.recap!!.totalLogs)
        assertEquals(1, single.recap!!.posters.size)
        assertEquals(1, single.recap!!.typeCounts?.get("movie"))

        // 8 logs across 7 distinct titles (1 duplicate title) -> dedupes & caps posters at 6
        val manyLogs = listOf(
            makeLog("l1", "t1", "영화 1", TitleType.MOVIE, LogStatus.DONE, "2026-02-01T12:00:00+09:00", 5.0),
            makeLog("l2", "t1", "영화 1", TitleType.MOVIE, LogStatus.DONE, "2026-03-01T12:00:00+09:00", 5.0),
            makeLog("l3", "t2", "시리즈 1", TitleType.SERIES, LogStatus.DONE, "2026-04-01T12:00:00+09:00", 5.0),
            makeLog("l4", "t3", "책 1", TitleType.BOOK, LogStatus.DONE, "2026-05-01T12:00:00+09:00", 5.0),
            makeLog("l5", "t4", "영화 2", TitleType.MOVIE, LogStatus.DONE, "2026-06-01T12:00:00+09:00", 3.0),
            makeLog("l6", "t5", "영화 3", TitleType.MOVIE, LogStatus.DONE, "2026-07-01T12:00:00+09:00", 3.0),
            makeLog("l7", "t6", "영화 4", TitleType.MOVIE, LogStatus.IN_PROGRESS, "2026-08-01T12:00:00+09:00", 5.0),
            makeLog("l8", "t7", "책 2", TitleType.BOOK, LogStatus.IN_PROGRESS, "2026-01-10T12:00:00+09:00", 1.0)
        )
        val many = YearEndRecapBuilder.summarizeLogs(manyLogs, janPeriod)
        val recap = many.recap!!
        assertEquals(8, recap.totalLogs)
        assertEquals(6, recap.posters.size)
        assertEquals(2, recap.posters.first { it.titleId == "t1" }.count)
        assertEquals(5, recap.typeCounts?.get("movie"))
        assertEquals(1, recap.typeCounts?.get("series"))
        assertEquals(2, recap.typeCounts?.get("book"))
        val payload = YearEndRecapBuilder.buildSharePayload(recap, YearEndCardTheme.FILM, includeMoment = false)!!
        assertEquals(recap.totalLogs, payload.typeCounts.values.sum())
        assertEquals(6, payload.posterItems.size)
        assertNull(payload.moment)
    }

    @Test
    fun publicCatalogCoverUrl_whitelistsPublicHostsAndRejectsPrivateUrls() {
        assertEquals(
            "https://image.tmdb.org/t/p/w780/abc123.jpg",
            YearEndRecapBuilder.publicCatalogCoverUrl("http://image.tmdb.org/t/p/w185/abc123.jpg")
        )
        assertEquals(
            "https://t1.daumcdn.net/lbook/image/123456?timestamp=20260101",
            YearEndRecapBuilder.publicCatalogCoverUrl(
                "https://search1.kakaocdn.net/thumb/R120x174.q85/?fname=https%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F123456%3Ftimestamp%3D20260101"
            )
        )
        assertEquals(
            "https://books.google.com/books/content?id=abc_123-Z&printsec=frontcover&img=1&zoom=1",
            YearEndRecapBuilder.publicCatalogCoverUrl("https://books.google.com/books/content?id=abc_123-Z&edge=curl")
        )
        assertEquals(
            "https://shopping-phinf.pstatic.net/main_12345/12345.jpg",
            YearEndRecapBuilder.publicCatalogCoverUrl("https://shopping-phinf.pstatic.net/main_12345/12345.jpg")
        )
        assertNull(YearEndRecapBuilder.publicCatalogCoverUrl("https://evil.example.com/t/p/w500/a.jpg"))
        assertNull(YearEndRecapBuilder.publicCatalogCoverUrl("https://image.tmdb.org:8443/t/p/w500/a.jpg"))
        assertNull(YearEndRecapBuilder.publicCatalogCoverUrl("https://user:pass@image.tmdb.org/t/p/w500/a.jpg"))
        assertNull(YearEndRecapBuilder.publicCatalogCoverUrl("http://127.0.0.1/secret.png"))
    }

    @Test
    fun resolveRecap_usesServerWhenSyncedAndFallsBackToLocalWhenPendingOrUnavailable() {
        val period = YearEndRecapPeriod("2026-01-01", "2026-12-20", isJanuary = false)
        val localLogs = listOf(makeLog("l1", "t1", "로컬 영화"))
        val serverRecap = SeasonalRecap(
            key = YearEndRecapBuilder.RECAP_KEY,
            startDate = period.startDate,
            endDate = period.endDate,
            totalLogs = 3,
            topType = "movie",
            topPlace = "HOME",
            topOccasion = "ALONE",
            posters = listOf(
                SeasonalRecapPoster("t-srv", "서버 영화", "movie", "https://image.tmdb.org/t/p/w342/srv.jpg", 3, "2026-12-10T00:00:00Z")
            )
        )
        val serverReport = PersonalReport(totalLogs = 3, seasonalRecap = serverRecap)

        val synced = YearEndRecapBuilder.resolveRecap(period, localLogs, hasPendingSync = false, serverReport = serverReport)
        assertEquals(YearEndRecapSource.SERVER, synced.source)
        assertEquals(3, synced.recap?.totalLogs)

        val pending = YearEndRecapBuilder.resolveRecap(period, localLogs, hasPendingSync = true, serverReport = serverReport)
        assertEquals(YearEndRecapSource.LOCAL, pending.source)
        assertEquals(1, pending.recap?.totalLogs)

        val offline = YearEndRecapBuilder.resolveRecap(period, localLogs, hasPendingSync = false, serverReport = null)
        assertEquals(YearEndRecapSource.LOCAL, offline.source)
        assertEquals(1, offline.recap?.totalLogs)
    }

    @Test
    fun renderYearEndShareCardPng_postsStatelessToWebRootWithoutIdentityHeadersOrPrivateData() = runBlocking {
        val pngBytes = samplePngBytes()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                return if (request.path == "/ko/og/share-card" || request.path == "/en/og/share-card") {
                    MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "image/png")
                        .setBody(Buffer().write(pngBytes))
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }

        val period = YearEndRecapPeriod("2026-01-01", "2026-12-20", isJanuary = false)
        val recap = YearEndRecapBuilder.summarizeLogs(
            listOf(makeLog("l1", "t1", "파묘", note = "절대공유금지메모")),
            period
        ).recap!!

        val payloadNoMoment = YearEndRecapBuilder.buildSharePayload(recap, YearEndCardTheme.FILM, includeMoment = false)!!
        val koResult = api.renderYearEndShareCardPng(payloadNoMoment, "ko")
        assertTrue(koResult.isNotEmpty())

        val payloadWithMoment = YearEndRecapBuilder.buildSharePayload(recap, YearEndCardTheme.POSTCARD, includeMoment = true)!!
        val enResult = api.renderYearEndShareCardPng(payloadWithMoment, "en")
        assertTrue(enResult.isNotEmpty())

        assertEquals(2, recordedRequests.size)
        val reqKo = recordedRequests[0]
        assertEquals("POST", reqKo.method)
        assertEquals("/ko/og/share-card", reqKo.path)
        assertNull(reqKo.getHeader("X-User-Id"))
        assertNull(reqKo.getHeader("X-Device-Id"))
        assertNull(reqKo.getHeader("X-Client-Id"))
        assertNull(reqKo.getHeader("Cookie"))
        val koBody = reqKo.body.readUtf8()
        assertFalse(koBody.contains("절대공유금지메모"))
        assertFalse(koBody.contains("PAIR-RECAP1"))
        val koJson = Json.parseToJsonElement(koBody).jsonObject
        assertEquals("film", koJson["theme"]?.jsonPrimitive?.content)
        assertNull(koJson["moment"])
        assertEquals(1, koJson["posterItems"]?.jsonArray?.size)

        val reqEn = recordedRequests[1]
        assertEquals("/en/og/share-card", reqEn.path)
        assertNull(reqEn.getHeader("X-User-Id"))
        assertNull(reqEn.getHeader("X-Device-Id"))
        val enJson = Json.parseToJsonElement(reqEn.body.readUtf8()).jsonObject
        assertEquals("postcard", enJson["theme"]?.jsonPrimitive?.content)
        assertEquals("HOME", enJson["moment"]?.jsonObject?.get("place")?.jsonPrimitive?.content)
        assertEquals("ALONE", enJson["moment"]?.jsonObject?.get("occasion")?.jsonPrimitive?.content)
    }

    @Test
    fun staleAccount401Guard_ignoresRevokedResponseForPreviousAccount() = runBlocking {
        val revokedCount = AtomicInteger(0)
        api.onAuthRevoked = { revokedCount.incrementAndGet() }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                return MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}""")
            }
        }

        // Current account is user-new/dev-new, while a stale request carries user-old/dev-old
        prefs.saveAuth("user-new", "dev-new", "PAIR-NEW")
        val staleResult = runCatching {
            api.getMyReport(recap = YearEndRecapBuilder.RECAP_KEY, userIdOverride = "user-old", deviceIdOverride = "dev-old")
        }
        assertTrue(staleResult.isFailure)
        assertEquals(0, revokedCount.get())

        // Matching current account 401 DOES invoke onAuthRevoked
        val currentResult = runCatching {
            api.getMyReport(recap = YearEndRecapBuilder.RECAP_KEY, userIdOverride = "user-new", deviceIdOverride = "dev-new")
        }
        assertTrue(currentResult.isFailure)
        assertEquals(1, revokedCount.get())
    }

    @Test
    fun shareCompletionReceiver_firesOnlyWhenTargetChosenAndOncePerToken() {
        val chosenCount = AtomicInteger(0)
        val token = YearEndShareCompletionRegistry.register { chosenCount.incrementAndGet() }

        // User cancels chooser -> no broadcast -> count stays 0
        assertEquals(0, chosenCount.get())

        val receiver = YearEndShareChosenReceiver()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(context, YearEndShareChosenReceiver::class.java).apply {
            putExtra(YearEndShareChosenReceiver.EXTRA_TOKEN, token)
        }
        receiver.onReceive(context, intent)
        assertEquals(1, chosenCount.get())

        // Duplicate delivery does not double-count
        receiver.onReceive(context, intent)
        assertEquals(1, chosenCount.get())
    }

    @Test
    fun yearEndRecapSection_rendersWishlistEmptyAndSingleHeroAndBCToggleInKoAndEn() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setNetworkOnline(context, false)

        val period = YearEndRecapPeriod("2026-01-01", "2026-12-20", isJanuary = false)
        val multiLogs = listOf(
            makeLog("l1", "t1", "파묘", TitleType.MOVIE, LogStatus.DONE, "2026-03-10T12:00:00+09:00", 5.0),
            makeLog("l2", "t2", "소년이 온다", TitleType.BOOK, LogStatus.DONE, "2026-06-20T12:00:00+09:00", 5.0)
        )
        val resolved = YearEndRecapBuilder.resolveRecap(period, multiLogs, hasPendingSync = false, serverReport = null)

        composeRule.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides "ko"
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        YearEndRecapSection(
                            period = period,
                            resolved = resolved,
                            prefsSnapshot = prefs.current,
                            repository = repository,
                            postSaveGuidance = null,
                            onOpenTitleDetail = {},
                            onStartFirstRecord = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("2026 연말 결산").assertIsDisplayed()
        composeRule.onNodeWithText("시네마 필름").assertIsDisplayed()
        composeRule.onNodeWithText("오픈 엽서 & 티켓").assertIsDisplayed()
        // Privacy default OFF for place/occasion switch
        composeRule.onNode(isToggleable()).performScrollTo().assertIsOff()
        composeRule.onNode(isToggleable()).performClick()
        composeRule.onNode(isToggleable()).assertIsOn()
        // Offline guidance displayed without crashing
        composeRule.onNodeWithText("연말 공유 카드를 만들려면 인터넷 연결을 확인한 뒤 다시 시도해 주세요.")
            .performScrollTo()
            .assertIsDisplayed()
        // noteFillPct must NEVER be displayed
        assertTrue(composeRule.onAllNodesWithText("메모 작성률", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun yearEndRecapSection_rendersEnglishEmptyWishlistAndHomeNoticeBanner() {
        val period = YearEndRecapPeriod("2026-01-01", "2026-12-31", isJanuary = true)
        val wishlistResolved = ResolvedYearEndRecap(
            recap = null,
            source = YearEndRecapSource.LOCAL,
            hasWishlist = true
        )
        var opened = false
        var dismissed = false

        composeRule.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides "en"
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        HomeYearEndRecapNoticeCard(
                            totalLogs = 4,
                            onOpenRecap = { opened = true },
                            onDismiss = { dismissed = true }
                        )
                        YearEndRecapSection(
                            period = period,
                            resolved = wishlistResolved,
                            prefsSnapshot = prefs.current,
                            repository = repository,
                            postSaveGuidance = null,
                            onOpenTitleDetail = {},
                            onStartFirstRecord = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("View 2026 recap").assertIsDisplayed().performClick()
        assertTrue(opened)
        composeRule.onNodeWithText("Dismiss").assertIsDisplayed().performClick()
        assertTrue(dismissed)
        composeRule.onAllNodesWithText("2026 Year-End Recap").assertCountEquals(2)
        composeRule.onNodeWithText("Start your 2026 recap with one title").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Beyond your wishlist", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun livePeriodRollover_updatesAcrossKstMidnightAndSwitchesToNormalReportAtJan11() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setNetworkOnline(context, false)

        // Verify pure KST boundary calculation
        val dec15Late = OffsetDateTime.parse("2026-12-15T23:59:59+09:00").toInstant()
        val dec16Midnight = OffsetDateTime.parse("2026-12-16T00:00:00+09:00").toInstant()
        val dec16After = OffsetDateTime.parse("2026-12-16T00:00:01+09:00").toInstant()
        val jan10Late = OffsetDateTime.parse("2027-01-10T23:59:59+09:00").toInstant()
        val jan11Zero = OffsetDateTime.parse("2027-01-11T00:00:00+09:00").toInstant()

        assertEquals(dec16Midnight, YearEndRecapBuilder.nextBoundaryInstant(dec15Late))
        assertEquals(jan11Zero, YearEndRecapBuilder.nextBoundaryInstant(jan10Late))
        assertNull(YearEndRecapBuilder.nextBoundaryInstant(jan11Zero))
        assertNull(YearEndRecapBuilder.millisUntilNextCheck(jan11Zero))

        val logs = listOf(
            makeLog("l-dec15", "t-1", "파묘", TitleType.MOVIE, LogStatus.DONE, "2026-12-15T10:00:00+09:00", 5.0),
            makeLog("l-dec16", "t-2", "소년이 온다", TitleType.BOOK, LogStatus.DONE, "2026-12-16T00:00:00+09:00", 5.0)
        )
        val fakeNow = mutableStateOf<Instant>(dec15Late)

        composeRule.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides "ko",
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    ReportScreen(
                        allLogs = logs,
                        prefsSnapshot = prefs.current,
                        repository = repository,
                        onBack = {},
                        onOpenTitleDetail = {},
                        outboxCount = 0,
                        nowProvider = { fakeNow.value }
                    )
                }
            }
        }

        // Before KST midnight (Dec 15 23:59:59): endDate is 2026-12-15, only 1 record included
        composeRule.onNodeWithText("2026 연말 결산").assertIsDisplayed()
        composeRule.onNodeWithText("올해 지금까지 (2026-01-01 ~ 2026-12-15)").assertIsDisplayed()

        // Cross KST midnight without remounting -> endDate updates to 2026-12-16 and counts today's record
        composeRule.runOnIdle { fakeNow.value = dec16After }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("올해 지금까지 (2026-01-01 ~ 2026-12-16)").assertIsDisplayed()

        // Cross 2027-01-11 00:00 KST without remounting -> switches back to normal report
        composeRule.runOnIdle { fakeNow.value = jan11Zero }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("2026 연말 결산").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("내 이용 리포트").assertIsDisplayed()
    }

    @Test
    fun homeScreen_updatesYearEndNoticeAcrossKstMidnightAndHidesAtJan11() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setNetworkOnline(context, false)

        val dec15Late = OffsetDateTime.parse("2026-12-15T23:59:59+09:00").toInstant()
        val dec16After = OffsetDateTime.parse("2026-12-16T00:00:01+09:00").toInstant()
        val jan11Zero = OffsetDateTime.parse("2027-01-11T00:00:00+09:00").toInstant()
        val onlyDec16Log = listOf(
            makeLog("l-only-16", "t-16", "자정 신작", TitleType.MOVIE, LogStatus.DONE, "2026-12-16T00:00:00+09:00", 5.0)
        )
        val fakeNow = mutableStateOf<Instant>(dec15Late)

        composeRule.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides "ko",
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    HomeScreen(
                        logs = onlyDec16Log,
                        prefsSnapshot = prefs.current,
                        syncState = SyncState(),
                        outboxCount = 0,
                        repository = repository,
                        onOpenQuickRecord = {},
                        onOpenTitleDetail = {},
                        onOpenTimelineWithMoment = { _, _ -> },
                        onOpenMySpacePairing = {},
                        onOpenWatchReminderSettings = {},
                        nowProvider = { fakeNow.value }
                    )
                }
            }
        }

        // Before Dec 16 midnight: 0 eligible records -> Home notice hidden
        assertTrue(composeRule.onAllNodesWithText("2026 연말 결산 보기").fetchSemanticsNodes().isEmpty())

        // Cross Dec 16 midnight: record becomes eligible -> Home notice appears
        composeRule.runOnIdle { fakeNow.value = dec16After }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2026 연말 결산 보기").assertIsDisplayed()

        // Cross Jan 11 00:00 KST: campaign ends -> Home notice disappears
        composeRule.runOnIdle { fakeNow.value = jan11Zero }
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("2026 연말 결산 보기").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun wishlistConvertedToDoneWhileReportOpen_refetchesServerReportAndNeverRevertsToStaleCount() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pngBytes = samplePngBytes()
        val reportFetchCount = AtomicInteger(0)
        val shareCardBodies = CopyOnWriteArrayList<String>()
        val serverTotalLogs = AtomicInteger(1)
        val failNextReportFetch = AtomicBoolean(false)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/nalytic/me/report") -> {
                        reportFetchCount.incrementAndGet()
                        if (failNextReportFetch.get()) {
                            MockResponse().setResponseCode(500).setBody("""{"error":"server_error"}""")
                        } else if (serverTotalLogs.get() == 1) {
                            MockResponse().setResponseCode(200).setBody(
                                """{"totalLogs":2,"seasonalRecap":{"key":"2026-YEAR","startDate":"2026-01-01","endDate":"2026-12-15","totalLogs":1,"topType":"movie","topPlace":"HOME","topOccasion":"ALONE","doneRatePct":100.0,"noteFillPct":0.0,"typeCounts":{"movie":1,"series":0,"book":0},"posters":[{"titleId":"t-done-1","title":"파묘","titleType":"movie","posterUrl":"https://image.tmdb.org/t/p/w342/done1.jpg","count":1,"lastLoggedAt":"2026-06-01T12:00:00+09:00"}]}}"""
                            )
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                """{"totalLogs":2,"seasonalRecap":{"key":"2026-YEAR","startDate":"2026-01-01","endDate":"2026-12-15","totalLogs":2,"topType":"movie","topPlace":"HOME","topOccasion":"ALONE","doneRatePct":100.0,"noteFillPct":0.0,"typeCounts":{"movie":1,"series":0,"book":1},"posters":[{"titleId":"t-wish-2","title":"소년이 온다","titleType":"book","posterUrl":"https://t1.daumcdn.net/lbook/image/22222","count":1,"lastLoggedAt":"2026-12-10T12:00:00+09:00"},{"titleId":"t-done-1","title":"파묘","titleType":"movie","posterUrl":"https://image.tmdb.org/t/p/w342/done1.jpg","count":1,"lastLoggedAt":"2026-06-01T12:00:00+09:00"}]}}"""
                            )
                        }
                    }
                    path == "/ko/og/share-card" -> {
                        shareCardBodies.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200)
                            .addHeader("Content-Type", "image/png")
                            .setBody(Buffer().write(pngBytes))
                    }
                    path == "/api/sync/push" -> MockResponse().setResponseCode(200)
                        .setBody("""{"accepted":["l-wish-2"],"rejected":[]}""")
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200)
                        .setBody("""{"serverTime":"2026-12-15T12:05:00Z","changes":{"titles":[],"logs":[]}}""")
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Seed 2 synced records (1 DONE movie + 1 WISHLIST book -> allLogs.size == 2)
        val movieTitle = Title(id = "t-done-1", type = TitleType.MOVIE, name = "파묘", posterUrl = "https://image.tmdb.org/t/p/w342/done1.jpg")
        val bookTitle = Title(id = "t-wish-2", type = TitleType.BOOK, name = "소년이 온다", posterUrl = "https://t1.daumcdn.net/lbook/image/22222")
        runBlocking {
            db.titleDao().upsert(TitleEntity.fromModel(movieTitle))
            db.titleDao().upsert(TitleEntity.fromModel(bookTitle))
            db.watchLogDao().upsert(
                WatchLogEntity.fromModel(
                    makeLog("l-done-1", movieTitle.id, movieTitle.name, TitleType.MOVIE, LogStatus.DONE, "2026-06-01T12:00:00+09:00", 5.0, posterUrl = movieTitle.posterUrl)
                        .copy(syncStatus = "synced")
                )
            )
            db.watchLogDao().upsert(
                WatchLogEntity.fromModel(
                    makeLog("l-wish-2", bookTitle.id, bookTitle.name, TitleType.BOOK, LogStatus.WISHLIST, "2026-12-10T12:00:00+09:00", null, posterUrl = bookTitle.posterUrl)
                        .copy(syncStatus = "synced")
                )
            )
        }

        val fixedDec15 = OffsetDateTime.parse("2026-12-15T12:00:00+09:00").toInstant()
        composeRule.setContent {
            val activeLogs by repository.activeLogsFlow.collectAsState(initial = emptyList())
            val outboxCount by repository.outboxCountFlow.collectAsState(initial = 0)
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides "ko",
                LocalAdaptiveLayoutMetrics provides AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    ReportScreen(
                        allLogs = activeLogs,
                        prefsSnapshot = prefs.current,
                        repository = repository,
                        onBack = {},
                        onOpenTitleDetail = {},
                        outboxCount = outboxCount,
                        nowProvider = { fixedDec15 }
                    )
                }
            }
        }

        // Wait for initial server fetch (1 DONE record)
        composeRule.waitUntil(timeoutMillis = 15_000) {
            val ready = reportFetchCount.get() >= 1 && shareCardBodies.isNotEmpty()
            if (!ready) Thread.sleep(15)
            ready
        }
        val firstCardJson = Json.parseToJsonElement(shareCardBodies.first()).jsonObject
        assertEquals(1, firstCardJson["totalLogs"]?.jsonPrimitive?.content?.toInt())
        val fetchesBeforeEdit = reportFetchCount.get()

        // Convert the existing WISHLIST record to DONE while ReportScreen stays open (allLogs.size remains 2!)
        failNextReportFetch.set(true)
        serverTotalLogs.set(2)
        shareCardBodies.clear()
        runBlocking {
            repository.saveLogForTitle(
                rawTitle = bookTitle,
                draft = LogDraft(
                    status = LogStatus.DONE,
                    rating = 5.0,
                    watchedAt = "2026-12-10T12:00:00+09:00"
                ),
                awaitSync = true
            )
            assertEquals(2, db.watchLogDao().getActiveLogs().size)
        }

        composeRule.waitUntil(timeoutMillis = 15_000) {
            val ready = reportFetchCount.get() > fetchesBeforeEdit && shareCardBodies.isNotEmpty()
            if (!ready) Thread.sleep(15)
            ready
        }
        val afterSyncFailRefreshJson = Json.parseToJsonElement(shareCardBodies.last()).jsonObject
        assertEquals(2, afterSyncFailRefreshJson["totalLogs"]?.jsonPrimitive?.content?.toInt())
        assertEquals(2, afterSyncFailRefreshJson["posterItems"]?.jsonArray?.size)

        // Also verify resolveRecap never reverts to stale server report when serverReportFresh = false
        val period = YearEndRecapPeriod("2026-01-01", "2026-12-15", isJanuary = false)
        val staleServerReport = PersonalReport(
            totalLogs = 2,
            seasonalRecap = SeasonalRecap(
                key = YearEndRecapBuilder.RECAP_KEY,
                startDate = period.startDate,
                endDate = period.endDate,
                totalLogs = 1,
                topType = "movie",
                posters = listOf(SeasonalRecapPoster("t-done-1", "파묘", "movie", null, 1, "2026-06-01T12:00:00+09:00"))
            )
        )
        val syncedLocalLogs = listOf(
            makeLog("l-done-1", movieTitle.id, movieTitle.name, TitleType.MOVIE, LogStatus.DONE, "2026-06-01T12:00:00+09:00"),
            makeLog("l-wish-2", bookTitle.id, bookTitle.name, TitleType.BOOK, LogStatus.DONE, "2026-12-10T12:00:00+09:00")
        )
        val resolvedNotFresh = YearEndRecapBuilder.resolveRecap(
            period = period,
            localLogs = syncedLocalLogs,
            hasPendingSync = false,
            serverReport = staleServerReport,
            serverReportFresh = false
        )
        assertEquals(YearEndRecapSource.LOCAL, resolvedNotFresh.source)
        assertEquals(2, resolvedNotFresh.recap?.totalLogs)
    }
}
