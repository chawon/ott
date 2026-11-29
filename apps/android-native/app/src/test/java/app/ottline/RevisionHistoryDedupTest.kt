package app.ottline

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.OttlineRepository
import app.ottline.data.SyncStatus
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.local.TitleEntity
import app.ottline.data.local.WatchLogEntity
import app.ottline.data.local.WatchLogHistoryEntity
import app.ottline.data.remote.OttlineApiClient
import app.ottline.model.LogDraft
import app.ottline.model.LogStatus
import app.ottline.model.Provider
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.model.WatchLogHistory
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * Reproduces and verifies revision history (`남겨온 기록`) deduplication, legacy duplicate
 * self-healing, offline/failed-sync preservation, in-flight sync race recovery, and
 * cross-timezone ordering (Issue #201).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class RevisionHistoryDedupTest {

    private lateinit var server: MockWebServer
    private lateinit var db: OttlineDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var api: OttlineApiClient
    private lateinit var repository: OttlineRepository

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
        prefs.saveAuth("user-hist-1", "dev-hist-1", "PAIR-HIST")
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

    @Test
    fun titleDetailEditWithComment_doesNotDuplicateRevisionHistoryAfterSync() = runBlocking {
        val title = sampleMovieTitle("title-dedup-1")
        val logId = "log-dedup-1"
        val watchedIso = "2026-11-28T12:00:00+09:00"
        val initialServerRecordedAt = "2026-11-28T03:00:00Z"
        val editedServerRecordedAt = Instant.now().plusSeconds(1).atOffset(ZoneOffset.UTC)
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        seedSyncedLogWithServerHistory(
            title = title,
            logId = logId,
            watchedIso = watchedIso,
            initialRecordedAt = initialServerRecordedAt,
            initialNote = null
        )

        val pushedEdited = AtomicBoolean(false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/sync/push" -> {
                        val body = request.body.readUtf8()
                        if (body.contains("다듬기 코멘트")) {
                            pushedEdited.set(true)
                        }
                        MockResponse().setResponseCode(200).setBody("""{"accepted":["$logId"],"rejected":[]}""")
                    }
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200).setBody(
                        """{"serverTime":"$editedServerRecordedAt","changes":{"logs":[],"titles":[]}}"""
                    )
                    path.startsWith("/api/logs/$logId/history") -> {
                        val editedJson = if (pushedEdited.get()) {
                            """
                            {
                              "id": "server-hist-edited-1",
                              "logId": "$logId",
                              "recordedAt": "$editedServerRecordedAt",
                              "status": "DONE",
                              "rating": 5.0,
                              "note": "다듬기 코멘트",
                              "spoiler": false,
                              "watchedAt": "$watchedIso"
                            },
                            """.trimIndent()
                        } else {
                            ""
                        }
                        MockResponse().setResponseCode(200).setBody(
                            """
                            [
                              $editedJson
                              {
                                "id": "server-hist-init-1",
                                "logId": "$logId",
                                "recordedAt": "$initialServerRecordedAt",
                                "status": "DONE",
                                "rating": 5.0,
                                "spoiler": false,
                                "watchedAt": "$watchedIso"
                              }
                            ]
                            """.trimIndent()
                        )
                    }
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // User opens TitleDetail -> taps 다듬기 -> writes comment in 메모 -> saves
        repository.saveLogForTitle(
            rawTitle = title,
            draft = LogDraft(
                status = LogStatus.DONE,
                rating = 5.0,
                note = "다듬기 코멘트",
                watchedAt = watchedIso
            ),
            awaitSync = true,
            existingLogId = logId
        )

        // Room temporarily held the local: snapshot before TitleDetail reconciles with server history
        val preReconcile = repository.getLocalHistoryForLog(logId, 50)
        assertEquals(2, preReconcile.size)
        assertTrue(preReconcile.first().id.startsWith(OttlineRepository.LOCAL_HISTORY_ID_PREFIX))

        // TitleDetailScreen calls reconcileRemoteHistoryForLog after sync completes
        val reconciled = repository.reconcileRemoteHistoryForLog(logId, 50)
        val persisted = repository.getLocalHistoryForLog(logId, 50)

        assertEquals(2, reconciled.size)
        assertEquals(2, persisted.size)
        assertEquals(listOf("server-hist-edited-1", "server-hist-init-1"), reconciled.map { it.id })
        assertEquals(listOf("server-hist-edited-1", "server-hist-init-1"), persisted.map { it.id })
        assertEquals(1, persisted.count { it.note == "다듬기 코멘트" })
        assertFalse(persisted.any { it.id.startsWith(OttlineRepository.LOCAL_HISTORY_ID_PREFIX) })
    }

    @Test
    fun initialQuickRecordCreate_reconcilesToSingleServerRevision() = runBlocking {
        val title = sampleMovieTitle("title-new-1")
        val watchedIso = "2026-11-29T12:00:00+09:00"
        val serverRecordedAt = Instant.now().plusSeconds(1).atOffset(ZoneOffset.UTC)
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        var createdLogId = ""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/sync/push" -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"accepted":["$createdLogId"],"rejected":[]}""")
                    path.startsWith("/api/sync/pull") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"serverTime":"$serverRecordedAt","changes":{"logs":[],"titles":[]}}""")
                    path.startsWith("/api/logs/") && path.contains("/history") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            [
                              {
                                "id": "server-hist-only-1",
                                "logId": "$createdLogId",
                                "recordedAt": "$serverRecordedAt",
                                "status": "DONE",
                                "note": "첫 기록",
                                "spoiler": false,
                                "watchedAt": "$watchedIso"
                              }
                            ]
                            """.trimIndent()
                        )
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val saved = repository.saveLogForTitle(
            rawTitle = title,
            draft = LogDraft(status = LogStatus.DONE, note = "첫 기록", watchedAt = watchedIso),
            awaitSync = false
        )
        createdLogId = saved.id
        assertEquals(SyncStatus.IDLE, repository.syncOutbox().status)

        val reconciled = repository.reconcileRemoteHistoryForLog(createdLogId, 50)
        val persisted = repository.getLocalHistoryForLog(createdLogId, 50)

        assertEquals(1, reconciled.size)
        assertEquals(1, persisted.size)
        assertEquals("server-hist-only-1", persisted.single().id)
    }

    @Test
    fun legacyPre207UnprefixedDuplicateHistory_isSelfHealedOnSyncedReconcile() = runBlocking {
        val title = sampleMovieTitle("title-legacy-1")
        val logId = "log-legacy-1"
        val watchedIso = "2026-11-28T12:00:00+09:00"

        seedSyncedLogWithServerHistory(
            title = title,
            logId = logId,
            watchedIso = watchedIso,
            initialRecordedAt = "2026-11-28T03:00:00Z",
            initialNote = null
        )
        // Simulate legacy <= 2.0.6 device that persisted BOTH unprefixed client UUID and server UUID rows
        db.watchLogHistoryDao().upsertAll(
            listOf(
                WatchLogHistoryEntity(
                    id = "11111111-2222-3333-4444-555555555555",
                    logId = logId,
                    recordedAt = "2026-11-29T15:10:00+09:00",
                    status = "DONE",
                    rating = 5.0,
                    note = "기존 중복 메모",
                    watchedAt = watchedIso
                ),
                WatchLogHistoryEntity(
                    id = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
                    logId = logId,
                    recordedAt = "2026-11-29T06:10:01Z",
                    status = "DONE",
                    rating = 5.0,
                    note = "기존 중복 메모",
                    watchedAt = watchedIso
                )
            )
        )
        assertEquals(3, db.watchLogHistoryDao().getAllByLogId(logId).size)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return if (path.startsWith("/api/logs/$logId/history")) {
                    MockResponse().setResponseCode(200).setBody(
                        """
                        [
                          {
                            "id": "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
                            "logId": "$logId",
                            "recordedAt": "2026-11-29T06:10:01Z",
                            "status": "DONE",
                            "rating": 5.0,
                            "note": "기존 중복 메모",
                            "spoiler": false,
                            "watchedAt": "$watchedIso"
                          },
                          {
                            "id": "server-hist-init-1",
                            "logId": "$logId",
                            "recordedAt": "2026-11-28T03:00:00Z",
                            "status": "DONE",
                            "rating": 5.0,
                            "spoiler": false,
                            "watchedAt": "$watchedIso"
                          }
                        ]
                        """.trimIndent()
                    )
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }

        val reconciled = repository.reconcileRemoteHistoryForLog(logId, 50)
        val persisted = repository.getLocalHistoryForLog(logId, 50)

        assertEquals(2, reconciled.size)
        assertEquals(listOf("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", "server-hist-init-1"), persisted.map { it.id })
        assertEquals(1, persisted.count { it.note == "기존 중복 메모" })
    }

    @Test
    fun failedSyncEdit_preservesUnpushedLocalHistoryAndConvergesAfterRetry() = runBlocking {
        val title = sampleMovieTitle("title-offline-1")
        val logId = "log-offline-1"
        val watchedIso = "2026-11-28T12:00:00+09:00"
        val initialRecordedAt = "2026-11-28T03:00:00Z"

        seedSyncedLogWithServerHistory(
            title = title,
            logId = logId,
            watchedIso = watchedIso,
            initialRecordedAt = initialRecordedAt,
            initialNote = null
        )
        // Also seed an old already-synced legacy duplicate to verify it gets pruned even while a newer edit is failed
        db.watchLogHistoryDao().upsert(
            WatchLogHistoryEntity(
                id = "old-legacy-dup-uuid",
                logId = logId,
                recordedAt = "2026-11-28T12:00:00+09:00",
                status = "DONE",
                rating = 5.0,
                note = null,
                watchedAt = watchedIso
            )
        )

        val allowPushSuccess = AtomicBoolean(false)
        val pushedOk = AtomicBoolean(false)
        val serverEditedAt = Instant.now().plusSeconds(2).atOffset(ZoneOffset.UTC)
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/sync/push" -> {
                        if (!allowPushSuccess.get()) {
                            MockResponse().setResponseCode(502).setBody("Bad Gateway")
                        } else {
                            pushedOk.set(true)
                            MockResponse().setResponseCode(200).setBody("""{"accepted":["$logId"],"rejected":[]}""")
                        }
                    }
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200).setBody(
                        """{"serverTime":"$serverEditedAt","changes":{"logs":[],"titles":[]}}"""
                    )
                    path.startsWith("/api/logs/$logId/history") -> {
                        val edited = if (pushedOk.get()) {
                            """
                            {
                              "id": "server-hist-retry-1",
                              "logId": "$logId",
                              "recordedAt": "$serverEditedAt",
                              "status": "DONE",
                              "rating": 5.0,
                              "note": "오프라인 코멘트",
                              "spoiler": false,
                              "watchedAt": "$watchedIso"
                            },
                            """.trimIndent()
                        } else {
                            ""
                        }
                        MockResponse().setResponseCode(200).setBody(
                            """
                            [
                              $edited
                              {
                                "id": "server-hist-init-1",
                                "logId": "$logId",
                                "recordedAt": "$initialRecordedAt",
                                "status": "DONE",
                                "rating": 5.0,
                                "spoiler": false,
                                "watchedAt": "$watchedIso"
                              }
                            ]
                            """.trimIndent()
                        )
                    }
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Save edit while push returns 502
        repository.saveLogForTitle(
            rawTitle = title,
            draft = LogDraft(
                status = LogStatus.DONE,
                rating = 5.0,
                note = "오프라인 코멘트",
                watchedAt = watchedIso
            ),
            awaitSync = true,
            existingLogId = logId
        )
        assertEquals("failed", db.watchLogDao().getById(logId)?.syncStatus)

        // History refresh while edit is still failed must preserve the unpushed local edit AND drop old legacy dup
        val duringFailure = repository.reconcileRemoteHistoryForLog(logId, 50)
        assertEquals(2, duringFailure.size)
        assertEquals("오프라인 코멘트", duringFailure[0].note)
        assertTrue(duringFailure[0].id.startsWith(OttlineRepository.LOCAL_HISTORY_ID_PREFIX))
        assertEquals("server-hist-init-1", duringFailure[1].id)

        // Retry sync succeeds -> next reconcile replaces local: snapshot with authoritative server snapshot
        allowPushSuccess.set(true)
        assertEquals(SyncStatus.IDLE, repository.syncOutbox().status)
        assertEquals("synced", db.watchLogDao().getById(logId)?.syncStatus)

        val afterRetry = repository.reconcileRemoteHistoryForLog(logId, 50)
        val persisted = repository.getLocalHistoryForLog(logId, 50)
        assertEquals(2, afterRetry.size)
        assertEquals(listOf("server-hist-retry-1", "server-hist-init-1"), persisted.map { it.id })
        assertEquals(1, persisted.count { it.note == "오프라인 코멘트" })
    }

    @Test
    fun inFlightPushCompletingDuringHistoryFetch_refetchesAuthoritativeHistoryUnderClockSkew() = runBlocking {
        val title = sampleMovieTitle("title-race-1")
        val logId = "log-race-1"
        val watchedIso = "2026-11-28T12:00:00+09:00"
        val initialRecordedAt = "2026-11-28T03:00:00Z"
        // Simulate server clock 2 minutes behind client clock
        val skewedServerEditedAt = Instant.now().minusSeconds(120).atOffset(ZoneOffset.UTC)
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        seedSyncedLogWithServerHistory(
            title = title,
            logId = logId,
            watchedIso = watchedIso,
            initialRecordedAt = initialRecordedAt,
            initialNote = null
        )

        val historyCallCount = AtomicInteger(0)
        val firstHistoryEntered = CountDownLatch(1)
        val syncFinished = CountDownLatch(1)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/sync/push" -> {
                        // Hold in-flight push until first GET /history has started with pending outbox
                        firstHistoryEntered.await(5, TimeUnit.SECONDS)
                        MockResponse()
                            .setResponseCode(200)
                            .setBody("""{"accepted":["$logId"],"rejected":[]}""")
                    }
                    path.startsWith("/api/sync/pull") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"serverTime":"$skewedServerEditedAt","changes":{"logs":[],"titles":[]}}""")
                    path.startsWith("/api/logs/$logId/history") -> {
                        val n = historyCallCount.incrementAndGet()
                        if (n == 1) {
                            // Signal that first history fetch started while outbox was pending,
                            // wait until syncOutbox() completes concurrently, then return STALE pre-push list.
                            firstHistoryEntered.countDown()
                            syncFinished.await(5, TimeUnit.SECONDS)
                            MockResponse().setResponseCode(200).setBody(
                                """
                                [
                                  {
                                    "id": "server-hist-init-1",
                                    "logId": "$logId",
                                    "recordedAt": "$initialRecordedAt",
                                    "status": "DONE",
                                    "rating": 5.0,
                                    "spoiler": false,
                                    "watchedAt": "$watchedIso"
                                  }
                                ]
                                """.trimIndent()
                            )
                        } else {
                            // Second (automatic re-fetch) returns post-push authoritative server history
                            MockResponse().setResponseCode(200).setBody(
                                """
                                [
                                  {
                                    "id": "server-hist-race-edited",
                                    "logId": "$logId",
                                    "recordedAt": "$skewedServerEditedAt",
                                    "status": "DONE",
                                    "rating": 5.0,
                                    "note": "경합 중 코멘트",
                                    "spoiler": false,
                                    "watchedAt": "$watchedIso"
                                  },
                                  {
                                    "id": "server-hist-init-1",
                                    "logId": "$logId",
                                    "recordedAt": "$initialRecordedAt",
                                    "status": "DONE",
                                    "rating": 5.0,
                                    "spoiler": false,
                                    "watchedAt": "$watchedIso"
                                  }
                                ]
                                """.trimIndent()
                            )
                        }
                    }
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Write pending edit locally and trigger async background sync (blocked in /api/sync/push until history #1 starts)
        repository.saveLogForTitle(
            rawTitle = title,
            draft = LogDraft(
                status = LogStatus.DONE,
                rating = 5.0,
                note = "경합 중 코멘트",
                watchedAt = watchedIso
            ),
            awaitSync = false,
            existingLogId = logId
        )

        val reconcileJob = async(Dispatchers.IO) {
            repository.reconcileRemoteHistoryForLog(logId, 50)
        }
        assertTrue("First history fetch should start", firstHistoryEntered.await(5, TimeUnit.SECONDS))

        // While first history fetch is in-flight, syncOutbox finishes pushing and flips status to synced
        assertEquals(SyncStatus.IDLE, repository.syncOutbox().status)
        assertEquals("synced", db.watchLogDao().getById(logId)?.syncStatus)
        syncFinished.countDown()

        val result = reconcileJob.await()
        val persisted = repository.getLocalHistoryForLog(logId, 50)

        assertEquals(2, historyCallCount.get())
        assertEquals(2, result.size)
        assertEquals(listOf("server-hist-race-edited", "server-hist-init-1"), persisted.map { it.id })
        assertEquals(1, persisted.count { it.note == "경합 중 코멘트" })
    }

    @Test
    fun getLocalHistoryForLog_sortsByActualEpochAcrossMixedTimezoneOffsets() = runBlocking {
        val logId = "log-tz-1"
        val watchedIso = "2026-11-29T12:00:00+09:00"
        db.watchLogHistoryDao().upsertAll(
            listOf(
                WatchLogHistoryEntity(
                    id = "older-kst",
                    logId = logId,
                    recordedAt = "2026-11-29T15:39:00+09:00", // 06:39:00Z
                    status = "DONE",
                    note = "먼저 저장",
                    watchedAt = watchedIso
                ),
                WatchLogHistoryEntity(
                    id = "newer-utc",
                    logId = logId,
                    recordedAt = "2026-11-29T07:00:00Z", // 16:00:00+09:00 (21 minutes later)
                    status = "DONE",
                    note = "나중에 저장",
                    watchedAt = watchedIso
                )
            )
        )

        val ordered = repository.getLocalHistoryForLog(logId, 50)
        assertEquals(listOf("newer-utc", "older-kst"), ordered.map { it.id })
    }

    private fun sampleMovieTitle(id: String) = Title(
        id = id,
        type = TitleType.MOVIE,
        name = "인터스텔라",
        year = 2014,
        provider = Provider.TMDB,
        providerId = "157336"
    )

    private suspend fun seedSyncedLogWithServerHistory(
        title: Title,
        logId: String,
        watchedIso: String,
        initialRecordedAt: String,
        initialNote: String?
    ) {
        db.titleDao().upsert(TitleEntity.fromModel(title))
        db.watchLogDao().upsert(
            WatchLogEntity.fromModel(
                WatchLog(
                    id = logId,
                    title = title,
                    status = LogStatus.DONE,
                    rating = 5.0,
                    note = initialNote,
                    spoiler = false,
                    syncStatus = "synced",
                    updatedAt = initialRecordedAt,
                    watchedAt = watchedIso,
                    createdAt = initialRecordedAt
                )
            )
        )
        db.watchLogHistoryDao().upsert(
            WatchLogHistoryEntity.fromModel(
                WatchLogHistory(
                    id = "server-hist-init-1",
                    logId = logId,
                    recordedAt = initialRecordedAt,
                    status = LogStatus.DONE,
                    rating = 5.0,
                    note = initialNote,
                    spoiler = false,
                    watchedAt = watchedIso
                )
            )
        )
    }
}
