package app.ottline

import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.local.TitleEntity
import app.ottline.data.local.WatchLogEntity
import app.ottline.data.remote.OttlineApiClient
import app.ottline.domain.PersonalReportBuilder
import app.ottline.model.LogDraft
import app.ottline.model.LogStatus
import app.ottline.model.Provider
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class RevisitReminderSeriesContinueTest {

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var db: OttlineDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var api: OttlineApiClient
    private lateinit var repository: OttlineRepository
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(404)
        }
        server.start()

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
        RevisitReminderNotifier.databaseOverride = db

        prefs = AppPreferences(context)
        prefs.setDebugApiBaseUrl(baseUrl)
        api = OttlineApiClient(prefs)
        repository = OttlineRepository(
            appContext = context,
            db = db,
            prefs = prefs,
            api = api,
            scheduleBackgroundSync = {}
        )
        RevisitReminderWorker.repositoryOverride = repository

        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowOf(notificationManager).setNotificationsEnabled(true)
        notificationManager.cancelAll()
    }

    @After
    fun tearDown() {
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        api.httpClient.connectionPool.evictAll()
        RevisitReminderApiClient.apiBaseUrlOverride = null
        RevisitReminderApiClient.httpClientOverride = null
        RevisitReminderNotifier.databaseOverride = null
        RevisitReminderWorker.repositoryOverride = null
        notificationManager.cancelAll()
        db.close()
        server.shutdown()
    }

    private fun setOnline(online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (online) {
            val caps = ShadowNetworkCapabilities.newInstance()
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        } else {
            shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, null)
        }
    }

    @Test
    fun unpushedLocalDoneAndWishlistEdits_suppressStaleSeriesContinueNotification_andSkipDeliveredAck() = runBlocking {
        prefs.saveAuth("user-1", "device-1", "PAIR-1234")
        val doneTitleId = "11111111-1111-1111-1111-111111111111"
        val wishlistTitleId = "22222222-2222-2222-2222-222222222222"

        // Save local DONE series while push fails (502) -> server still holds stale IN_PROGRESS
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/sync/push" -> MockResponse().setResponseCode(502)
                "/api/sync/pull" -> MockResponse().setResponseCode(502)
                "/api/android/notification-devices/bind" ->
                    MockResponse().setResponseCode(200).setBody("""{"bound":true,"revisitRemindersEnabled":true}""")
                "/api/android/reminders/next" -> MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "reminder": {
                        "deliveryId": "del-stale-done",
                        "reminderType": "SERIES_CONTINUE",
                        "title": "폭싹 속았수다 이어볼까요?",
                        "body": "마지막 시리즈 기록은 S1 · E16였어요.",
                        "deepLink": "https://ottline.app/title/$doneTitleId?source=android-revisit-reminder&reminder=series_continue"
                      }
                    }
                    """.trimIndent()
                )
                else -> MockResponse().setResponseCode(200).setBody("""{}""")
            }
        }

        val deliveredPaths = CopyOnWriteArrayList<String>()
        val baseDispatcher = server.dispatcher
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.contains("/delivered") == true) {
                    deliveredPaths.add(request.path!!)
                }
                return baseDispatcher.dispatch(request)
            }
        }

        repository.saveLogForTitle(
            rawTitle = Title(
                id = doneTitleId,
                type = TitleType.SERIES,
                name = "폭싹 속았수다",
                provider = Provider.TMDB,
                providerId = "219246"
            ),
            draft = LogDraft(
                status = LogStatus.DONE,
                seasonNumber = 1,
                episodeNumber = 16,
                watchedAt = "2026-11-28T20:00:00+09:00"
            ),
            awaitSync = true
        )

        RevisitReminderWorker.runReminderPoll(context, repository, db)

        assertNull(shadowOf(notificationManager).getNotification(RevisitReminderNotifier.NOTIFICATION_ID))
        assertTrue(deliveredPaths.isEmpty())
        assertTrue(
            context.getSharedPreferences("ottline.revisit_reminder", Context.MODE_PRIVATE)
                .getString("last_result", "")
                .orEmpty()
                .contains("보류됨")
        )

        // Also verify WISHLIST series is suppressed directly by RevisitReminderNotifier.show
        repository.saveLogForTitle(
            rawTitle = Title(
                id = wishlistTitleId,
                type = TitleType.SERIES,
                name = "더 베어",
                provider = Provider.TMDB,
                providerId = "136315"
            ),
            draft = LogDraft(
                status = LogStatus.WISHLIST,
                seasonNumber = 3,
                watchedAt = "2026-11-28T20:00:00+09:00"
            ),
            awaitSync = false
        )

        val shownWishlist = RevisitReminderNotifier.show(
            context = context,
            reminder = RevisitReminderApiClient.ReminderDto(
                deliveryId = "del-stale-wish",
                reminderType = "SERIES_CONTINUE",
                title = "더 베어 이어볼까요?",
                body = "마지막 시리즈 기록은 S3였어요.",
                deepLink = "https://ottline.app/title/$wishlistTitleId?source=android-revisit-reminder&reminder=series_continue"
            ),
            db = db
        )
        assertFalse(shownWishlist)
        assertNull(shadowOf(notificationManager).getNotification(RevisitReminderNotifier.NOTIFICATION_ID))
    }

    @Test
    fun revisitReminderWorker_flushesPendingDoneOutboxBeforePollingNextReminder() = runBlocking {
        prefs.saveAuth("user-2", "device-2", "PAIR-5678")
        val titleId = "33333333-3333-3333-3333-333333333333"
        val requestOrder = CopyOnWriteArrayList<String>()

        setOnline(false)
        repository.saveLogForTitle(
            rawTitle = Title(
                id = titleId,
                type = TitleType.SERIES,
                name = "오징어 게임",
                provider = Provider.TMDB,
                providerId = "93405"
            ),
            draft = LogDraft(
                status = LogStatus.DONE,
                seasonNumber = 2,
                episodeNumber = 7,
                watchedAt = "2026-11-29T20:00:00+09:00"
            ),
            awaitSync = false
        )
        assertTrue(db.outboxDao().getAll().isNotEmpty())

        setOnline(true)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requestOrder.add(path)
                return when {
                    path == "/api/sync/push" ->
                        MockResponse().setResponseCode(200).setBody("""{"accepted":[],"rejected":[]}""")
                    path.startsWith("/api/sync/pull") ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"serverTime":"2026-12-01T12:00:00Z","changes":{"logs":[],"titles":[]}}"""
                        )
                    path == "/api/android/notification-devices/bind" ->
                        MockResponse().setResponseCode(200).setBody("""{"bound":true,"revisitRemindersEnabled":true}""")
                    path == "/api/android/reminders/next" ->
                        MockResponse().setResponseCode(200).setBody("""{"reminder":null}""")
                    else -> MockResponse().setResponseCode(200).setBody("""{}""")
                }
            }
        }

        RevisitReminderWorker.runReminderPoll(context, repository, db)

        val pushIdx = requestOrder.indexOf("/api/sync/push")
        val nextIdx = requestOrder.indexOf("/api/android/reminders/next")
        assertTrue("Expected /api/sync/push to run before /api/android/reminders/next, order=$requestOrder", pushIdx in 0 until nextIdx)
        assertTrue(db.outboxDao().getAll().isEmpty())
    }

    @Test
    fun activeSeriesContinueNotification_postsInKoAndEn_andCancelsWhenSavedOrPulledAsDone() = runBlocking {
        prefs.saveAuth("user-3", "device-3", "PAIR-9012")
        val titleId = "44444444-4444-4444-4444-444444444444"
        val logId = "55555555-5555-5555-5555-555555555555"

        db.titleDao().upsert(
            TitleEntity(
                id = titleId,
                type = "series",
                name = "Severance",
                provider = "TMDB",
                providerId = "95396",
                updatedAt = "2026-11-28T10:00:00Z"
            )
        )
        db.watchLogDao().upsert(
            WatchLogEntity(
                id = logId,
                titleId = titleId,
                status = LogStatus.IN_PROGRESS.name,
                seasonNumber = 2,
                episodeNumber = 3,
                syncStatus = "synced",
                watchedAt = "2026-11-28T10:00:00Z",
                createdAt = "2026-11-28T10:00:00Z",
                updatedAt = "2026-11-28T10:00:00Z"
            )
        )

        // 1. KO notification posts for active IN_PROGRESS series
        prefs.setLocale("ko")
        val shownKo = RevisitReminderNotifier.show(
            context = context,
            reminder = RevisitReminderApiClient.ReminderDto(
                deliveryId = "del-ko-1",
                reminderType = "SERIES_CONTINUE",
                title = "Severance 이어볼까요?",
                body = "마지막 시리즈 기록은 S2 · E3였어요.",
                deepLink = "https://ottline.app/title/$titleId?source=android-revisit-reminder&reminder=series_continue"
            ),
            db = db
        )
        assertTrue(shownKo)
        assertNotNull(shadowOf(notificationManager).getNotification(RevisitReminderNotifier.NOTIFICATION_ID))

        // Local save transitioning status -> DONE cancels the sitting notification immediately
        setOnline(false)
        repository.saveLogForTitle(
            rawTitle = Title(
                id = titleId,
                type = TitleType.SERIES,
                name = "Severance",
                provider = Provider.TMDB,
                providerId = "95396"
            ),
            draft = LogDraft(
                status = LogStatus.DONE,
                seasonNumber = 2,
                episodeNumber = 10,
                watchedAt = "2026-12-01T10:00:00Z"
            ),
            awaitSync = false,
            existingLogId = logId
        )
        assertNull(shadowOf(notificationManager).getNotification(RevisitReminderNotifier.NOTIFICATION_ID))

        // 2. EN notification posts while IN_PROGRESS, then remote sync pull updates it to DONE -> cancels notification
        db.outboxDao().clearAll()
        db.watchLogDao().upsert(
            WatchLogEntity(
                id = logId,
                titleId = titleId,
                status = LogStatus.IN_PROGRESS.name,
                seasonNumber = 2,
                episodeNumber = 4,
                syncStatus = "synced",
                watchedAt = "2026-11-28T10:00:00Z",
                createdAt = "2026-11-28T10:00:00Z",
                updatedAt = "2026-11-28T10:00:00Z"
            )
        )
        prefs.setLocale("en")
        val shownEn = RevisitReminderNotifier.show(
            context = context,
            reminder = RevisitReminderApiClient.ReminderDto(
                deliveryId = "del-en-1",
                reminderType = "SERIES_CONTINUE",
                title = "Continue Severance?",
                body = "Your last series note was S2 · E4.",
                deepLink = "https://ottline.app/title/$titleId?source=android-revisit-reminder&reminder=series_continue"
            ),
            db = db
        )
        assertTrue(shownEn)
        assertNotNull(shadowOf(notificationManager).getNotification(RevisitReminderNotifier.NOTIFICATION_ID))

        setOnline(true)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "serverTime": "2026-12-01T14:00:00Z",
                          "changes": {
                            "titles": [
                              {"id":"$titleId","type":"series","name":"Severance","provider":"TMDB","providerId":"95396","updatedAt":"2026-12-01T13:00:00Z"}
                            ],
                            "logs": [
                              {"id":"$logId","titleId":"$titleId","status":"DONE","seasonNumber":2,"episodeNumber":10,"watchedAt":"2026-12-01T13:00:00Z","createdAt":"2026-11-28T10:00:00Z","updatedAt":"2026-12-01T13:00:00Z"}
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(200).setBody("""{}""")
                }
            }
        }

        repository.syncOutbox()
        assertNull(shadowOf(notificationManager).getNotification(RevisitReminderNotifier.NOTIFICATION_ID))
    }

    @Test
    fun weeklyRecapNotification_isNotCancelledWhenSavingDoneSeriesLog() = runBlocking {
        val titleId = "66666666-6666-6666-6666-666666666666"
        val shown = RevisitReminderNotifier.show(
            context = context,
            reminder = RevisitReminderApiClient.ReminderDto(
                deliveryId = "del-weekly-1",
                reminderType = "WEEKLY_RECAP",
                title = "지난주 기록을 돌아볼 시간이에요",
                body = "지난주 남긴 3개의 기록을 한 번에 모아보세요.",
                deepLink = "https://ottline.app/me/report?source=android-revisit-reminder&reminder=weekly_recap"
            ),
            db = db
        )
        assertTrue(shown)
        assertNotNull(shadowOf(notificationManager).getNotification(RevisitReminderNotifier.NOTIFICATION_ID))

        setOnline(false)
        repository.saveLogForTitle(
            rawTitle = Title(id = titleId, type = TitleType.SERIES, name = "폭싹 속았수다"),
            draft = LogDraft(
                status = LogStatus.DONE,
                seasonNumber = 1,
                episodeNumber = 16,
                watchedAt = "2026-12-01T10:00:00+09:00"
            ),
            awaitSync = false
        )

        assertNotNull(shadowOf(notificationManager).getNotification(RevisitReminderNotifier.NOTIFICATION_ID))
    }

    @Test
    fun personalReportBuilder_supersedesOlderInProgressSeriesWithNewerDoneLog() {
        val seriesTitle = Title(
            id = "77777777-7777-7777-7777-777777777777",
            type = TitleType.SERIES,
            name = "오징어 게임",
            provider = Provider.TMDB,
            providerId = "93405"
        )
        val olderInProgress = WatchLog(
            id = "log-old",
            title = seriesTitle,
            status = LogStatus.IN_PROGRESS,
            seasonNumber = 2,
            episodeNumber = 3,
            watchedAt = "2026-11-28T20:00:00+09:00",
            createdAt = "2026-11-28T20:00:00+09:00",
            updatedAt = "2026-11-28T20:00:00+09:00"
        )
        val newerDone = WatchLog(
            id = "log-new",
            title = seriesTitle,
            status = LogStatus.DONE,
            seasonNumber = 2,
            episodeNumber = 7,
            watchedAt = "2026-12-01T20:00:00+09:00",
            createdAt = "2026-12-01T20:00:00+09:00",
            updatedAt = "2026-12-01T20:00:00+09:00"
        )

        val report = PersonalReportBuilder.build(
            logs = listOf(olderInProgress, newerDone),
            today = LocalDate.of(2026, 12, 3)
        )
        assertNull(report.continueSeriesTitleId)
        assertNull(report.continueSeriesTitle)
        assertEquals(2, report.totalLogs)
    }
}
