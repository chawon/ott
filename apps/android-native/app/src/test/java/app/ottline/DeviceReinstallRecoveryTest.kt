package app.ottline

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ottline.data.ColdStartRecoveryOutcome
import app.ottline.data.OttlineRepository
import app.ottline.data.RecoveryPromptError
import app.ottline.data.RecoveryPromptUiState
import app.ottline.data.SyncFailureReason
import app.ottline.data.SyncStatus
import app.ottline.data.UnverifiedAccountDeletionException
import app.ottline.data.local.AndroidRecoveryVault
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.BlockStoreGateway
import app.ottline.data.local.DeviceIdentityProofProvider
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.local.RecoveryCandidateSource
import app.ottline.data.remote.ApiException
import app.ottline.data.remote.OttlineApiClient
import app.ottline.domain.RecordDate
import app.ottline.model.LogDraft
import app.ottline.model.LogStatus
import app.ottline.model.Provider
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.ui.components.RecoveryPromptSheet
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.theme.LightOttlinePalette
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.theme.ottlineColorScheme
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.w3c.dom.Element

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w412dp-h915dp-xxhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class DeviceReinstallRecoveryTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var db: OttlineDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var api: OttlineApiClient
    private lateinit var gateway: FakeBlockStoreGateway
    private lateinit var identityProvider: FakeDeviceIdentityProofProvider
    private lateinit var vault: AndroidRecoveryVault
    private lateinit var repository: OttlineRepository
    private var packageTimestamps: Pair<Long, Long>? = 1_000L to 10_000L
    private val recordedRequests = CopyOnWriteArrayList<RecordedRequest>()

    @Before
    fun setUp() {
        recordedRequests.clear()
        packageTimestamps = 1_000L to 10_000L

        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                return MockResponse().setResponseCode(404)
            }
        }
        server.start()

        context = ApplicationProvider.getApplicationContext()
        setNetworkOnline(true)
        clearAllPrefs()

        val baseUrl = server.url("/").toString().trimEnd('/')
        RevisitReminderApiClient.apiBaseUrlOverride = baseUrl
        RevisitReminderApiClient.httpClientOverride = null

        gateway = FakeBlockStoreGateway()
        identityProvider = FakeDeviceIdentityProofProvider(
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            ssaid = "phone-a-ssaid-1234567890"
        )
        rebuildRepository(baseUrl)
    }

    @After
    fun tearDown() {
        setNetworkOnline(true)
        runBlocking { repository.awaitAnalyticsIdleForTest() }
        api.httpClient.connectionPool.evictAll()
        RevisitReminderApiClient.apiBaseUrlOverride = null
        RevisitReminderApiClient.httpClientOverride = null
        db.close()
        server.shutdown()
    }

    private fun clearAllPrefs() {
        listOf(
            "ottline.native_prefs",
            "ottline.revisit_reminder",
            "ottline.android_install",
            "ottline.android_install_token",
            "ottline.recommendations_v1"
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private fun rebuildRepository(
        baseUrl: String = server.url("/").toString().trimEnd('/'),
        keepDb: Boolean = false
    ) {
        if (::repository.isInitialized) {
            runBlocking { repository.awaitAnalyticsIdleForTest() }
        }
        if (::api.isInitialized) {
            api.httpClient.connectionPool.evictAll()
        }
        if (!keepDb) {
            if (::db.isInitialized && db.isOpen) {
                db.close()
            }
            db = Room.inMemoryDatabaseBuilder(context, OttlineDatabase::class.java)
                .setDriver(JdbcSqliteDriver())
                .allowMainThreadQueries()
                .build()
        }
        prefs = AppPreferences(context)
        prefs.setDebugApiBaseUrl(baseUrl)
        api = OttlineApiClient(prefs)
        vault = AndroidRecoveryVault(gateway = gateway, identityProvider = identityProvider)
        repository = OttlineRepository(
            appContext = context,
            db = db,
            prefs = prefs,
            api = api,
            scheduleBackgroundSync = {},
            recoveryVault = vault,
            packageTimestampsProvider = { packageTimestamps }
        )
    }

    private fun setNetworkOnline(online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = ShadowNetworkCapabilities.newInstance()
        if (online) {
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    private fun sampleTitle(id: String = "t-rec-1", name: String = "파묘") = Title(
        id = id,
        type = TitleType.MOVIE,
        name = name,
        year = 2024,
        provider = Provider.LOCAL,
        providerId = null
    )

    @Test
    fun blockStoreVault_neverStoresDeviceId_andGatesCloudWriteOnE2ee() = runBlocking {
        // 1. E2EE disabled -> writes account_local ONLY, skips account_cloud
        gateway.e2eeAvailable = false
        val outNoE2ee = vault.saveAccount(userId = "user-vault-1", pairingCode = "PAIR-V1")
        assertTrue(outNoE2ee.localStored)
        assertFalse(outNoE2ee.cloudStored)
        assertNotNull(gateway.rawBytes(AndroidRecoveryVault.KEY_ACCOUNT_LOCAL))
        assertNull(gateway.rawBytes(AndroidRecoveryVault.KEY_ACCOUNT_CLOUD))
        assertEquals(false, gateway.cloudFlags[AndroidRecoveryVault.KEY_ACCOUNT_LOCAL])

        // 2. E2EE enabled -> writes both account_local and account_cloud with ZERO deviceId
        gateway.e2eeAvailable = true
        val outWithE2ee = vault.saveAccount(userId = "user-vault-1", pairingCode = "PAIR-V1")
        assertTrue(outWithE2ee.localStored)
        assertTrue(outWithE2ee.cloudStored)
        assertEquals(true, gateway.cloudFlags[AndroidRecoveryVault.KEY_ACCOUNT_CLOUD])

        val localJson = gateway.rawBytes(AndroidRecoveryVault.KEY_ACCOUNT_LOCAL)!!.toString(Charsets.UTF_8)
        val cloudJson = gateway.rawBytes(AndroidRecoveryVault.KEY_ACCOUNT_CLOUD)!!.toString(Charsets.UTF_8)
        assertFalse(localJson.contains("deviceId", ignoreCase = true))
        assertFalse(cloudJson.contains("deviceId", ignoreCase = true))
        assertFalse(cloudJson.contains("restoreSecret", ignoreCase = true))
        assertNotNull(outWithE2ee.deviceBoundToken)
        assertEquals(43, outWithE2ee.deviceBoundToken!!.length)
    }

    @Test
    fun samePhoneReinstall_restoresSilentlyWhenTokenFound_andFallsBackToPromptWhenUnlinked() = runBlocking {
        var boundToken: String? = null
        var tokenFoundOnServer = true
        val pullPaths = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/android/notification-devices/bind" -> {
                        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                        boundToken = body["installToken"]?.jsonPrimitive?.content
                        MockResponse().setResponseCode(200).setBody("{}")
                    }
                    path == "/api/android/notification-devices/restore-session" -> {
                        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                        val reqToken = body["installToken"]?.jsonPrimitive?.content
                        if (tokenFoundOnServer && reqToken == boundToken) {
                            MockResponse().setResponseCode(200).setBody(
                                """{"found":true,"userId":"u-same-1","deviceId":"dev-phone-a","pairingCode":"SAME-1111","nickname":"동일기기"}"""
                            )
                        } else {
                            MockResponse().setResponseCode(200).setBody("""{"found":false}""")
                        }
                    }
                    path == "/api/auth/profile" -> MockResponse().setResponseCode(200)
                        .setBody("""{"userId":"u-same-1","nickname":"동일기기","pairingCode":"SAME-1111"}""")
                    path.startsWith("/api/sync/pull") -> {
                        pullPaths.add(path)
                        MockResponse().setResponseCode(200).setBody(
                            """{"serverTime":"2026-12-06T03:00:00Z","changes":{"titles":[{"id":"t-srv-1","type":"movie","name":"기생충"}],"logs":[{"id":"l-srv-1","titleId":"t-srv-1","status":"DONE","watchedAt":"2026-05-01T00:00:00Z","createdAt":"2026-05-01T00:00:00Z","updatedAt":"2026-05-01T00:00:00Z"}]}}"""
                        )
                    }
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Initial active install on Phone A -> backfill vault + bind token
        prefs.saveAuth("u-same-1", "dev-phone-a", "SAME-1111")
        repository.backfillVaultIfNeeded()
        assertNotNull(boundToken)
        // Confirm deviceId was NOT written into Block Store
        assertFalse(gateway.rawBytes(AndroidRecoveryVault.KEY_ACCOUNT_LOCAL)!!.toString(Charsets.UTF_8).contains("dev-phone-a"))

        // Simulate uninstall & reinstall on SAME Phone A (SharedPreferences & Room wiped; Block Store & SSAID survive)
        clearAllPrefs()
        rebuildRepository()
        val outcome = repository.runColdStartRecovery()

        assertEquals(ColdStartRecoveryOutcome.RESTORED_SAME_DEVICE, outcome)
        assertNull(repository.recoveryPromptState.value)
        assertEquals("u-same-1", prefs.current.userId)
        assertEquals("dev-phone-a", prefs.current.deviceId)
        assertEquals("2026-12-06T03:00:00Z", prefs.current.lastSyncAt)
        assertFalse(prefs.current.pendingFullPull)
        assertTrue(pullPaths.any { it == "/api/sync/pull" })
        assertEquals(1, repository.activeLogsFlow.first().size)
        assertEquals("기생충", repository.activeLogsFlow.first().first().title.name)
        assertFalse(recordedRequests.any { it.path == "/api/auth/pair" })

        // Now simulate same-phone reinstall after device was unlinked remotely (`found=false`)
        tokenFoundOnServer = false
        clearAllPrefs()
        rebuildRepository()
        val unlinkedOutcome = repository.runColdStartRecovery()
        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, unlinkedOutcome)
        assertNotNull(repository.recoveryPromptState.value)
        assertEquals("u-same-1", repository.recoveryPromptState.value?.userId)
        assertFalse(recordedRequests.any { it.path == "/api/auth/pair" })
    }

    @Test
    fun d2dTransferCloudRestoreAndApi25_showOneTimePromptAndPairWithOldUserIdNull() = runBlocking {
        // Seed Block Store on Phone A
        vault.saveAccount("u-move-1", "MOVE-2222")

        // Simulate D2D transfer onto Phone B (different SSAID, account_local transferred, prefs/Room fresh)
        identityProvider.ssaid = "phone-b-ssaid-9999999999"
        clearAllPrefs()
        rebuildRepository()

        val pairBodies = CopyOnWriteArrayList<String>()
        val pushCount = CopyOnWriteArrayList<String>()
        val pullPaths = CopyOnWriteArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/pair" -> {
                        pairBodies.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200).setBody(
                            """{"userId":"u-move-1","deviceId":"dev-phone-b-new","pairingCode":"MOVE-2222"}"""
                        )
                    }
                    path == "/api/auth/profile" -> MockResponse().setResponseCode(200)
                        .setBody("""{"userId":"u-move-1","nickname":"새기기","pairingCode":"MOVE-2222"}""")
                    path == "/api/sync/push" -> {
                        pushCount.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200).setBody("""{"accepted":["l-pre"],"rejected":[]}""")
                    }
                    path.startsWith("/api/sync/pull") -> {
                        pullPaths.add(path)
                        MockResponse().setResponseCode(200)
                            .setBody("""{"serverTime":"2026-12-06T04:00:00Z","changes":{"titles":[],"logs":[]}}""")
                    }
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    path.startsWith("/api/android/") -> MockResponse().setResponseCode(200).setBody("{}")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val d2dOutcome = repository.runColdStartRecovery()
        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, d2dOutcome)
        assertEquals(RecoveryCandidateSource.D2D_LOCAL, repository.recoveryPromptState.value?.source)
        assertTrue(pairBodies.isEmpty())
        assertNull(prefs.current.deviceId)

        // Add a local pre-prompt record while offline so outbox is preserved & pushed on confirm
        setNetworkOnline(false)
        repository.saveLogForTitle(
            rawTitle = sampleTitle("t-pre-1", "오프라인 사전 기록"),
            draft = LogDraft(status = LogStatus.DONE, watchedAt = RecordDate.nowIso()),
            awaitSync = false
        )
        assertEquals(1, db.outboxDao().getAll().size)

        // User confirms restore online -> MUST call /api/auth/pair with oldUserId = null!
        setNetworkOnline(true)
        assertTrue(repository.confirmAccountRecovery())
        assertEquals(1, pairBodies.size)
        val pairJson = Json.parseToJsonElement(pairBodies.first()).jsonObject
        assertEquals("MOVE-2222", pairJson["code"]?.jsonPrimitive?.content)
        assertNull(pairJson["oldUserId"])
        assertEquals("u-move-1", prefs.current.userId)
        assertEquals("dev-phone-b-new", prefs.current.deviceId)
        assertNull(repository.recoveryPromptState.value)
        assertEquals(1, pushCount.size)
        assertTrue(pullPaths.any { it == "/api/sync/pull" })
        assertFalse(prefs.current.pendingFullPull)

        // Cloud-only restore (no account_local) -> also shows 1-time prompt
        gateway.deleteKeys(listOf(AndroidRecoveryVault.KEY_ACCOUNT_LOCAL))
        clearAllPrefs()
        rebuildRepository()
        val cloudOutcome = repository.runColdStartRecovery()
        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, cloudOutcome)
        assertEquals(RecoveryCandidateSource.CLOUD_BACKUP, repository.recoveryPromptState.value?.source)

        // API 25 (no SSAID) -> NEVER silent-restores, always prompts
        identityProvider.sdkInt = Build.VERSION_CODES.N_MR1
        identityProvider.ssaid = null
        vault.saveAccount("u-api25", "API25-3333")
        clearAllPrefs()
        rebuildRepository()
        val api25Outcome = repository.runColdStartRecovery()
        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, api25Outcome)
        assertEquals(RecoveryCandidateSource.LEGACY_PRE_26, repository.recoveryPromptState.value?.source)
    }

    @Test
    fun offlineSameDeviceReinstall_blocksRegisterKeepsOutboxAndSyncsOnReconnect() = runBlocking {
        var boundToken: String? = null
        val registerCalls = CopyOnWriteArrayList<RecordedRequest>()
        val pushBodies = CopyOnWriteArrayList<String>()
        val pullPaths = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/register" -> {
                        registerCalls.add(request)
                        MockResponse().setResponseCode(200)
                            .setBody("""{"userId":"u-orphan","deviceId":"d-orphan","pairingCode":"ORPH-0000"}""")
                    }
                    path == "/api/android/notification-devices/bind" -> {
                        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                        boundToken = body["installToken"]?.jsonPrimitive?.content
                        MockResponse().setResponseCode(200).setBody("{}")
                    }
                    path == "/api/android/notification-devices/restore-session" -> {
                        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                        val reqToken = body["installToken"]?.jsonPrimitive?.content
                        if (reqToken == boundToken) {
                            MockResponse().setResponseCode(200).setBody(
                                """{"found":true,"userId":"u-off-1","deviceId":"dev-off-a","pairingCode":"OFF-1234"}"""
                            )
                        } else {
                            MockResponse().setResponseCode(200).setBody("""{"found":false}""")
                        }
                    }
                    path == "/api/auth/profile" -> MockResponse().setResponseCode(200)
                        .setBody("""{"userId":"u-off-1","nickname":"오프라인유저","pairingCode":"OFF-1234"}""")
                    path == "/api/sync/push" -> {
                        pushBodies.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200).setBody("""{"accepted":[],"rejected":[]}""")
                    }
                    path.startsWith("/api/sync/pull") -> {
                        pullPaths.add(path)
                        MockResponse().setResponseCode(200).setBody(
                            """{"serverTime":"2026-12-06T05:00:00Z","changes":{"titles":[{"id":"t-old-srv","type":"book","name":"기존 서버 책"}],"logs":[{"id":"l-old-srv","titleId":"t-old-srv","status":"DONE","watchedAt":"2026-04-01T00:00:00Z","createdAt":"2026-04-01T00:00:00Z","updatedAt":"2026-04-01T00:00:00Z"}]}}"""
                        )
                    }
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Bind vault on Phone A before uninstall
        prefs.saveAuth("u-off-1", "dev-off-a", "OFF-1234")
        repository.backfillVaultIfNeeded()
        assertNotNull(boundToken)

        // Reinstall on Phone A while OFFLINE
        clearAllPrefs()
        rebuildRepository()
        setNetworkOnline(false)

        val offlineOutcome = repository.runColdStartRecovery()
        assertEquals(ColdStartRecoveryOutcome.PENDING_OFFLINE_RESTORE, offlineOutcome)
        assertEquals("u-off-1", prefs.current.pendingSameDeviceRestoreUserId)
        assertTrue(prefs.current.pendingFullPull)

        // User saves a new offline record -> stays in outbox, NEVER calls /api/auth/register
        repository.saveLogForTitle(
            rawTitle = sampleTitle("t-off-new", "오프라인 신기록"),
            draft = LogDraft(status = LogStatus.DONE, watchedAt = RecordDate.nowIso()),
            awaitSync = false
        )
        val authAttempt = runCatching { repository.ensureAuthenticated() }
        assertTrue(authAttempt.isFailure)
        assertTrue(registerCalls.isEmpty())
        assertEquals(1, db.outboxDao().getAll().size)

        // Network returns -> syncOutbox resolves pending restore, pushes offline outbox, full pulls since=null
        setNetworkOnline(true)
        val syncState = repository.syncOutbox()
        assertEquals(SyncStatus.IDLE, syncState.status)
        assertTrue(registerCalls.isEmpty())
        assertEquals("u-off-1", prefs.current.userId)
        assertEquals("dev-off-a", prefs.current.deviceId)
        assertNull(prefs.current.pendingSameDeviceRestoreUserId)
        assertFalse(prefs.current.pendingFullPull)
        assertEquals(1, pushBodies.size)
        assertTrue(pullPaths.any { it == "/api/sync/pull" })
        assertEquals(2, repository.activeLogsFlow.first().size)
    }

    @Test
    fun startFresh_deletesLocalOnlyPreservesCloudAndPreventsCloudOverwrite() = runBlocking {
        vault.saveAccount("u-cloud-owner", "CLOUD-9999")
        // Simulate new device receiving cloud backup
        identityProvider.ssaid = "phone-new-ssaid"
        clearAllPrefs()
        rebuildRepository()

        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, repository.runColdStartRecovery())
        repository.dismissAccountRecoveryPrompt()

        assertNull(repository.recoveryPromptState.value)
        assertNull(vault.readLocalPayload())
        assertEquals("u-cloud-owner", vault.readCloudPayload()?.userId)
        assertEquals("u-cloud-owner", prefs.current.dismissedCloudUserId)

        // Next cold start does NOT re-prompt for dismissed cloud user
        assertEquals(ColdStartRecoveryOutcome.NONE, repository.runColdStartRecovery())
        assertNull(repository.recoveryPromptState.value)

        // Creating a fresh account on this device MUST NOT overwrite the preserved cloud vault!
        vault.saveAccount(
            userId = "u-fresh-user",
            pairingCode = "FRESH-1111",
            dismissedCloudUserId = prefs.current.dismissedCloudUserId
        )
        assertEquals("u-fresh-user", vault.readLocalPayload()?.userId)
        assertEquals("u-cloud-owner", vault.readCloudPayload()?.userId)
    }

    @Test
    fun authRevoked401AndPair404_preserveLocalLogsOutboxAndCloudVault() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/pair" -> MockResponse().setResponseCode(404).setBody("""{"error":"not_found"}""")
                    path == "/api/auth/register" -> MockResponse().setResponseCode(200)
                        .setBody("""{"userId":"u-should-not-register","deviceId":"d-bad","pairingCode":"BAD"}""")
                    path.startsWith("/api/android/") -> MockResponse().setResponseCode(200).setBody("{}")
                    else -> MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}""")
                }
            }
        }

        prefs.saveAuth("u-rev-1", "dev-rev-1", "REV-1111")
        repository.backfillVaultIfNeeded()
        setNetworkOnline(false)
        repository.saveLogForTitle(
            rawTitle = sampleTitle("t-keep-rev", "보존될 기록"),
            draft = LogDraft(status = LogStatus.DONE, watchedAt = RecordDate.nowIso()),
            awaitSync = false
        )
        assertEquals(1, db.watchLogDao().getActiveLogs().size)
        assertEquals(1, db.outboxDao().getAll().size)

        // Trigger 401 revocation handling
        setNetworkOnline(true)
        repository.handleAuthRevoked()

        assertTrue(prefs.current.authRevokedReconnectPending)
        assertNull(prefs.current.deviceId)
        assertEquals("u-rev-1", prefs.current.userId)
        assertNull(vault.readLocalPayload())
        assertEquals("u-rev-1", vault.readCloudPayload()?.userId)
        // Local logs & outbox MUST survive 401!
        assertEquals(1, db.watchLogDao().getActiveLogs().size)
        assertEquals(1, db.outboxDao().getAll().size)
        assertEquals(SyncFailureReason.AUTH, repository.syncState.value.failure)

        // ensureAuthenticated MUST NOT auto-register while revoked!
        val authRes = runCatching { repository.ensureAuthenticated() }
        assertTrue(authRes.isFailure)
        assertFalse(recordedRequests.any { it.path == "/api/auth/register" })

        // Attempt confirm recovery when server returns 404 -> deletes account_local ONLY, keeps cloud & outbox!
        assertFalse(repository.confirmAccountRecovery())
        assertEquals(RecoveryPromptError.INVALID_CODE, repository.recoveryPromptState.value?.errorType)
        assertEquals("u-rev-1", vault.readCloudPayload()?.userId)
        assertEquals(1, db.watchLogDao().getActiveLogs().size)
        assertEquals(1, db.outboxDao().getAll().size)
    }

    @Test
    fun resetLocalDataPreservesCloud_andServerDeleteWipesStrictlyOn2xx() = runBlocking {
        var deleteStatusCode = 401
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/account" && request.method == "DELETE" ->
                        MockResponse().setResponseCode(deleteStatusCode)
                    path.startsWith("/api/android/") -> MockResponse().setResponseCode(200).setBody("{}")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        prefs.saveAuth("u-del-1", "dev-del-1", "DEL-1111")
        repository.backfillVaultIfNeeded()
        setNetworkOnline(false)
        repository.saveLogForTitle(
            rawTitle = sampleTitle("t-del-1", "삭제 테스트 작품"),
            draft = LogDraft(status = LogStatus.DONE, watchedAt = RecordDate.nowIso()),
            awaitSync = false
        )
        setNetworkOnline(true)

        // 1. DELETE returning 401/404/500 MUST throw and MUST NOT wipe local DB or account_cloud!
        for (code in listOf(401, 404, 500)) {
            prefs.saveAuth("u-del-1", "dev-del-1", "DEL-1111")
            deleteStatusCode = code
            val res = runCatching { repository.deleteServerAccountAndLocalData() }
            repository.awaitAnalyticsIdleForTest()
            assertTrue("Expected failure for HTTP $code", res.isFailure)
            assertTrue("Expected ApiException for HTTP $code but got ${res.exceptionOrNull()}", res.exceptionOrNull() is ApiException)
            assertEquals(1, db.watchLogDao().getActiveLogs().size)
            assertEquals("u-del-1", vault.readCloudPayload()?.userId)
            assertEquals("u-del-1", prefs.current.userId)
        }

        // 2. Local reset wipes Room & account_local ONLY, preserves account_cloud, suppresses auto-restore
        repository.resetLocalData()
        assertEquals(0, db.watchLogDao().getActiveLogs().size)
        assertNull(vault.readLocalPayload())
        assertEquals("u-del-1", vault.readCloudPayload()?.userId)
        assertTrue(prefs.current.localResetSuppressed)
        assertEquals(ColdStartRecoveryOutcome.NONE, repository.runColdStartRecovery())

        // 3. Re-auth and perform confirmed 204 DELETE -> wipes local + account_local + matching account_cloud!
        prefs.saveAuth("u-del-1", "dev-del-2", "DEL-1111")
        repository.backfillVaultIfNeeded()
        deleteStatusCode = 204
        repository.deleteServerAccountAndLocalData()
        assertNull(prefs.current.userId)
        assertNull(vault.readLocalPayload())
        assertNull(vault.readCloudPayload())
    }

    @Test
    fun legacyAutoBackupOnFreshInstallIsQuarantinedBeforeNetworkCall_andXmlRulesExcludeDbAndPrefs() = runBlocking {
        // Simulate legacy <= 2.0.8 Auto Backup arriving on brand-new phone (firstInstallTime == lastUpdateTime, no boundDeviceSsaid)
        packageTimestamps = 50_000L to 50_500L
        prefs.saveAuth("u-legacy-208", "dev-legacy-old", "LEG-2080")
        assertNull(prefs.current.boundDeviceSsaid)

        val outcome = repository.runColdStartRecovery()
        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, outcome)
        assertEquals(RecoveryCandidateSource.LEGACY_AUTOBACKUP, repository.recoveryPromptState.value?.source)
        assertEquals("u-legacy-208", repository.recoveryPromptState.value?.userId)
        assertEquals("LEG-2080", repository.recoveryPromptState.value?.pairingCode)
        assertNull(prefs.current.deviceId)
        // Old deviceId was NEVER sent over the network!
        assertTrue(recordedRequests.isEmpty())

        // Verify XML backup_rules.xml & data_extraction_rules.xml exclude Room DBs and native SharedPreferences
        val xmlDir = File("src/main/res/xml").takeIf { it.exists() }
            ?: File("app/src/main/res/xml")
        assertTrue("Expected res/xml directory at ${xmlDir.absolutePath}", xmlDir.exists())

        val factory = DocumentBuilderFactory.newInstance()
        val backupDoc = factory.newDocumentBuilder().parse(File(xmlDir, "backup_rules.xml"))
        val fullExcludes = collectExcludes(backupDoc.documentElement)
        assertTrue("database:ottline_v2.db" in fullExcludes)
        assertTrue("database:ottline_v2.db-wal" in fullExcludes)
        assertTrue("sharedpref:ottline.native_prefs.xml" in fullExcludes)
        assertTrue("sharedpref:ottline.android_install.xml" in fullExcludes)

        val extractDoc = factory.newDocumentBuilder().parse(File(xmlDir, "data_extraction_rules.xml"))
        val cloudNodes = extractDoc.getElementsByTagName("cloud-backup")
        val d2dNodes = extractDoc.getElementsByTagName("device-transfer")
        assertEquals(1, cloudNodes.length)
        assertEquals(1, d2dNodes.length)
        val cloudExcludes = collectExcludes(cloudNodes.item(0) as Element)
        val d2dExcludes = collectExcludes(d2dNodes.item(0) as Element)
        for (set in listOf(cloudExcludes, d2dExcludes)) {
            assertTrue("database:ottline_v2.db" in set)
            assertTrue("database:ottline_v2.db-wal" in set)
            assertTrue("database:ottline_v2.db-shm" in set)
            assertTrue("sharedpref:ottline.native_prefs.xml" in set)
            assertTrue("sharedpref:ottline.android_install.xml" in set)
        }
    }

    @Test
    fun legacyBackupKeepsHistoryAndQueuedEditsUntilTheOwnerChooses() = runBlocking {
        setNetworkOnline(false)
        prefs.saveAuth("legacy-owner", "transferred-device", null)
        val title = sampleTitle()
        for (note in listOf("First", "Edited")) {
            repository.saveLogForTitle(
                rawTitle = title,
                draft = LogDraft(status = LogStatus.DONE, note = note, watchedAt = RecordDate.nowIso()),
                awaitSync = true
            )
        }
        val before = db.watchLogDao().getActiveLogs().single()
        val revisions = db.watchLogHistoryDao().countAll()
        val queued = db.outboxDao().getAll().single()
        assertTrue(revisions > 0)
        packageTimestamps = 50_000L to 50_500L
        repeat(2) { launch ->
            rebuildRepository(keepDb = true)
            assertEquals(launch == 0, repository.quarantineRestoredBackupAtStartup())
            setNetworkOnline(true)
            repository.syncOutbox() // A scheduled worker can beat the first Activity.
            assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, repository.runColdStartRecovery())
            assertNull(prefs.current.deviceId)
            assertNull(prefs.current.userId)
            assertEquals("legacy-owner", repository.recoveryPromptState.value?.userId)
            assertEquals(RecoveryCandidateSource.LEGACY_AUTOBACKUP, repository.recoveryPromptState.value?.source)
            repository.openManualRecoveryLink()
            repository.dismissAccountRecoveryPrompt() // Ignore a stale second tap.
            repository.syncOutbox()
            assertEquals("legacy-owner", prefs.current.pendingConfirmationUserId)
            assertEquals(before, db.watchLogDao().getActiveLogs().single())
            assertEquals(revisions, db.watchLogHistoryDao().countAll())
            assertEquals(queued, db.outboxDao().getAll().single())
        }
        assertFalse(recordedRequests.any { it.path?.startsWith("/api/sync/") == true || it.path == "/api/auth/register" })
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                return if (request.path == "/api/auth/pair") MockResponse().setBody(
                    """{"userId":"other-owner","deviceId":"other-device","pairingCode":"OTHER123"}"""
                ) else MockResponse().setResponseCode(404)
            }
        }
        val mismatch = runCatching { repository.pairWithCode("OTHER123") }.exceptionOrNull()
        assertTrue(mismatch is java.io.IOException)
        assertEquals(1, recordedRequests.count { it.path == "/api/auth/pair" })
        assertNull(prefs.current.userId)
        assertEquals(queued, db.outboxDao().getAll().single())
        assertFalse(recordedRequests.any { it.path?.startsWith("/api/sync/") == true })
        rebuildRepository(keepDb = true)
        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, repository.runColdStartRecovery())
        repository.dismissAccountRecoveryPrompt()
        assertTrue(db.outboxDao().getAll().isEmpty())
        assertTrue(db.watchLogDao().getActiveLogs().isEmpty())
        assertEquals(0, db.watchLogHistoryDao().countAll())
        assertTrue(prefs.current.localResetSuppressed)
    }

    @Test
    fun legacyRecoveryWarnsAboutUnsyncedEditsInBothLanguages() {
        val locale = androidx.compose.runtime.mutableStateOf("ko")
        composeRule.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides locale.value
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    RecoveryPromptSheet(
                        state = RecoveryPromptUiState("legacy-owner", null, RecoveryCandidateSource.LEGACY_AUTOBACKUP),
                        onConfirmRestore = {}, onStartFresh = {}, onOpenManualLink = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("수정 내용이 지워져요", substring = true).assertIsDisplayed()
        composeRule.runOnIdle { locale.value = "en" }
        composeRule.onNodeWithText("unsynced edits", substring = true).assertIsDisplayed()
    }

    @Test
    fun recoveryPromptSheet_rendersKoreanAndEnglishCopyAndManualCodeFallback() {
        val restoredClicked = AtomicBoolean(false)
        val freshClicked = AtomicBoolean(false)

        composeRule.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides "ko"
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    RecoveryPromptSheet(
                        state = RecoveryPromptUiState(
                            userId = "u-ui-1",
                            pairingCode = "UI-1234",
                            source = RecoveryCandidateSource.CLOUD_BACKUP
                        ),
                        onConfirmRestore = { restoredClicked.set(true) },
                        onStartFresh = { freshClicked.set(true) },
                        onOpenManualLink = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("이전에 남긴 기록을 찾았어요").assertIsDisplayed()
        composeRule.onNodeWithText("기록 이어받기").assertIsDisplayed().performClick()
        assertTrue(restoredClicked.get())
        composeRule.onNodeWithText("새로 시작하기").assertIsDisplayed().performClick()
        assertTrue(freshClicked.get())
    }

    @Test
    fun recoveryPromptSheet_rendersEnglishCopyAndInvalidCodeManualEntry() {
        val manualClicked = AtomicBoolean(false)

        composeRule.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides "en"
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    RecoveryPromptSheet(
                        state = RecoveryPromptUiState(
                            userId = "u-ui-2",
                            pairingCode = "BAD-0000",
                            source = RecoveryCandidateSource.D2D_LOCAL,
                            errorType = RecoveryPromptError.INVALID_CODE
                        ),
                        onConfirmRestore = {},
                        onStartFresh = {},
                        onOpenManualLink = { manualClicked.set(true) }
                    )
                }
            }
        }

        composeRule.onNodeWithText("We found your previous records").assertIsDisplayed()
        composeRule.onNodeWithText("Start fresh").assertIsDisplayed()
        composeRule.onNodeWithText("Enter connection code").assertIsDisplayed().performClick()
        assertTrue(manualClicked.get())
    }

    @Test
    fun serverDeleteBeforeAccountVerified_throwsAndPreservesLocalLogsHistoryOutboxAndVault() = runBlocking {
        val deleteCalls = CopyOnWriteArrayList<RecordedRequest>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/account" && request.method == "DELETE" -> {
                        deleteCalls.add(request)
                        MockResponse().setResponseCode(204)
                    }
                    path.startsWith("/api/android/") -> MockResponse().setResponseCode(200).setBody("{}")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // 1. Offline same-device reinstall (pendingSameDeviceRestoreUserId != null, active userId == null)
        prefs.saveAuth("u-unverified-1", "dev-unverified-1", "UNV-1111")
        repository.backfillVaultIfNeeded()
        clearAllPrefs()
        rebuildRepository()
        setNetworkOnline(false)

        assertEquals(ColdStartRecoveryOutcome.PENDING_OFFLINE_RESTORE, repository.runColdStartRecovery())
        assertNull(prefs.current.userId)
        assertEquals("u-unverified-1", prefs.current.pendingSameDeviceRestoreUserId)

        // Save + edit a local log so watch_logs, watch_log_history, and outbox are all non-empty
        val title = sampleTitle("t-unv-1", "오프라인 미확인 삭제 보호")
        repository.saveLogForTitle(
            rawTitle = title,
            draft = LogDraft(status = LogStatus.IN_PROGRESS, note = "1차 메모", watchedAt = RecordDate.nowIso()),
            awaitSync = false
        )
        repository.saveLogForTitle(
            rawTitle = title,
            draft = LogDraft(status = LogStatus.DONE, rating = 4.5, note = "수정 메모", watchedAt = RecordDate.nowIso()),
            awaitSync = false
        )
        assertEquals(1, db.watchLogDao().getActiveLogs().size)
        assertTrue(db.watchLogHistoryDao().countAll() >= 1)
        assertEquals(1, db.outboxDao().getAll().size)

        val offlineDeleteRes = runCatching { repository.deleteServerAccountAndLocalData() }
        assertTrue(offlineDeleteRes.isFailure)
        assertTrue(offlineDeleteRes.exceptionOrNull() is UnverifiedAccountDeletionException)
        assertTrue(deleteCalls.isEmpty())
        assertEquals(1, db.watchLogDao().getActiveLogs().size)
        assertTrue(db.watchLogHistoryDao().countAll() >= 1)
        assertEquals(1, db.outboxDao().getAll().size)
        assertEquals("u-unverified-1", vault.readLocalPayload()?.userId)
        assertEquals("u-unverified-1", vault.readCloudPayload()?.userId)

        // 2. Unauthenticated local-only user (userId == null, deviceId == null) -> MUST NOT wipe local DB
        clearAllPrefs()
        rebuildRepository(keepDb = true)
        setNetworkOnline(true)
        val localOnlyDeleteRes = runCatching { repository.deleteServerAccountAndLocalData() }
        assertTrue(localOnlyDeleteRes.isFailure)
        assertTrue(localOnlyDeleteRes.exceptionOrNull() is UnverifiedAccountDeletionException)
        assertTrue(deleteCalls.isEmpty())
        assertEquals(1, db.watchLogDao().getActiveLogs().size)
        assertTrue(db.watchLogHistoryDao().countAll() >= 1)
        assertEquals(1, db.outboxDao().getAll().size)

        // 3. Revoked 401 session (deviceId == null, authRevokedReconnectPending == true) -> MUST NOT call DELETE or wipe
        prefs.saveAuth("u-unverified-1", "dev-unverified-1", "UNV-1111")
        repository.handleAuthRevoked()
        assertTrue(prefs.current.authRevokedReconnectPending)
        assertNull(prefs.current.deviceId)

        val revokedDeleteRes = runCatching { repository.deleteServerAccountAndLocalData() }
        assertTrue(revokedDeleteRes.isFailure)
        assertTrue(revokedDeleteRes.exceptionOrNull() is UnverifiedAccountDeletionException)
        assertTrue(deleteCalls.isEmpty())
        assertEquals(1, db.watchLogDao().getActiveLogs().size)
        assertTrue(db.watchLogHistoryDao().countAll() >= 1)
        assertEquals(1, db.outboxDao().getAll().size)
        assertEquals("u-unverified-1", vault.readCloudPayload()?.userId)
    }

    @Test
    fun newDevicePendingConfirmation_holdsRegisterAndPushAcrossSyncReconnectAndRestart_thenPushesOnceOnConfirm() = runBlocking {
        val registerCalls = CopyOnWriteArrayList<RecordedRequest>()
        val pairBodies = CopyOnWriteArrayList<String>()
        val pushRequests = CopyOnWriteArrayList<Pair<String?, String>>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/register" -> {
                        registerCalls.add(request)
                        MockResponse().setResponseCode(200)
                            .setBody("""{"userId":"u-orphan-new","deviceId":"d-orphan-new","pairingCode":"ORPH-9999"}""")
                    }
                    path == "/api/auth/pair" -> {
                        pairBodies.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200)
                            .setBody("""{"userId":"u-hold-1","deviceId":"dev-phone-b-hold","pairingCode":"HOLD-7777"}""")
                    }
                    path == "/api/auth/profile" -> MockResponse().setResponseCode(200)
                        .setBody("""{"userId":"u-hold-1","nickname":"유저B","pairingCode":"HOLD-7777"}""")
                    path == "/api/sync/push" -> {
                        pushRequests.add(request.getHeader("X-User-Id") to request.body.readUtf8())
                        MockResponse().setResponseCode(200).setBody("""{"accepted":[],"rejected":[]}""")
                    }
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200)
                        .setBody("""{"serverTime":"2026-12-06T08:00:00Z","changes":{"titles":[],"logs":[]}}""")
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    path.startsWith("/api/android/") -> MockResponse().setResponseCode(200).setBody("{}")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Seed Phone A vault, then simulate D2D transfer onto Phone B (different SSAID)
        vault.saveAccount("u-hold-1", "HOLD-7777")
        identityProvider.ssaid = "phone-b-hold-ssaid"
        clearAllPrefs()
        rebuildRepository()
        setNetworkOnline(true)

        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, repository.runColdStartRecovery())
        assertEquals(RecoveryCandidateSource.D2D_LOCAL, repository.recoveryPromptState.value?.source)

        // Online save + edit while prompt is open MUST hold /register and /sync/push
        val title = sampleTitle("t-hold-1", "선택 전 편집 작품")
        repository.saveLogForTitle(
            rawTitle = title,
            draft = LogDraft(status = LogStatus.IN_PROGRESS, note = "초안", watchedAt = RecordDate.nowIso()),
            awaitSync = true
        )
        repository.saveLogForTitle(
            rawTitle = title,
            draft = LogDraft(status = LogStatus.DONE, rating = 5.0, note = "완주 메모", watchedAt = RecordDate.nowIso()),
            awaitSync = true
        )
        assertTrue(registerCalls.isEmpty())
        assertTrue(pushRequests.isEmpty())
        assertEquals(1, db.outboxDao().getAll().size)

        // Network reconnect (offline -> online) + explicit syncOutbox MUST still hold
        setNetworkOnline(false)
        setNetworkOnline(true)
        assertEquals(SyncStatus.IDLE, repository.syncOutbox().status)
        assertTrue(registerCalls.isEmpty())
        assertTrue(pushRequests.isEmpty())
        assertTrue(runCatching { repository.ensureAuthenticated() }.isFailure)
        assertTrue(registerCalls.isEmpty())

        // App restart (keep Room DB & SharedPreferences, fresh repository instance) -> background sync before runColdStartRecovery
        rebuildRepository(keepDb = true)
        assertEquals(SyncStatus.IDLE, repository.syncOutbox().status)
        assertTrue(registerCalls.isEmpty())
        assertTrue(pushRequests.isEmpty())
        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, repository.runColdStartRecovery())
        assertEquals("u-hold-1", repository.recoveryPromptState.value?.userId)

        // User confirms "기록 이어받기" -> pairs ONCE with oldUserId=null and pushes held edit ONCE to u-hold-1
        assertTrue(repository.confirmAccountRecovery())
        assertTrue(registerCalls.isEmpty())
        assertEquals(1, pairBodies.size)
        val pairJson = Json.parseToJsonElement(pairBodies.first()).jsonObject
        assertEquals("HOLD-7777", pairJson["code"]?.jsonPrimitive?.content)
        assertNull(pairJson["oldUserId"])
        assertEquals(1, pushRequests.size)
        assertEquals("u-hold-1", pushRequests.first().first)
        assertEquals("dev-phone-b-hold", prefs.current.deviceId)
        assertEquals(0, db.outboxDao().getAll().size)
        assertNull(repository.recoveryPromptState.value)
    }

    @Test
    fun confirmAccountRecovery_gatesCompletionOnPushAndFullPullServerTime_andRetriesWithSameDeviceId() = runBlocking {
        var pushStatusCode = 500
        var pullMode = "missing_server_time"
        val pairCalls = CopyOnWriteArrayList<String>()
        val pushDeviceIds = CopyOnWriteArrayList<String?>()
        val pullDeviceIds = CopyOnWriteArrayList<String?>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/pair" -> {
                        pairCalls.add(request.body.readUtf8())
                        MockResponse().setResponseCode(200)
                            .setBody("""{"userId":"u-gate-1","deviceId":"dev-gate-b1","pairingCode":"GATE-8888"}""")
                    }
                    path == "/api/auth/profile" -> MockResponse().setResponseCode(200)
                        .setBody("""{"userId":"u-gate-1","nickname":"게이트유저","pairingCode":"GATE-8888"}""")
                    path == "/api/sync/push" -> {
                        pushDeviceIds.add(request.getHeader("X-Device-Id"))
                        if (pushStatusCode == 200) {
                            MockResponse().setResponseCode(200).setBody("""{"accepted":[],"rejected":[]}""")
                        } else {
                            MockResponse().setResponseCode(pushStatusCode).setBody("""{"error":"server_error"}""")
                        }
                    }
                    path.startsWith("/api/sync/pull") -> {
                        pullDeviceIds.add(request.getHeader("X-Device-Id"))
                        when (pullMode) {
                            "missing_server_time" -> MockResponse().setResponseCode(200)
                                .setBody("""{"changes":{"titles":[],"logs":[]}}""")
                            "valid" -> MockResponse().setResponseCode(200).setBody(
                                """{"serverTime":"2026-12-06T09:00:00Z","changes":{"titles":[{"id":"t-gate-srv","type":"movie","name":"서버 복구작"}],"logs":[{"id":"l-gate-srv","titleId":"t-gate-srv","status":"DONE","watchedAt":"2026-06-01T00:00:00Z","createdAt":"2026-06-01T00:00:00Z","updatedAt":"2026-06-01T00:00:00Z"}]}}"""
                            )
                            else -> MockResponse().setResponseCode(500).setBody("""{"error":"pull_failed"}""")
                        }
                    }
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    path.startsWith("/api/android/") -> MockResponse().setResponseCode(200).setBody("{}")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        vault.saveAccount("u-gate-1", "GATE-8888")
        identityProvider.ssaid = "phone-b-gate-ssaid"
        clearAllPrefs()
        rebuildRepository()
        setNetworkOnline(true)

        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, repository.runColdStartRecovery())
        repository.saveLogForTitle(
            rawTitle = sampleTitle("t-gate-local", "로컬 사전 기록"),
            draft = LogDraft(status = LogStatus.DONE, watchedAt = RecordDate.nowIso()),
            awaitSync = false
        )
        assertEquals(1, db.outboxDao().getAll().size)

        // Stage 1: pair succeeds (200), but outbox push fails (500) -> MUST NOT report completion
        assertFalse(repository.confirmAccountRecovery())
        assertEquals(1, pairCalls.size)
        assertEquals("dev-gate-b1", prefs.current.deviceId)
        assertTrue(prefs.current.pendingFullPull)
        assertTrue(prefs.current.pairedAwaitingFullSync)
        assertNull(prefs.current.lastSyncAt)
        val stage1Prompt = repository.recoveryPromptState.value
        assertNotNull(stage1Prompt)
        assertTrue(stage1Prompt!!.pairedAwaitingFullSync)
        assertEquals(RecoveryPromptError.NETWORK_OR_SERVER, stage1Prompt.errorType)
        assertEquals(1, db.outboxDao().getAll().size)
        assertTrue(pullDeviceIds.isEmpty())

        // Verify Retry UI copy renders "동기화 다시 시도" and "나중에 동기화"
        composeRule.setContent {
            CompositionLocalProvider(
                LocalOttlinePalette provides LightOttlinePalette,
                LocalAppLocale provides "ko"
            ) {
                MaterialTheme(colorScheme = ottlineColorScheme(false)) {
                    RecoveryPromptSheet(
                        state = stage1Prompt,
                        onConfirmRestore = {},
                        onStartFresh = {},
                        onOpenManualLink = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("동기화 다시 시도").assertIsDisplayed()
        composeRule.onNodeWithText("나중에 동기화").assertIsDisplayed()

        // Stage 2: retry pushes outbox (200), but pull lacks valid serverTime -> MUST keep retry state & NEVER re-call /pair
        pushStatusCode = 200
        pullMode = "missing_server_time"
        assertFalse(repository.confirmAccountRecovery())
        assertEquals(1, pairCalls.size)
        assertEquals("dev-gate-b1", prefs.current.deviceId)
        assertEquals(0, db.outboxDao().getAll().size)
        assertTrue(prefs.current.pendingFullPull)
        assertTrue(prefs.current.pairedAwaitingFullSync)
        assertNull(prefs.current.lastSyncAt)
        assertTrue(repository.recoveryPromptState.value?.pairedAwaitingFullSync == true)

        // Stage 3: user taps "나중에 동기화" -> hides sheet WITHOUT deleting account_local or resetting pairedAwaitingFullSync
        repository.dismissAccountRecoveryPrompt()
        assertNull(repository.recoveryPromptState.value)
        assertTrue(prefs.current.pairedAwaitingFullSync)
        assertTrue(prefs.current.pendingFullPull)
        assertNotNull(vault.readLocalPayload())

        // Subsequent reconnect syncOutbox() receives valid serverTime -> completes full pull on SAME deviceId
        pullMode = "valid"
        val finalSync = repository.syncOutbox()
        assertEquals(SyncStatus.IDLE, finalSync.status)
        assertEquals(1, pairCalls.size)
        assertEquals("dev-gate-b1", prefs.current.deviceId)
        assertTrue(pushDeviceIds.all { it == "dev-gate-b1" })
        assertTrue(pullDeviceIds.all { it == "dev-gate-b1" })
        assertFalse(prefs.current.pendingFullPull)
        assertFalse(prefs.current.pairedAwaitingFullSync)
        assertEquals("2026-12-06T09:00:00Z", prefs.current.lastSyncAt)
        assertNull(repository.recoveryPromptState.value)
        assertEquals(2, repository.activeLogsFlow.first().size)
    }

    @Test
    fun fullPullWithLargeGlobalCatalog_completesRapidlyAndRemapsLocalPreSyncTitle() = runBlocking {
        val catalogJson = buildString {
            append("""{"serverTime":"2026-12-08T12:45:40.127Z","changes":{"titles":[""")
            append("""{"id":"srv-hope-canonical","type":"movie","name":"호프","year":2026,"provider":"TMDB","providerId":"1058424"}""")
            for (i in 1 until 1500) {
                append(""",""")
                append("""{"id":"srv-cat-$i","type":"movie","name":"카탈로그 $i","year":2025,"provider":"TMDB","providerId":"900$i"}""")
            }
            append("""],"logs":[{"id":"srv-log-hope","titleId":"srv-hope-canonical","status":"DONE","watchedAt":"2026-12-08T12:00:00Z","createdAt":"2026-12-08T12:00:00Z","updatedAt":"2026-12-08T12:00:00Z"}]}}""")
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedRequests.add(request)
                val path = request.path.orEmpty()
                return when {
                    path == "/api/auth/pair" -> MockResponse().setResponseCode(200)
                        .setBody("""{"userId":"u-cat-1","deviceId":"dev-cat-b1","pairingCode":"CAT-1500"}""")
                    path == "/api/auth/profile" -> MockResponse().setResponseCode(200)
                        .setBody("""{"userId":"u-cat-1","nickname":"카탈로그유저","pairingCode":"CAT-1500"}""")
                    path == "/api/sync/push" -> MockResponse().setResponseCode(200)
                        .setBody("""{"accepted":[],"rejected":[]}""")
                    path.startsWith("/api/sync/pull") -> MockResponse().setResponseCode(200)
                        .setBody(catalogJson)
                    path == "/api/nalytic/events" -> MockResponse().setResponseCode(202)
                    path.startsWith("/api/android/") -> MockResponse().setResponseCode(200).setBody("{}")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        vault.saveAccount("u-cat-1", "CAT-1500")
        identityProvider.ssaid = "phone-b-cat-ssaid"
        clearAllPrefs()
        rebuildRepository()
        setNetworkOnline(true)

        assertEquals(ColdStartRecoveryOutcome.PROMPT_SHOWN, repository.runColdStartRecovery())
        // Save a local pre-confirm record for the same TMDB movie under a temporary local title ID
        repository.saveLogForTitle(
            rawTitle = Title(
                id = "local-temp-hope",
                type = TitleType.MOVIE,
                name = "호프",
                year = 2026,
                provider = Provider.TMDB,
                providerId = "1058424"
            ),
            draft = LogDraft(status = LogStatus.DONE, note = "로컬 선입력", watchedAt = RecordDate.nowIso()),
            awaitSync = false
        )
        assertEquals(1, db.titleDao().getAll().size)

        val startMs = System.currentTimeMillis()
        assertTrue(repository.confirmAccountRecovery())
        val elapsedMs = System.currentTimeMillis() - startMs

        assertTrue("Expected 1500-title full pull to finish in < 5000ms, took ${elapsedMs}ms", elapsedMs < 5_000L)
        assertEquals(1500, db.titleDao().getAll().size)
        assertNull(db.titleDao().getById("local-temp-hope"))
        assertNotNull(db.titleDao().getById("srv-hope-canonical"))
        assertFalse(prefs.current.pendingFullPull)
        assertEquals("2026-12-08T12:45:40.127Z", prefs.current.lastSyncAt)
        val activeLogs = repository.activeLogsFlow.first()
        assertEquals(1, activeLogs.size)
        assertEquals("srv-hope-canonical", activeLogs.first().title.id)
    }

    private fun collectExcludes(parent: Element): Set<String> {
        val out = mutableSetOf<String>()
        val list = parent.getElementsByTagName("exclude")
        for (i in 0 until list.length) {
            val el = list.item(i) as Element
            out.add("${el.getAttribute("domain")}:${el.getAttribute("path")}")
        }
        return out
    }
}

private class FakeBlockStoreGateway : BlockStoreGateway {
    var available: Boolean = true
    var e2eeAvailable: Boolean = true
    private val storage = ConcurrentHashMap<String, ByteArray>()
    val cloudFlags = ConcurrentHashMap<String, Boolean>()

    fun rawBytes(key: String): ByteArray? = storage[key]

    override suspend fun isAvailable(): Boolean = available

    override suspend fun isEndToEndEncryptionAvailable(): Boolean = available && e2eeAvailable

    override suspend fun readAll(): Map<String, ByteArray> {
        if (!available) return emptyMap()
        return storage.mapValues { it.value.copyOf() }
    }

    override suspend fun store(key: String, bytes: ByteArray, shouldBackupToCloud: Boolean): Boolean {
        if (!available) return false
        storage[key] = bytes.copyOf()
        cloudFlags[key] = shouldBackupToCloud
        return true
    }

    override suspend fun deleteKeys(keys: List<String>): Boolean {
        if (!available) return false
        for (k in keys) {
            storage.remove(k)
            cloudFlags.remove(k)
        }
        return true
    }
}

private class FakeDeviceIdentityProofProvider(
    override var sdkInt: Int,
    var ssaid: String?
) : DeviceIdentityProofProvider {
    override fun currentAppScopedSsaid(): String? =
        if (sdkInt >= Build.VERSION_CODES.O) ssaid else null
}
