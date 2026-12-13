package app.ottline

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.SyncStatus
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.local.OutboxEntity
import app.ottline.data.local.TitleEntity
import app.ottline.data.local.WatchLogEntity
import app.ottline.data.remote.OttlineApiClient
import app.ottline.domain.RecordDate
import app.ottline.model.LogDraft
import app.ottline.model.LogStatus
import app.ottline.model.PersonaKey
import app.ottline.model.Provider
import app.ottline.model.RatingChangeIntent
import app.ottline.model.SyncLogUpsertPayload
import app.ottline.model.SyncPushRequest
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.ui.OttlineMainViewModel
import app.ottline.ui.QuickRecordDraftState
import app.ottline.ui.QuickRecordStage
import app.ottline.ui.components.RecordFeelingBadge
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import app.ottline.ui.layout.AdaptiveWindowMode
import app.ottline.ui.layout.LocalAdaptiveLayoutMetrics
import app.ottline.ui.screens.QuickRecordDialog
import app.ottline.ui.screens.QuickRecordRequest
import app.ottline.ui.theme.LightOttlinePalette
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.theme.ottlineColorScheme
import app.ottline.ui.util.CardExporter
import app.ottline.ui.util.ShareCardRatio
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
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
import org.junit.Assert.assertNotEquals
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

