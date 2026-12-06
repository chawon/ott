package app.ottline

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.remote.OttlineApiClient
import app.ottline.model.Comment
import app.ottline.model.DiscussionListItem
import app.ottline.model.DiscussionReactionSummary
import app.ottline.model.TitleType
import app.ottline.ui.TogetherFilterState
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import app.ottline.ui.layout.AdaptiveWindowMode
import app.ottline.ui.layout.LocalAdaptiveLayoutMetrics
import app.ottline.ui.screens.CommentItemCard
import app.ottline.ui.screens.DiscussionDetailScreen
import app.ottline.ui.screens.FeedbackScreen
import app.ottline.ui.screens.ReportMenuSupport
import app.ottline.ui.screens.TogetherScreen
import app.ottline.ui.theme.LightOttlinePalette
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.theme.ottlineColorScheme
import java.util.concurrent.CopyOnWriteArrayList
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
import org.junit.Assert.assertNotEquals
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

/**
 * Verifies Issue #192:
 * - Phone Together list removes accidental 1-tap flag button while keeping tap, scroll & reactions
 * - Phone discussion detail & tablet 2-pane detail use `⋮ More -> Report discussion`
 * - Discussion & TitleDetail comments use `⋮ More -> Report comment` and preserve scroll on dismiss
 * - More button maintains >= 48dp touch target and distinct KO/EN TalkBack target descriptions
 * - Selecting report only prefills FeedbackScreen; actual submission happens strictly on Submit
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class ReportOverflowMenuTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(404)
        }
        server.start()

        val context = ApplicationProvider.getApplicationContext<Context>()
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
        prefs.saveAuth("user-rep-1", "dev-rep-1", "PAIR-REP1")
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
        db.close()
        server.shutdown()
    }

    @Test
    fun reportMenuSupport_koAndEnTalkBackAndDraftsDistinguishTargets() {
        assertEquals("파묘 대화방 더보기", ReportMenuSupport.discussionOverflowDescription("파묘", "ko"))
        assertEquals("More options for Exhuma discussion", ReportMenuSupport.discussionOverflowDescription("Exhuma", "en"))
        assertEquals("대화방 신고", ReportMenuSupport.discussionReportActionLabel("ko"))
        assertEquals("Report discussion", ReportMenuSupport.discussionReportActionLabel("en"))
        assertEquals("대화방 신고 (파묘)", ReportMenuSupport.discussionReportAccessibilityLabel("파묘", "ko"))
        assertEquals("Report discussion (Exhuma)", ReportMenuSupport.discussionReportAccessibilityLabel("Exhuma", "en"))

        assertEquals(
            "[함께 대화방 신고] 파묘 (ID: disc-a)",
            ReportMenuSupport.buildDiscussionReportDraft("파묘", "disc-a", "ko")
        )
        assertEquals(
            "[Discussion report] Exhuma (ID: disc-a)",
            ReportMenuSupport.buildDiscussionReportDraft("Exhuma", "disc-a", "en")
        )

        val anonFirst = Comment(
            id = "c-1",
            discussionId = "disc-a",
            authorName = "",
            body = "첫 번째 감상 문장입니다",
            createdAt = "2026-11-29T05:00:00Z"
        )
        val anonSecond = Comment(
            id = "c-2",
            discussionId = "disc-a",
            authorName = "",
            body = "두 번째 감상 문장입니다",
            createdAt = "2026-11-29T06:00:00Z"
        )
        val koDesc1 = ReportMenuSupport.commentOverflowDescription(anonFirst.authorName, anonFirst.body, "ko")
        val koDesc2 = ReportMenuSupport.commentOverflowDescription(anonSecond.authorName, anonSecond.body, "ko")
        assertNotEquals(koDesc1, koDesc2)
        assertTrue(koDesc1.startsWith("익명의 기록가 댓글 더보기"))
        assertTrue(koDesc2.startsWith("익명의 기록가 댓글 더보기"))

        val enDesc1 = ReportMenuSupport.commentOverflowDescription("Minji", "Loved the ending", "en")
        assertEquals("More options for comment by Minji, Loved the ending", enDesc1)
        assertEquals("댓글 신고", ReportMenuSupport.commentReportActionLabel("ko"))
        assertEquals("Report comment", ReportMenuSupport.commentReportActionLabel("en"))
        assertEquals("댓글 신고 (익명의 기록가)", ReportMenuSupport.commentReportAccessibilityLabel("", "ko"))
        assertEquals("Report comment (Anonymous reader)", ReportMenuSupport.commentReportAccessibilityLabel("", "en"))

        assertEquals(
            "[댓글 신고] 작성자: 익명의 기록가 / ID: c-1\n내용: 첫 번째 감상 문장입니다",
            ReportMenuSupport.buildCommentReportDraft(anonFirst, "ko")
        )
        assertEquals(
            "[Comment report] Author: Anonymous reader / ID: c-1\nComment: 첫 번째 감상 문장입니다",
            ReportMenuSupport.buildCommentReportDraft(anonFirst, "en")
        )
    }

    @Test
    fun phoneTogetherList_removesFlagButtonAndKeepsTapScrollAndReaction() {
        val items = (1..8).map { idx ->
            DiscussionListItem(
                id = "disc-$idx",
                titleId = "title-$idx",
                titleName = if (idx == 1) "파묘" else "작품 $idx",
                titleType = TitleType.MOVIE,
                titleYear = 2024,
                commentCount = idx,
                createdAt = "2026-11-${(29 - idx).toString().padStart(2, '0')}T10:00:00Z",
                reactionSummary = DiscussionReactionSummary(done = 4, curious = 1, save = 2)
            )
        }
        val reactionRequests = CopyOnWriteArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/discussions/all") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(json.encodeToString(items))
                    path.endsWith("/reactions") && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"selected":[],"summary":{"done":4,"curious":1,"save":2}}""")
                    path.endsWith("/reactions") && request.method == "PUT" -> {
                        reactionRequests.add(path)
                        MockResponse()
                            .setResponseCode(200)
                            .setBody("""{"selected":["CURIOUS"],"summary":{"done":4,"curious":2,"save":2}}""")
                    }
                    else -> MockResponse().setResponseCode(200).setBody("[]")
                }
            }
        }

        var openedDiscussionId: String? = null
        var reported: String? = null

        composeRule.setContent {
            TestOttlineContainer(
                locale = "ko",
                metrics = AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
            ) {
                TogetherScreen(
                    prefsSnapshot = prefs.current,
                    repository = repository,
                    filterState = TogetherFilterState(),
                    onUpdateFilter = {},
                    onOpenDiscussion = { openedDiscussionId = it },
                    onOpenTitleDetail = {},
                    onReportContent = { reported = it }
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 15_000) {
            val ready = composeRule.onAllNodes(hasText("파묘")).fetchSemanticsNodes().isNotEmpty()
            if (!ready) Thread.sleep(15)
            ready
        }

        // 1. No flag / report / overflow button on compact Together list cards
        assertEquals(
            0,
            composeRule.onAllNodes(hasContentDescription("신고", substring = true)).fetchSemanticsNodes().size
        )
        assertEquals(
            0,
            composeRule.onAllNodes(hasContentDescription("더보기", substring = true)).fetchSemanticsNodes().size
        )

        // 2. Reaction chip works on compact card without triggering navigation or report
        composeRule.onAllNodes(hasText("궁금해요", substring = true))[0].performClick()
        composeRule.waitUntil(timeoutMillis = 15_000) {
            val ready = reactionRequests.isNotEmpty()
            if (!ready) Thread.sleep(15)
            ready
        }
        assertTrue(reactionRequests.any { it.contains("/api/discussions/disc-1/reactions") })
        assertNull(reported)

        // 3. Scrolling & tapping a lower card opens discussion detail normally
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("작품 8"))
        composeRule.onNodeWithText("작품 8").performClick()
        assertEquals("disc-8", openedDiscussionId)
        assertNull(reported)
    }

    @Test
    fun phoneDiscussionDetail_opensReportDraftViaOverflowMenuWith48dpTarget() {
        val discussion = DiscussionListItem(
            id = "disc-phone-1",
            titleId = "title-phone-1",
            titleName = "파묘",
            titleType = TitleType.MOVIE,
            titleYear = 2024,
            commentCount = 1,
            createdAt = "2026-11-28T10:00:00Z",
            reactionSummary = DiscussionReactionSummary(done = 3, curious = 1, save = 0)
        )
        val comments = listOf(
            Comment(
                id = "cmt-phone-1",
                discussionId = discussion.id,
                authorName = "서윤",
                body = "극장 음향이 대단했어요",
                createdAt = "2026-11-29T05:00:00Z"
            )
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/discussions/${discussion.id}" -> MockResponse()
                        .setResponseCode(200)
                        .setBody(json.encodeToString(discussion))
                    path.endsWith("/reactions") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"selected":[],"summary":{"done":3,"curious":1,"save":0}}""")
                    path.startsWith("/api/discussions/${discussion.id}/comments") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(json.encodeToString(comments))
                    else -> MockResponse().setResponseCode(200).setBody("[]")
                }
            }
        }

        var reportedDraft: String? = null
        composeRule.setContent {
            TestOttlineContainer(
                locale = "ko",
                metrics = AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
            ) {
                DiscussionDetailScreen(
                    discussionId = discussion.id,
                    prefsSnapshot = prefs.current,
                    repository = repository,
                    onBack = {},
                    onOpenTitleDetail = {},
                    onReportContent = { reportedDraft = it }
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 15_000) {
            val ready = composeRule.onAllNodes(hasContentDescription("파묘 대화방 더보기")).fetchSemanticsNodes().isNotEmpty()
            if (!ready) Thread.sleep(15)
            ready
        }

        // Overflow button has comfortable >= 48dp touch target
        val moreBtn = composeRule.onNodeWithContentDescription("파묘 대화방 더보기")
        moreBtn.assertWidthIsAtLeast(48.dp)
        moreBtn.assertHeightIsAtLeast(48.dp)

        // Opening overflow does NOT immediately navigate/report; selecting "대화방 신고" opens draft
        moreBtn.performClick()
        assertNull(reportedDraft)

        composeRule.onNodeWithText("대화방 신고").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("대화방 신고 (파묘)").performClick()
        assertEquals("[함께 대화방 신고] 파묘 (ID: disc-phone-1)", reportedDraft)
    }

    @Test
    @Config(qualifiers = "w1024dp-h800dp-xhdpi")
    fun tabletTwoPaneTogether_usesEnglishOverflowMenuForSelectedDiscussion() {
        val disc = DiscussionListItem(
            id = "disc-tab-1",
            titleId = "title-tab-1",
            titleName = "Dune Messiah",
            titleType = TitleType.BOOK,
            titleYear = 1969,
            commentCount = 1,
            createdAt = "2026-11-28T10:00:00Z",
            reactionSummary = DiscussionReactionSummary(done = 2, curious = 4, save = 1)
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/discussions/all") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(json.encodeToString(listOf(disc)))
                    path.endsWith("/reactions") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"selected":[],"summary":{"done":2,"curious":4,"save":1}}""")
                    path.contains("/comments") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("[]")
                    else -> MockResponse().setResponseCode(200).setBody("[]")
                }
            }
        }

        var reportedDraft: String? = null
        composeRule.setContent {
            TestOttlineContainer(
                locale = "en",
                metrics = AdaptiveLayoutMetrics(AdaptiveWindowMode.TABLET_WIDE, 1024)
            ) {
                TogetherScreen(
                    prefsSnapshot = prefs.current,
                    repository = repository,
                    filterState = TogetherFilterState(selectedDiscussionId = disc.id),
                    onUpdateFilter = {},
                    onOpenDiscussion = {},
                    onOpenTitleDetail = {},
                    onReportContent = { reportedDraft = it }
                )
            }
        }

        val expectedDesc = "More options for Dune Messiah discussion"
        composeRule.waitUntil(timeoutMillis = 15_000) {
            val ready = composeRule.onAllNodes(hasContentDescription(expectedDesc)).fetchSemanticsNodes().isNotEmpty()
            if (!ready) Thread.sleep(15)
            ready
        }

        val moreBtn = composeRule.onNodeWithContentDescription(expectedDesc)
        moreBtn.assertWidthIsAtLeast(48.dp)
        moreBtn.assertHeightIsAtLeast(48.dp)
        moreBtn.performClick()
        assertNull(reportedDraft)

        composeRule.onNodeWithText("Report discussion").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Report discussion (Dune Messiah)").performClick()
        assertEquals("[Discussion report] Dune Messiah (ID: disc-tab-1)", reportedDraft)
    }

    @Test
    fun commentOverflowMenu_preservesScrollOnOutsideAndBackDismissAndPrefillsCommentDraft() {
        val comments = (1..30).map { idx ->
            Comment(
                id = "cmt-$idx",
                discussionId = "disc-scroll",
                authorName = if (idx == 9) "" else "독자$idx",
                body = "댓글 내용 번호 $idx — 인상 깊은 장면이었어요",
                createdAt = "2026-11-29T05:${idx.toString().padStart(2, '0')}:00Z"
            )
        }
        val listState = LazyListState()
        var reportedDraft: String? = null

        composeRule.setContent {
            TestOttlineContainer(
                locale = "ko",
                metrics = AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(comments, key = { it.id }) { comment ->
                        CommentItemCard(
                            comment = comment,
                            onReportComment = { reportedDraft = it }
                        )
                    }
                }
            }
        }

        // Scroll partway down the comment list and record exact reading position
        composeRule.runOnIdle {
            runBlocking { listState.scrollToItem(index = 7, scrollOffset = 18) }
        }
        composeRule.waitForIdle()
        val savedIndex = listState.firstVisibleItemIndex
        val savedOffset = listState.firstVisibleItemScrollOffset
        assertTrue("Expected scrolled position", savedIndex >= 7)

        val target = comments[8] // index 8 ("cmt-9", anonymous author)
        val expectedMoreDesc = ReportMenuSupport.commentOverflowDescription(target.authorName, target.body, "ko")
        val moreBtn = composeRule.onNodeWithContentDescription(expectedMoreDesc)
        moreBtn.assertWidthIsAtLeast(48.dp)
        moreBtn.assertHeightIsAtLeast(48.dp)

        // 1. Open menu -> tap outside popup -> closes cleanly while preserving exact scroll position
        moreBtn.performClick()
        composeRule.onNodeWithText("댓글 신고").assertIsDisplayed()
        val popupRootOutside = (composeRule.onNode(isPopup()).fetchSemanticsNode().root as ViewRootForTest).view.rootView
        composeRule.runOnUiThread {
            val outsideEvent = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_OUTSIDE, -10f, -10f, 0)
            try {
                popupRootOutside.dispatchTouchEvent(outsideEvent)
            } finally {
                outsideEvent.recycle()
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("댓글 신고").assertDoesNotExist()
        assertEquals(savedIndex, listState.firstVisibleItemIndex)
        assertEquals(savedOffset, listState.firstVisibleItemScrollOffset)
        assertNull(reportedDraft)

        // 2. Re-open menu -> press system Back -> closes cleanly while preserving exact scroll position
        moreBtn.performClick()
        composeRule.onNodeWithText("댓글 신고").assertIsDisplayed()
        val popupRootBack = (composeRule.onNode(isPopup()).fetchSemanticsNode().root as ViewRootForTest).view.rootView
        composeRule.runOnUiThread {
            popupRootBack.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            popupRootBack.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("댓글 신고").assertDoesNotExist()
        assertEquals(savedIndex, listState.firstVisibleItemIndex)
        assertEquals(savedOffset, listState.firstVisibleItemScrollOffset)
        assertNull(reportedDraft)

        // 3. Re-open menu -> tap "댓글 신고" -> populates comment draft
        moreBtn.performClick()
        composeRule.onNodeWithContentDescription("댓글 신고 (익명의 기록가)").performClick()
        assertEquals(ReportMenuSupport.buildCommentReportDraft(target, "ko"), reportedDraft)
    }

    @Test
    fun feedbackScreen_prefillsReportDraftAndSubmitsOnlyOnSubmitButton() {
        val postCount = AtomicInteger(0)
        val capturedBodies = CopyOnWriteArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/feedback/threads") && request.method == "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("[]")
                    path.startsWith("/api/feedback/threads") && request.method == "POST" -> {
                        postCount.incrementAndGet()
                        capturedBodies.add(request.body.readUtf8())
                        MockResponse()
                            .setResponseCode(201)
                            .setBody(
                                """
                                {
                                  "id": "fb-1",
                                  "category": "BUG",
                                  "subject": "콘텐츠 신고",
                                  "status": "OPEN",
                                  "createdAt": "2026-11-29T07:00:00Z",
                                  "updatedAt": "2026-11-29T07:00:00Z",
                                  "messages": [
                                    {
                                      "id": "m-1",
                                      "authorRole": "USER",
                                      "body": "[함께 대화방 신고] 파묘 (ID: disc-phone-1)",
                                      "createdAt": "2026-11-29T07:00:00Z"
                                    }
                                  ]
                                }
                                """.trimIndent()
                            )
                    }
                    else -> MockResponse().setResponseCode(200).setBody("[]")
                }
            }
        }

        val draft = "[함께 대화방 신고] 파묘 (ID: disc-phone-1)"
        var backPressed = false

        composeRule.setContent {
            TestOttlineContainer(
                locale = "ko",
                metrics = AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
            ) {
                FeedbackScreen(
                    repository = repository,
                    prefilledReportBody = draft,
                    onConsumePrefill = {},
                    onBack = { backPressed = true }
                )
            }
        }

        composeRule.waitForIdle()
        // Opening FeedbackScreen with a prefilled report draft must NOT submit automatically
        assertEquals(0, postCount.get())
        composeRule.onNodeWithText("콘텐츠 신고").assertIsDisplayed()
        composeRule.onNodeWithText(draft).assertIsDisplayed()

        // Pressing Back without pressing 보내기 submits nothing
        composeRule.onNodeWithContentDescription("뒤로").performClick()
        assertTrue(backPressed)
        assertEquals(0, postCount.get())

        // Pressing 보내기 submits exactly once with BUG category and prefilled draft
        composeRule.onNodeWithText("보내기").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { postCount.get() == 1 }
        assertEquals(1, postCount.get())
        assertTrue(capturedBodies.single().contains("disc-phone-1"))
        assertTrue(capturedBodies.single().contains("\"BUG\""))
    }
}

@androidx.compose.runtime.Composable
private fun TestOttlineContainer(
    locale: String,
    metrics: AdaptiveLayoutMetrics,
    content: @androidx.compose.runtime.Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalAppLocale provides locale,
        LocalOttlinePalette provides LightOttlinePalette,
        LocalAdaptiveLayoutMetrics provides metrics
    ) {
        MaterialTheme(colorScheme = ottlineColorScheme(isDark = false)) {
            content()
        }
    }
}
