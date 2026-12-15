package app.ottline

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.SyncState
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.remote.OttlineApiClient
import app.ottline.model.DeviceInfo
import app.ottline.model.DiscussionListItem
import app.ottline.model.DiscussionReactionSummary
import app.ottline.model.LogStatus
import app.ottline.model.PersonalReport
import app.ottline.model.Provider
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.ui.QuickRecordDraftState
import app.ottline.ui.QuickRecordStage
import app.ottline.ui.TogetherFilterState
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import app.ottline.ui.layout.AdaptiveWindowMode
import app.ottline.ui.layout.LocalAdaptiveLayoutMetrics
import app.ottline.ui.screens.GuideInfoScreen
import app.ottline.ui.screens.MySpaceScreen
import app.ottline.ui.screens.QuickRecordDialog
import app.ottline.ui.screens.ReportScreen
import app.ottline.ui.screens.TogetherLoadErrorCard
import app.ottline.ui.theme.LightOttlinePalette
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.theme.ottlineColorScheme
import app.ottline.ui.util.CardExporter
import app.ottline.ui.util.RecapCardKind
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * Verifies Issue #265 (`docs/changes/ux-copy-and-content-alignment-2026-12-06.md`):
 * - My space (`내 공간` / `My space`), record connection code, recovery card, and sentence-case hub labels
 * - QuickRecord `함께 나누기` / `Share in Together` & `Custom input`
 * - Together list & detail error guidance + actionable `다시 불러오기` / `Try again` retry
 * - Home single-device recovery card banner & GuideInfoScreen copy
 * - Widget KO 해요체 & EN sentence-case resources + Recovery/Recap card PNG rendering
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class CopyAlignment265Test {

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

    private val sampleMovie = Title(
        id = "title-265-1",
        type = TitleType.MOVIE,
        name = "호프",
        year = 2026,
        provider = Provider.TMDB,
        providerId = "999265"
    )

    private val sampleLog = WatchLog(
        id = "log-265-1",
        title = sampleMovie,
        status = LogStatus.DONE,
        rating = 5.0,
        note = "강렬한 여운이 남았어요.",
        watchedAt = "2026-12-09T10:00:00Z",
        createdAt = "2026-12-09T10:00:00Z"
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody("[]")
        }
        server.start()

        context = ApplicationProvider.getApplicationContext()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)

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
        prefs.saveAuth("user-265-1", "dev-265-1", "ABCD-EFGH")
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
        db.close()
        server.shutdown()
    }

    private fun renderWithEnv(
        locale: String,
        twoPane: Boolean = false,
        content: @androidx.compose.runtime.Composable () -> Unit
    ) {
        val metrics = if (twoPane) {
            AdaptiveLayoutMetrics(AdaptiveWindowMode.TABLET_WIDE, 900)
        } else {
            AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
        }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLocale provides locale,
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAdaptiveLayoutMetrics provides metrics
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    content()
                }
            }
        }
    }

    @Test
    fun mySpaceScreen_koCopyUsesStandardTermsAndRemovesLegacyLabels() {
        renderWithEnv("ko") {
            MySpaceScreen(
                allLogs = listOf(sampleLog),
                prefsSnapshot = prefs.current,
                repository = repository,
                onOpenReport = {},
                onOpenBookshelf = {},
                onOpenFeedback = {},
                onOpenWatchReminder = {},
                onOpenGuides = {}
            )
        }

        composeRule.onNodeWithText("내 공간").assertIsDisplayed()
        composeRule.onNodeWithText("내 프로필과 기록, 기기 연결을 한곳에서 살펴봐요.").assertIsDisplayed()
        composeRule.onNodeWithText("나만의 수첩 설정").assertDoesNotExist()
        composeRule.onNodeWithText("나의 공간").assertDoesNotExist()

        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("복구 카드 이미지로 저장"))
        composeRule.onNodeWithText("내 기록 이어보기 · 기록 연결 코드").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("복구 카드 이미지로 저장").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("보관 카드 이미지로 저장").assertDoesNotExist()

        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("코드를 잃어버렸나요?"))
        composeRule.onNodeWithText("코드를 잃어버렸나요?").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("내 공간에서 같은 기록 연결 코드를 다시 확인할 수 있어요", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun mySpaceScreen_enCopyUsesSentenceCaseAndMySpace() {
        prefs.setLocale("en")
        renderWithEnv("en") {
            MySpaceScreen(
                allLogs = listOf(sampleLog),
                prefsSnapshot = prefs.current,
                repository = repository,
                onOpenReport = {},
                onOpenBookshelf = {},
                onOpenFeedback = {},
                onOpenWatchReminder = {},
                onOpenGuides = {}
            )
        }

        composeRule.onNodeWithText("My space").assertIsDisplayed()
        composeRule.onNodeWithText("Manage your profile, records, and linked devices in one place.").assertIsDisplayed()
        composeRule.onNodeWithText("PERSONAL NOTEBOOK").assertDoesNotExist()
        composeRule.onNodeWithText("My Space").assertDoesNotExist()

        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Save recovery card PNG"))
        composeRule.onNodeWithText("Continue your timeline · Record connection code").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Save recovery card PNG").performScrollTo().assertIsDisplayed()

        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Lost your connection code?"))
        composeRule.onNodeWithText("Lost your connection code?").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("open My space there to view the same record connection code", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Open support").performScrollTo().assertIsDisplayed()

        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Guides & privacy"))
        composeRule.onNodeWithText("My usage report").assertIsDisplayed()
        composeRule.onNodeWithText("My bookshelf").assertIsDisplayed()
        composeRule.onNodeWithText("Post-watch reminder").assertIsDisplayed()
        composeRule.onNodeWithText("Feedback & support").assertIsDisplayed()
        composeRule.onNodeWithText("Guides & privacy").assertIsDisplayed()

        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Reset & account deletion"))
        composeRule.onNodeWithText("Notifications & data").assertIsDisplayed()
        composeRule.onNodeWithText("Reset & account deletion").assertIsDisplayed()
    }

    @Test
    fun quickRecordDialog_editStageUsesShareInTogetherInKoAndEn() {
        val draftKo = QuickRecordDraftState(
            stage = QuickRecordStage.EDIT,
            isEditingExisting = true,
            selectedTitle = sampleMovie,
            savedLog = sampleLog,
            chosenStatus = LogStatus.DONE,
            watchedDateStr = "2026-12-09",
            customPlatformMode = true
        )
        renderWithEnv("ko") {
            QuickRecordDialog(
                draft = draftKo,
                onUpdateDraft = {},
                repository = repository,
                nickname = "호수",
                personaKey = null,
                customVideoPlatforms = emptyList(),
                customBookPlatforms = emptyList(),
                onDismiss = {}
            )
        }
        composeRule.onNodeWithText("함께 나누기").assertExists()
        composeRule.onNodeWithText("함께 화면에도 나누기").assertDoesNotExist()
    }

    @Test
    fun quickRecordDialog_enEditStageUsesShareInTogetherAndCustomInput() {
        val draftEn = QuickRecordDraftState(
            stage = QuickRecordStage.EDIT,
            isEditingExisting = true,
            selectedTitle = sampleMovie,
            savedLog = sampleLog,
            chosenStatus = LogStatus.DONE,
            watchedDateStr = "2026-12-09",
            customPlatformMode = true
        )
        renderWithEnv("en") {
            QuickRecordDialog(
                draft = draftEn,
                onUpdateDraft = {},
                repository = repository,
                nickname = "Lake",
                personaKey = null,
                customVideoPlatforms = emptyList(),
                customBookPlatforms = emptyList(),
                onDismiss = {}
            )
        }
        composeRule.onNodeWithText("Custom input").assertIsDisplayed()
        composeRule.onNodeWithText("Custom Input").assertDoesNotExist()
        composeRule.onNodeWithText("Share in Together").assertExists()
        composeRule.onNodeWithText("Also share in Together").assertDoesNotExist()
    }

    @Test
    fun togetherLoadErrorCard_koShowsActionableGuidanceAndRetryCta() {
        var retries = 0
        renderWithEnv("ko") {
            TogetherLoadErrorCard(onRetry = { retries += 1 })
        }
        composeRule.onNodeWithText("함께 나눈 이야기를 불러오지 못했어요. 연결을 확인하고 다시 시도해 주세요.").assertIsDisplayed()
        composeRule.onNodeWithText("함께 화면을 불러오지 못했어요. 네트워크 연결을 확인해 주세요.").assertDoesNotExist()
        composeRule.onNodeWithText("다시 불러오기").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("다시 불러오기").performClick()
        composeRule.waitForIdle()
        assertEquals(1, retries)
    }

    @Test
    fun togetherLoadErrorCard_enListAndDetailShowActionableGuidanceAndRetryCta() {
        var listRetries = 0
        var detailRetries = 0
        renderWithEnv("en", twoPane = true) {
            androidx.compose.foundation.layout.Column {
                TogetherLoadErrorCard(onRetry = { listRetries += 1 })
                TogetherLoadErrorCard(isSingleStory = true, onRetry = { detailRetries += 1 })
            }
        }
        composeRule.onNodeWithText("Could not load shared stories. Check your connection and try again.").assertIsDisplayed()
        composeRule.onNodeWithText("Could not load this shared story. Check your connection and try again.").assertIsDisplayed()
        composeRule.onNodeWithText("Could not load public discussions.").assertDoesNotExist()
        val buttons = composeRule.onAllNodes(hasText("Try again"))
        buttons.assertCountEquals(2)
        buttons[0].assertHeightIsAtLeast(48.dp).performClick()
        buttons[1].assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertEquals(1, listRetries)
        assertEquals(1, detailRetries)
    }

    @Test
    fun guideInfoScreen_koAndEnCopyAlignsWithStandardTerms() {
        renderWithEnv("ko") {
            GuideInfoScreen(onBack = {})
        }
        composeRule.onNodeWithText("‘함께 나누기’를 직접 선택했을 때만", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("기록 연결 코드로만 기기를 이어줘요.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("함께 화면에도 나누기", substring = true).assertDoesNotExist()
    }

    @Test
    fun guideInfoScreen_enCopyUsesSentenceCaseAndStandardTerms() {
        renderWithEnv("en") {
            GuideInfoScreen(onBack = {})
        }
        composeRule.onNodeWithText("Guides & privacy").assertIsDisplayed()
        composeRule.onNodeWithText("Share in Together", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Privacy & permissions").assertIsDisplayed()
        composeRule.onNodeWithText("record connection code", substring = true).assertIsDisplayed()
    }

    @Test
    fun reportScreen_enUsesSentenceCaseHeaders() {
        renderWithEnv("en") {
            ReportScreen(
                allLogs = listOf(sampleLog),
                prefsSnapshot = prefs.current,
                repository = repository,
                onBack = {},
                onOpenTitleDetail = {}
            )
        }
        composeRule.onNodeWithText("My usage report").assertIsDisplayed()
        composeRule.onNodeWithText("My Timeline Report").assertDoesNotExist()
        // Seasonal cards add a second, horizontal scroll target inside the report.
        val report = composeRule.onNode(
            hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        )
        report.performScrollToNode(hasText("Recap story cards (9:16)"))
        composeRule.onNodeWithText("Recap story cards (9:16)").assertIsDisplayed()
        report.performScrollToNode(hasText("Your story habits"))
        composeRule.onNodeWithText("Your story habits").assertIsDisplayed()
    }

    @Test
    fun widgetStringsAndRenderedRecoveryRecapCards_matchSpecAndRenderCleanly() = runBlocking {
        // 1. KO & EN Android string resources
        val koConfig = Configuration(context.resources.configuration).apply { setLocale(Locale.KOREAN) }
        val koDesc = context.createConfigurationContext(koConfig).getString(R.string.widget_quick_log_description)
        assertTrue("Expected KO widget description in 해요체, got: $koDesc", koDesc.endsWith("위젯이에요."))
        assertFalse(koDesc.contains("위젯입니다"))

        val enConfig = Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) }
        val enCtx = context.createConfigurationContext(enConfig)
        assertEquals("ottline timeline · Quick record", enCtx.getString(R.string.widget_quick_log_title))
        assertEquals("Quick record", enCtx.getString(R.string.widget_action_record))
        assertEquals("Record video", enCtx.getString(R.string.shortcut_name_1))
        assertEquals("Record book", enCtx.getString(R.string.shortcut_name_2))

        // 2. Korean copula helper for natural 해요체 genre copy
        assertEquals("예요", CardExporter.koreanCopula("드라마"))
        assertEquals("이에요", CardExporter.koreanCopula("액션"))
        assertEquals("예요", CardExporter.koreanCopula("SF"))
        assertEquals("이에요", CardExporter.koreanCopula("문학"))

        // 3. Render Recovery Card (KO & EN) and Weekly/Monthly Recap Cards (KO & EN)
        val report = PersonalReport(
            totalLogs = 12,
            thisMonthLogs = 4,
            doneRatePct = 83.0,
            ratingFillPct = 75.0,
            noteFillPct = 58.0,
            topType = "movie",
            streakDays = 3,
            previousWeekLogs = 2,
            monthlyTopGenre = "액션",
            monthlyTopGenreCount = 3
        )
        val recKo = CardExporter.renderRecoveryCardBitmap(context, "TEST-2650", "차분한 기록가", "ko")
        val recEn = CardExporter.renderRecoveryCardBitmap(context, "TEST-2650", "Calm reader", "en")
        val weeklyKo = CardExporter.renderRecapCardBitmap(context, RecapCardKind.WEEKLY, report, emptyList(), "차분한 기록가", "ko")
        val monthlyKo = CardExporter.renderRecapCardBitmap(context, RecapCardKind.MONTHLY, report, emptyList(), "차분한 기록가", "ko")
        val monthlyEmptyKo = CardExporter.renderRecapCardBitmap(
            context,
            RecapCardKind.MONTHLY,
            report.copy(monthlyTopGenre = "-", monthlyTopGenreCount = 0),
            emptyList(),
            "차분한 기록가",
            "ko"
        )
        assertEquals(1080, recKo.width)
        assertEquals(1350, recKo.height)
        assertEquals(1080, recEn.width)
        assertEquals(1350, recEn.height)
        assertEquals(1080, weeklyKo.width)
        assertEquals(1920, weeklyKo.height)
        assertEquals(1080, monthlyKo.width)
        assertEquals(1920, monthlyKo.height)
        assertEquals(1080, monthlyEmptyKo.width)
        assertEquals(1920, monthlyEmptyKo.height)

        val dumpDir = (System.getenv("OTTLINE_DUMP_PREVIEW_DIR") ?: System.getProperty("ottline.dumpPreviewDir"))
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (dumpDir != null) {
            val outDir = File(dumpDir).apply { mkdirs() }
            listOf(
                "recovery_ko.png" to recKo,
                "recovery_en.png" to recEn,
                "recap_weekly_ko.png" to weeklyKo,
                "recap_monthly_ko.png" to monthlyKo,
                "recap_monthly_empty_ko.png" to monthlyEmptyKo
            ).forEach { (name, bmp) ->
                FileOutputStream(File(outDir, name)).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            }
        }
    }
}