/**
 * Verifies Issue #276 (`docs/changes/feeling-score-and-csv-contract-2026-12-08.md`):
 * - `clearRating: true` vs omitted/unchanged wire payload distinction & legacy `4.5` preservation
 * - Offline clear -> follow-up note edit -> cold DB/repo restart -> idempotent retry -> pull sync
 * - Offline select -> edit preservation, clear -> re-select, and select -> clear transitions
 * - Existing Play Store DB & legacy Outbox preservation
 * - Compose UI (`RecordFeelingBadge`, `QuickRecordDialog` KO/EN) & ShareCard `4.5` / `3.0` boundaries
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h1200dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class FeelingSync276Test {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var tempDir: File
    private lateinit var db: OttlineDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var api: OttlineApiClient
    private lateinit var repository: OttlineRepository

    private val wireJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val sampleMovie = Title(
        id = "canon-title-276",
        type = TitleType.MOVIE,
        name = "헤어질 결심",
        year = 2022,
        provider = Provider.TMDB,
        providerId = "705996"
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(404)
        }
        server.start()

        context = ApplicationProvider.getApplicationContext()
        setOnline(true)

        context.getSharedPreferences("ottline.native_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ottline.revisit_reminder", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ottline.android_install", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ottline.android_install_token", Context.MODE_PRIVATE).edit().clear().commit()

        val baseUrl = server.url("/").toString().trimEnd('/')
        RevisitReminderApiClient.apiBaseUrlOverride = baseUrl
        RevisitReminderApiClient.httpClientOverride = null

        tempDir = createTempDirectory("ottline-276-").toFile()
        db = Room.inMemoryDatabaseBuilder(context, OttlineDatabase::class.java)
            .setDriver(JdbcSqliteDriver())
            .allowMainThreadQueries()
            .build()
        prefs = AppPreferences(context)
        prefs.setDebugApiBaseUrl(baseUrl)
        prefs.saveAuth("user-276", "dev-276", "PAIR-0276")
        api = OttlineApiClient(prefs)
        repository = OttlineRepository(
            appContext = context,
            db = db,
            prefs = prefs,
            api = api,
            scheduleBackgroundSync = {}
        )
    }

    private fun setOnline(online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = ShadowNetworkCapabilities.newInstance()
        if (online) {
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    private fun SemanticsNodeInteraction.scrollToIfNeeded(): SemanticsNodeInteraction =
        runCatching { performScrollTo() }.getOrElse { this }

    @After
    fun tearDown() {
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        api.httpClient.connectionPool.evictAll()
        RevisitReminderApiClient.apiBaseUrlOverride = null
        RevisitReminderApiClient.httpClientOverride = null
        db.close()
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun wireJsonSerialization_distinguishesUnchangedSetAndClearRating() {
        val basePayload = SyncLogUpsertPayload(
            titleId = "canon-title-276",
            status = LogStatus.DONE,
            watchedAt = "2026-12-08T12:00:00+09:00"
        )

        val unchangedJson = api.json.encodeToString(basePayload)
        assertFalse("UNCHANGED must omit rating: $unchangedJson", unchangedJson.contains("\"rating\""))
        assertFalse("UNCHANGED must omit clearRating: $unchangedJson", unchangedJson.contains("\"clearRating\""))

        val setJson = api.json.encodeToString(basePayload.copy(rating = 5.0, clearRating = null))
        assertTrue("SET must include rating: $setJson", setJson.contains("\"rating\":5.0"))
        assertFalse("SET must omit clearRating: $setJson", setJson.contains("\"clearRating\""))

        val clearJson = api.json.encodeToString(basePayload.copy(rating = null, clearRating = true))
        assertFalse("CLEAR must omit rating so Jackson sees null: $clearJson", clearJson.contains("\"rating\""))
        assertTrue("CLEAR must include clearRating:true: $clearJson", clearJson.contains("\"clearRating\":true"))
    }

    @Test
    fun unchangedEdit_preservesLegacy45RatingLocallyAndOmitsRatingFieldsOnWire() = runBlocking {
        db.titleDao().upsert(TitleEntity.fromModel(sampleMovie))
        val syncedLog = WatchLog(
            id = "log-legacy-45",
            title = sampleMovie,
            status = LogStatus.DONE,
            rating = 4.5,
            note = "초기 메모",
            syncStatus = "synced",
            updatedAt = "2026-12-08T10:00:00Z",
            watchedAt = "2026-12-08T12:00:00+09:00",
            createdAt = "2026-12-08T10:00:00Z"
        )
        db.watchLogDao().upsert(WatchLogEntity.fromModel(syncedLog))

        val pushedBodies = CopyOnWriteArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/sync/push" -> {
                        pushedBodies.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200)
                            .setBody("""{"accepted":["log-legacy-45"],"rejected":[]}""")
                    }
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "serverTime": "2026-12-12T10:00:00Z",
                          "changes": {
                            "titles": [],
                            "logs": [
                              {
                                "id": "log-legacy-45",
                                "titleId": "canon-title-276",
                                "status": "DONE",
                                "rating": 4.5,
                                "note": "메모만 다듬음",
                                "watchedAt": "2026-12-08T12:00:00+09:00",
                                "createdAt": "2026-12-08T10:00:00Z",
                                "updatedAt": "2026-12-12T10:00:00Z"
                              }
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val saved = repository.saveLogForTitle(
            rawTitle = sampleMovie,
            draft = LogDraft(
                status = LogStatus.DONE,
                rating = 4.5,
                ratingIntent = RatingChangeIntent.UNCHANGED,
                note = "메모만 다듬음",
                watchedAt = "2026-12-08T12:00:00+09:00"
            ),
            awaitSync = false,
            existingLogId = "log-legacy-45"
        )
        assertEquals(4.5, saved.rating!!, 0.0)

        val history = db.watchLogHistoryDao().getByLogId("log-legacy-45")
        assertEquals(1, history.size)
        assertEquals(4.5, history.first().rating!!, 0.0)

        val syncResult = repository.syncOutbox()
        assertEquals(SyncStatus.IDLE, syncResult.status)
        assertEquals(1, pushedBodies.size)
        val wireBody = pushedBodies.first()
        assertFalse("Unchanged edit must not send rating: $wireBody", wireBody.contains("\"rating\""))
        assertFalse("Unchanged edit must not send clearRating: $wireBody", wireBody.contains("\"clearRating\""))

        val afterPull = db.watchLogDao().getById("log-legacy-45")
        assertNotNull(afterPull)
        assertEquals(4.5, afterPull!!.rating!!, 0.0)
        assertEquals("synced", afterPull.syncStatus)
    }

    @Test
    fun offlineClearFollowedByNoteEditAndColdRestart_keepsClearRatingAcrossIdempotentRetryAndPull() = runBlocking {
        val dbFile = File(tempDir, "cold_restart_276.db")
        var fileDb = Room.databaseBuilder(context, OttlineDatabase::class.java, dbFile.absolutePath)
            .setDriver(JdbcSqliteDriver())
            .allowMainThreadQueries()
            .build()
        var fileRepo = OttlineRepository(
            appContext = context,
            db = fileDb,
            prefs = prefs,
            api = api,
            scheduleBackgroundSync = {}
        )

        try {
            fileDb.titleDao().upsert(TitleEntity.fromModel(sampleMovie))
            fileDb.watchLogDao().upsert(
                WatchLogEntity.fromModel(
                    WatchLog(
                        id = "log-clear-276",
                        title = sampleMovie,
                        status = LogStatus.DONE,
                        rating = 4.5,
                        note = "처음 느낌 있음",
                        syncStatus = "synced",
                        updatedAt = "2026-12-08T10:00:00Z",
                        watchedAt = "2026-12-08T12:00:00+09:00",
                        createdAt = "2026-12-08T10:00:00Z"
                    )
                )
            )

            // 1. Offline clear feeling while device is offline
            setOnline(false)
            val clearedLocal = fileRepo.saveLogForTitle(
                rawTitle = sampleMovie,
                draft = LogDraft(
                    status = LogStatus.DONE,
                    rating = null,
                    ratingIntent = RatingChangeIntent.CLEAR,
                    note = "처음 느낌 있음",
                    watchedAt = "2026-12-08T12:00:00+09:00"
                ),
                awaitSync = false,
                existingLogId = "log-clear-276"
            )
            assertNull(clearedLocal.rating)
            val afterClearOutbox = fileDb.outboxDao().getByTargetLogId("log-clear-276")!!
            assertTrue(afterClearOutbox.logChangeJson.contains("\"clearRating\":true"))
            assertFalse(afterClearOutbox.logChangeJson.contains("\"rating\""))
            val firstUpdatedAt = wireJson.decodeFromString<app.ottline.model.SyncLogChange>(
                afterClearOutbox.logChangeJson
            ).updatedAt

            // 2. Offline follow-up note edit (UNCHANGED feeling intent must keep clearRating = true)
            val editedLocal = fileRepo.saveLogForTitle(
                rawTitle = sampleMovie,
                draft = LogDraft(
                    status = LogStatus.DONE,
                    rating = null,
                    ratingIntent = RatingChangeIntent.UNCHANGED,
                    note = "느낌 지운 뒤 메모 추가",
                    watchedAt = "2026-12-08T12:00:00+09:00"
                ),
                awaitSync = false,
                existingLogId = "log-clear-276"
            )
            assertNull(editedLocal.rating)
            val afterEditOutbox = fileDb.outboxDao().getByTargetLogId("log-clear-276")!!
            assertTrue(afterEditOutbox.logChangeJson.contains("\"clearRating\":true"))
            assertFalse(afterEditOutbox.logChangeJson.contains("\"rating\""))
            val secondChange = wireJson.decodeFromString<app.ottline.model.SyncLogChange>(
                afterEditOutbox.logChangeJson
            )
            assertNotEquals(firstUpdatedAt, secondChange.updatedAt)

            val localHistory = fileDb.watchLogHistoryDao().getByLogId("log-clear-276")
            assertEquals(2, localHistory.size)
            assertNull(localHistory.first().rating)

            // 3. Simulate app cold restart by closing & reopening file-backed DB and repository
            fileRepo.awaitAnalyticsIdleForTest()
            fileDb.close()
            fileDb = Room.databaseBuilder(context, OttlineDatabase::class.java, dbFile.absolutePath)
                .setDriver(JdbcSqliteDriver())
                .allowMainThreadQueries()
                .build()
            val liveBaseUrl = server.url("/").toString().trimEnd('/')
            prefs.setDebugApiBaseUrl(liveBaseUrl)
            setOnline(true)
            fileRepo = OttlineRepository(
                appContext = context,
                db = fileDb,
                prefs = prefs,
                api = OttlineApiClient(prefs),
                scheduleBackgroundSync = {}
            )

            val reopenedOutbox = fileDb.outboxDao().getByTargetLogId("log-clear-276")!!
            assertEquals(afterEditOutbox.logChangeJson, reopenedOutbox.logChangeJson)

            // 4. First push fails/drops after receiving body; retry sends identical change & reconciles with pull
            val pushAttempts = AtomicInteger(0)
            val recordedPushRequests = CopyOnWriteArrayList<SyncPushRequest>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path == "/api/sync/push" -> {
                            val raw = request.body.readUtf8()
                            recordedPushRequests.add(wireJson.decodeFromString(raw))
                            if (pushAttempts.incrementAndGet() == 1) {
                                MockResponse().setResponseCode(500).setBody("""{"error":"transient"}""")
                            } else {
                                MockResponse().setResponseCode(200)
                                    .setBody("""{"accepted":["log-clear-276"],"rejected":[]}""")
                            }
                        }
                        path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "serverTime": "2026-12-12T10:05:00Z",
                              "changes": {
                                "titles": [],
                                "logs": [
                                  {
                                    "id": "log-clear-276",
                                    "titleId": "canon-title-276",
                                    "status": "DONE",
                                    "rating": null,
                                    "note": "느낌 지운 뒤 메모 추가",
                                    "watchedAt": "2026-12-08T12:00:00+09:00",
                                    "createdAt": "2026-12-08T10:00:00Z",
                                    "updatedAt": "${secondChange.updatedAt}"
                                  }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            val firstSync = fileRepo.syncOutbox()
            assertEquals(SyncStatus.FAILED, firstSync.status)
            assertNotNull(fileDb.outboxDao().getByTargetLogId("log-clear-276"))

            val retrySync = fileRepo.syncOutbox()
            assertEquals(SyncStatus.IDLE, retrySync.status)
            assertNull(fileDb.outboxDao().getByTargetLogId("log-clear-276"))

            assertEquals(2, recordedPushRequests.size)
            assertEquals(recordedPushRequests[0].changes.logs, recordedPushRequests[1].changes.logs)
            val sentLog = recordedPushRequests[1].changes.logs.single()
            assertEquals(secondChange.updatedAt, sentLog.updatedAt)
            assertNull(sentLog.payload!!.rating)
            assertEquals(true, sentLog.payload!!.clearRating)
            assertEquals("느낌 지운 뒤 메모 추가", sentLog.payload!!.note)

            val finalEntity = fileDb.watchLogDao().getById("log-clear-276")!!
            assertNull(finalEntity.rating)
            assertEquals("synced", finalEntity.syncStatus)
        } finally {
            fileRepo.awaitAnalyticsIdleForTest()
            fileDb.close()
        }
    }

    @Test
    fun offlineFeelingTransitions_coalesceAcrossSetClearAndPullProtection() = runBlocking {
        db.titleDao().upsert(TitleEntity.fromModel(sampleMovie))
        db.watchLogDao().upsert(
            WatchLogEntity.fromModel(
                WatchLog(
                    id = "log-trans-276",
                    title = sampleMovie,
                    status = LogStatus.DONE,
                    rating = 5.0,
                    note = "시작",
                    syncStatus = "synced",
                    updatedAt = "2026-12-08T08:00:00Z",
                    watchedAt = "2026-12-08T12:00:00+09:00",
                    createdAt = "2026-12-08T08:00:00Z"
                )
            )
        )

        // (a) SET(3.0) -> UNCHANGED memo edit keeps rating = 3.0 and clearRating = null (offline)
        setOnline(false)
        repository.saveLogForTitle(
            rawTitle = sampleMovie,
            draft = LogDraft(
                status = LogStatus.DONE,
                rating = 3.0,
                ratingIntent = RatingChangeIntent.SET,
                note = "선택됨",
                watchedAt = "2026-12-08T12:00:00+09:00"
            ),
            awaitSync = false,
            existingLogId = "log-trans-276"
        )
        repository.saveLogForTitle(
            rawTitle = sampleMovie,
            draft = LogDraft(
                status = LogStatus.DONE,
                rating = 3.0,
                ratingIntent = RatingChangeIntent.UNCHANGED,
                note = "선택 후 메모",
                watchedAt = "2026-12-08T12:00:00+09:00"
            ),
            awaitSync = false,
            existingLogId = "log-trans-276"
        )
        var outboxChange = wireJson.decodeFromString<app.ottline.model.SyncLogChange>(
            db.outboxDao().getByTargetLogId("log-trans-276")!!.logChangeJson
        )
        assertEquals(3.0, outboxChange.payload!!.rating!!, 0.0)
        assertNull(outboxChange.payload!!.clearRating)

        // (b) SET -> CLEAR replaces rating with clearRating = true
        repository.saveLogForTitle(
            rawTitle = sampleMovie,
            draft = LogDraft(
                status = LogStatus.DONE,
                rating = null,
                ratingIntent = RatingChangeIntent.CLEAR,
                note = "선택 후 지우기",
                watchedAt = "2026-12-08T12:00:00+09:00"
            ),
            awaitSync = false,
            existingLogId = "log-trans-276"
        )
        outboxChange = wireJson.decodeFromString(
            db.outboxDao().getByTargetLogId("log-trans-276")!!.logChangeJson
        )
        assertNull(outboxChange.payload!!.rating)
        assertEquals(true, outboxChange.payload!!.clearRating)

        // Incoming pull from stale server (still 5.0) must NOT clobber unsynced local cleared state
        setOnline(true)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/sync/push" -> MockResponse().setResponseCode(500)
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "serverTime": "2026-12-08T09:00:00Z",
                          "changes": {
                            "titles": [],
                            "logs": [
                              {
                                "id": "log-trans-276",
                                "titleId": "canon-title-276",
                                "status": "DONE",
                                "rating": 5.0,
                                "note": "구 서버 상태",
                                "watchedAt": "2026-12-08T12:00:00+09:00",
                                "createdAt": "2026-12-08T08:00:00Z",
                                "updatedAt": "2026-12-08T08:00:00Z"
                              }
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        repository.syncOutbox()
        assertNull(db.watchLogDao().getById("log-trans-276")!!.rating)

        // (c) CLEAR -> re-SELECT(5.0) removes clearRating and sets rating = 5.0
        setOnline(false)
        repository.saveLogForTitle(
            rawTitle = sampleMovie,
            draft = LogDraft(
                status = LogStatus.DONE,
                rating = 5.0,
                ratingIntent = RatingChangeIntent.SET,
                note = "지운 뒤 다시 선택",
                watchedAt = "2026-12-08T12:00:00+09:00"
            ),
            awaitSync = false,
            existingLogId = "log-trans-276"
        )
        outboxChange = wireJson.decodeFromString(
            db.outboxDao().getByTargetLogId("log-trans-276")!!.logChangeJson
        )
        assertEquals(5.0, outboxChange.payload!!.rating!!, 0.0)
        assertNull(outboxChange.payload!!.clearRating)
    }

    @Test
    fun legacyOutboxWithoutClearRatingField_deserializesAndSyncsWithoutLosingIdsOrPairing() = runBlocking {
        db.titleDao().upsert(TitleEntity.fromModel(sampleMovie))
        val legacyLog = WatchLog(
            id = "legacy-play-log-99",
            title = sampleMovie,
            status = LogStatus.DONE,
            rating = 4.5,
            note = "구버전 대기 메모",
            syncStatus = "pending",
            updatedAt = "2026-12-08T11:00:00Z",
            watchedAt = "2026-12-08T12:00:00+09:00",
            createdAt = "2026-12-08T11:00:00Z"
        )
        db.watchLogDao().upsert(WatchLogEntity.fromModel(legacyLog))
        db.outboxDao().upsert(
            OutboxEntity(
                id = "legacy-outbox-1",
                type = "update_log",
                targetLogId = "legacy-play-log-99",
                logChangeJson = """
                    {
                      "id": "legacy-play-log-99",
                      "op": "upsert",
                      "updatedAt": "2026-12-08T11:00:00Z",
                      "payload": {
                        "titleId": "canon-title-276",
                        "status": "DONE",
                        "rating": null,
                        "note": "구버전 대기 메모",
                        "origin": "LOG",
                        "spoiler": false,
                        "watchedAt": "2026-12-08T12:00:00+09:00"
                      }
                    }
                """.trimIndent(),
                createdAt = "2026-12-08T11:00:00Z"
            )
        )

        val pushed = CopyOnWriteArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/sync/push" -> {
                        pushed.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200)
                            .setBody("""{"accepted":["legacy-play-log-99"],"rejected":[]}""")
                    }
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200)
                        .setBody("""{"serverTime":"2026-12-08T11:05:00Z","changes":{"titles":[],"logs":[]}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val state = repository.syncOutbox()
        assertEquals(SyncStatus.IDLE, state.status)
        assertEquals(1, pushed.size)
        assertFalse(pushed.first().contains("\"clearRating\""))
        assertEquals("PAIR-0276", prefs.current.pairingCode)
        assertEquals("legacy-play-log-99", db.watchLogDao().getActiveLogs().single().id)
    }

    @Test
    fun recordFeelingBadge_koAndEnBoundaries_renderExactContractLabels() {
        val metrics = AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppLocale provides "ko",
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAdaptiveLayoutMetrics provides metrics
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    Column {
                        RecordFeelingBadge(rating = 4.5, titleType = TitleType.MOVIE)
                        RecordFeelingBadge(rating = 4.49, titleType = TitleType.BOOK)
                        RecordFeelingBadge(rating = 2.99, titleType = TitleType.MOVIE)
                        RecordFeelingBadge(rating = 5.01, titleType = TitleType.MOVIE)
                        CompositionLocalProvider(LocalAppLocale provides "en") {
                            Column {
                                RecordFeelingBadge(rating = 4.5, titleType = TitleType.BOOK)
                                RecordFeelingBadge(rating = 4.49, titleType = TitleType.MOVIE)
                                RecordFeelingBadge(rating = 2.99, titleType = TitleType.BOOK)
                                RecordFeelingBadge(rating = 0.0, titleType = TitleType.MOVIE)
                            }
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithText("최고예요").assertIsDisplayed()
        composeRule.onNodeWithText("무난해요").assertIsDisplayed()
        composeRule.onNodeWithText("아쉬워요").assertIsDisplayed()
        composeRule.onNodeWithText("Life-changing").assertIsDisplayed()
        composeRule.onNodeWithText("Worth watching").assertIsDisplayed()
        composeRule.onNodeWithText("Disappointing").assertIsDisplayed()
        composeRule.onNodeWithText("인생책").assertDoesNotExist()
        composeRule.onNodeWithText("Excellent").assertDoesNotExist()
    }

    @Test
    fun quickRecordDialog_koLegacy45IntentTransitionsAndShareCard() {
        val sample45 = WatchLog(
            id = "ui-log-45",
            title = sampleMovie,
            status = LogStatus.DONE,
            rating = 4.5,
            note = "화면 검증",
            watchedAt = "2026-12-08T12:00:00+09:00",
            createdAt = "2026-12-08T12:00:00+09:00"
        )
        val metrics = AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
        val mainVm = OttlineMainViewModel(SavedStateHandle())
        mainVm.openQuickRecord(QuickRecordRequest(existingLog = sample45))

        var lastDraft by mutableStateOf<QuickRecordDraftState?>(null)
        composeRule.setContent {
            var currentDraft by remember { mutableStateOf(mainVm.quickRecordDraft.value!!) }
            lastDraft = currentDraft
            CompositionLocalProvider(
                LocalAppLocale provides "ko",
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAdaptiveLayoutMetrics provides metrics
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    QuickRecordDialog(
                        draft = currentDraft,
                        onUpdateDraft = { transform ->
                            currentDraft = transform(currentDraft)
                            lastDraft = currentDraft
                        },
                        repository = repository,
                        nickname = "호수",
                        personaKey = null,
                        customVideoPlatforms = emptyList(),
                        customBookPlatforms = emptyList(),
                        onDismiss = {}
                    )
                }
            }
        }

        assertEquals(RatingChangeIntent.UNCHANGED, lastDraft!!.ratingIntent)

        // Legacy 4.5 notice & Clear feeling CTA visible
        composeRule.onNodeWithText("기존 기록 유지됨").scrollToIfNeeded().assertIsDisplayed()
        composeRule.onNodeWithText("느낌 선택 지우기").scrollToIfNeeded().assertIsDisplayed()

        // Tapping Clear feeling transitions intent to CLEAR and score to null
        composeRule.onNodeWithText("느낌 선택 지우기").scrollToIfNeeded().performClick()
        composeRule.waitForIdle()
        assertNull(lastDraft!!.feelingScore)
        assertEquals(RatingChangeIntent.CLEAR, lastDraft!!.ratingIntent)
        composeRule.onNodeWithText("기존 기록 유지됨").assertDoesNotExist()
        composeRule.onNodeWithText("느낌 선택 지우기").assertDoesNotExist()

        // Selecting preset sets score = 5.0 and intent = SET; tapping 5.0 again toggles CLEAR
        composeRule.onNodeWithText("최고예요").scrollToIfNeeded().performClick()
        composeRule.waitForIdle()
        assertEquals(5.0, lastDraft!!.feelingScore!!, 0.0)
        assertEquals(RatingChangeIntent.SET, lastDraft!!.ratingIntent)

        composeRule.onNodeWithText("최고예요").scrollToIfNeeded().performClick()
        composeRule.waitForIdle()
        assertNull(lastDraft!!.feelingScore)
        assertEquals(RatingChangeIntent.CLEAR, lastDraft!!.ratingIntent)

        // Share card rendering across boundary values succeeds without errors
        runBlocking {
            for (r in listOf(4.5, 4.49, 3.0, 2.99, null)) {
                val bmp = CardExporter.renderShareCardBitmap(
                    context = context,
                    log = sample45.copy(rating = r),
                    ratio = ShareCardRatio.FEED_4_5,
                    locale = "ko"
                )
                assertEquals(1080, bmp.width)
                assertEquals(1350, bmp.height)
            }
        }
    }

    @Test
    fun quickRecordDialog_enLegacy45ShowsLifeChangingAndClearFeeling() {
        val book45 = WatchLog(
            id = "ui-book-45",
            title = Title(
                id = "canon-book-276",
                type = TitleType.BOOK,
                name = "Vegetarian",
                year = 2007,
                provider = Provider.KAKAO,
                providerId = "9788936434595"
            ),
            status = LogStatus.DONE,
            rating = 4.5,
            watchedAt = "2026-12-08T12:00:00Z",
            createdAt = "2026-12-08T12:00:00Z"
        )
        val metrics = AdaptiveLayoutMetrics(AdaptiveWindowMode.COMPACT, 412)
        val mainVm = OttlineMainViewModel(SavedStateHandle())
        mainVm.openQuickRecord(QuickRecordRequest(existingLog = book45))

        var lastDraft by mutableStateOf<QuickRecordDraftState?>(null)
        composeRule.setContent {
            var currentDraft by remember { mutableStateOf(mainVm.quickRecordDraft.value!!) }
            lastDraft = currentDraft
            CompositionLocalProvider(
                LocalAppLocale provides "en",
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAdaptiveLayoutMetrics provides metrics
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    QuickRecordDialog(
                        draft = currentDraft,
                        onUpdateDraft = { transform ->
                            currentDraft = transform(currentDraft)
                            lastDraft = currentDraft
                        },
                        repository = repository,
                        nickname = "Lake",
                        personaKey = null,
                        customVideoPlatforms = emptyList(),
                        customBookPlatforms = emptyList(),
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Life-changing").scrollToIfNeeded().assertIsDisplayed()
        composeRule.onNodeWithText("Legacy feeling kept").scrollToIfNeeded().assertIsDisplayed()
        composeRule.onNodeWithText("Clear feeling").scrollToIfNeeded().assertIsDisplayed()

        composeRule.onNodeWithText("Clear feeling").scrollToIfNeeded().performClick()
        composeRule.waitForIdle()
        assertNull(lastDraft!!.feelingScore)
        assertEquals(RatingChangeIntent.CLEAR, lastDraft!!.ratingIntent)
    }
}
