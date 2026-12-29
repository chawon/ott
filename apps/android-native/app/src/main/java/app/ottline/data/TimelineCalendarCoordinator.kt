package app.ottline.data

import android.content.Context
import android.content.SharedPreferences
import app.ottline.BuildConfig
import app.ottline.data.local.AppPreferences
import app.ottline.data.local.OttlineDatabase
import app.ottline.data.remote.ApiException
import app.ottline.data.remote.CalendarEventSendOutcome
import app.ottline.data.remote.OttlineApiClient
import app.ottline.domain.CalendarLoadState
import app.ottline.domain.CalendarMedia
import app.ottline.domain.RecordDate
import app.ottline.domain.TimelineCalendarHelper
import app.ottline.model.LogStatus
import app.ottline.model.RecallEvaluationResponse
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.TrackAnalyticsEventRequest
import app.ottline.model.WatchLog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

class IncompleteCalendarReadException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class CalendarMonthResult(
    val state: CalendarLoadState,
    val records: List<WatchLog>,
    val asOf: String?
)

data class LocalMonthPreview(
    val records: List<WatchLog>,
    val asOf: String?,
    val canTrustAsComplete: Boolean
)

data class RecallUiModel(
    val evaluationId: String,
    val policyVersion: String,
    val weekStart: String,
    val window: String,
    val record: WatchLog
)

@Serializable
data class PendingCalendarAnalyticsEvent(
    val eventId: String,
    val eventName: String,
    val occurredAt: String,
    val sessionId: String,
    val ownerUserId: String? = null,
    val clientId: String,
    val properties: Map<String, JsonElement> = emptyMap()
)

@Serializable
private data class RecallDismissalRecord(
    val weekStart: String,
    val ids: List<String> = emptyList()
)

private data class CheckedMonthSnapshot(
    val ids: Set<String>,
    val asOf: String,
    val records: List<WatchLog>
)

private data class CachedRecallResult(
    val scopeKey: String,
    val revision: Long,
    val response: RecallEvaluationResponse
)

private data class CachedUnknownRecall(
    val scopeKey: String,
    val evaluationId: String
)

class TimelineCalendarCoordinator(
    appContext: Context,
    private val db: OttlineDatabase,
    private val prefs: AppPreferences,
    private val api: OttlineApiClient,
    private val repoScope: CoroutineScope,
    private val sessionId: String,
    private val isNetworkOnline: () -> Boolean,
    private val isAccountProtected: () -> Boolean,
    private val upsertLogsFromServerPage: suspend (List<WatchLog>) -> Unit,
    internal var zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
    internal var nowProvider: () -> Instant = { Instant.now() },
    initialRemoteAnalyticsEnabled: Boolean = BuildConfig.CALENDAR_NATIVE_ANALYTICS_ENABLED
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val recallPrefs: SharedPreferences =
        appContext.applicationContext.getSharedPreferences(RECALL_PREFS_NAME, Context.MODE_PRIVATE)
    private val analyticsPrefs: SharedPreferences =
        appContext.applicationContext.getSharedPreferences(ANALYTICS_PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    var remoteAnalyticsEnabled: Boolean = initialRemoteAnalyticsEnabled

    private val stateLock = Any()
    private val checkedMonths = LinkedHashMap<String, CheckedMonthSnapshot>()
    private var cachedRecall: CachedRecallResult? = null
    private var cachedUnknownRecall: CachedUnknownRecall? = null
    private val sessionSeenKeys = mutableSetOf<String>()

    private val flushMutex = Mutex()
    private val inFlightFlushJobs = ConcurrentHashMap.newKeySet<Job>()

    private val _recordRevision = MutableStateFlow(0L)
    val recordRevision: StateFlow<Long> = _recordRevision.asStateFlow()

    fun currentZoneId(): ZoneId = zoneProvider()

    fun currentLocalToday(): String = LocalDate.ofInstant(nowProvider(), zoneProvider()).toString()

    fun notifyRecordsChanged() {
        synchronized(stateLock) {
            checkedMonths.clear()
            cachedRecall = null
        }
        _recordRevision.value = _recordRevision.value + 1L
    }

    fun invalidateCheckedMonths() {
        synchronized(stateLock) {
            checkedMonths.clear()
            cachedRecall = null
        }
    }

    fun onAccountCleared(clearedUserId: String?) {
        synchronized(stateLock) {
            checkedMonths.clear()
            cachedRecall = null
            cachedUnknownRecall = null
            sessionSeenKeys.clear()
        }
        if (!clearedUserId.isNullOrBlank()) {
            recallPrefs.edit().remove(dismissalKey(clearedUserId)).apply()
        } else {
            recallPrefs.edit().clear().apply()
        }
        analyticsPrefs.edit().clear().apply()
        _recordRevision.value = _recordRevision.value + 1L
    }

    fun readLocalMonthSnapshot(
        month: String,
        media: CalendarMedia,
        includeWishlist: Boolean,
        allLocalLogs: List<WatchLog>,
        outboxLogIds: Set<String>,
        localLogsLoaded: Boolean = true
    ): LocalMonthPreview {
        val zone = zoneProvider()
        val snap = prefs.current
        val cacheKey = monthCacheKey(
            userId = snap.userId,
            deviceId = snap.deviceId,
            month = month,
            zoneId = zone.id,
            media = media,
            includeWishlist = includeWishlist
        )
        val checked = synchronized(stateLock) { checkedMonths[cacheKey] }
        if (!localLogsLoaded) {
            return if (checked != null && checked.records.isNotEmpty()) {
                LocalMonthPreview(
                    records = checked.records,
                    asOf = checked.asOf,
                    canTrustAsComplete = true
                )
            } else {
                LocalMonthPreview(
                    records = emptyList(),
                    asOf = checked?.asOf,
                    canTrustAsComplete = false
                )
            }
        }
        val filtered = filterLocalMonthRecords(
            logs = allLocalLogs,
            outboxLogIds = outboxLogIds,
            month = month,
            media = media,
            includeWishlist = includeWishlist,
            zone = zone,
            checked = checked
        )
        if (checked == null) {
            return LocalMonthPreview(records = filtered, asOf = null, canTrustAsComplete = false)
        }
        if (filtered.isEmpty() && checked.ids.isNotEmpty()) {
            return LocalMonthPreview(
                records = checked.records,
                asOf = checked.asOf,
                canTrustAsComplete = false
            )
        }
        return LocalMonthPreview(
            records = filtered,
            asOf = checked.asOf,
            canTrustAsComplete = true
        )
    }

    suspend fun loadMonth(
        month: String,
        media: CalendarMedia,
        includeWishlist: Boolean,
        allLocalLogs: List<WatchLog>? = null,
        outboxLogIds: Set<String>? = null
    ): CalendarMonthResult {
        val zone = zoneProvider()
        val snap = prefs.current
        val uid = snap.userId?.takeIf { it.isNotBlank() }
        val did = snap.deviceId?.takeIf { it.isNotBlank() }
        val cacheKey = monthCacheKey(uid, did, month, zone.id, media, includeWishlist)
        val checkedBefore = synchronized(stateLock) { checkedMonths[cacheKey] }

        val initialLogs = allLocalLogs ?: readAllActiveLocalLogs()
        val initialOutboxIds = outboxLogIds ?: readOutboxTargetLogIds()
        val localInitial = filterLocalMonthRecords(
            logs = initialLogs,
            outboxLogIds = initialOutboxIds,
            month = month,
            media = media,
            includeWishlist = includeWishlist,
            zone = zone,
            checked = checkedBefore
        )

        val online = isNetworkOnline()
        if (isAccountProtected()) {
            return CalendarMonthResult(
                state = if (online) CalendarLoadState.ERROR else CalendarLoadState.OFFLINE,
                records = localInitial,
                asOf = checkedBefore?.asOf
            )
        }
        if (!online) {
            return CalendarMonthResult(
                state = CalendarLoadState.OFFLINE,
                records = localInitial,
                asOf = checkedBefore?.asOf
            )
        }
        if (uid == null || did == null) {
            return CalendarMonthResult(
                state = CalendarLoadState.UNCONNECTED,
                records = localInitial,
                asOf = null
            )
        }

        return try {
            val complete = readCalendarMonthComplete(
                month = month,
                zone = zone,
                media = media,
                includeWishlist = includeWishlist,
                userId = uid,
                deviceId = did
            )
            // Stale account guard: discard response if active credentials changed mid-flight.
            val currentSnap = prefs.current
            if (currentSnap.userId?.takeIf { it.isNotBlank() } != uid ||
                currentSnap.deviceId?.takeIf { it.isNotBlank() } != did ||
                isAccountProtected()
            ) {
                val freshLogs = readAllActiveLocalLogs()
                val freshOutbox = readOutboxTargetLogIds()
                val fallback = filterLocalMonthRecords(
                    logs = freshLogs,
                    outboxLogIds = freshOutbox,
                    month = month,
                    media = media,
                    includeWishlist = includeWishlist,
                    zone = zone,
                    checked = null
                )
                return CalendarMonthResult(
                    state = if (isNetworkOnline()) CalendarLoadState.ERROR else CalendarLoadState.OFFLINE,
                    records = fallback,
                    asOf = null
                )
            }

            upsertLogsFromServerPage(complete.items)
            val tempSnapshot = CheckedMonthSnapshot(
                ids = complete.ids,
                asOf = complete.asOf,
                records = complete.items
            )
            val freshLogs = readAllActiveLocalLogs()
            val freshOutbox = readOutboxTargetLogIds()
            val merged = filterLocalMonthRecords(
                logs = freshLogs,
                outboxLogIds = freshOutbox,
                month = month,
                media = media,
                includeWishlist = includeWishlist,
                zone = zone,
                checked = tempSnapshot
            )
            val snapshot = CheckedMonthSnapshot(
                ids = complete.ids,
                asOf = complete.asOf,
                records = merged
            )
            synchronized(stateLock) {
                checkedMonths.remove(cacheKey)
                checkedMonths[cacheKey] = snapshot
                if (checkedMonths.size > MAX_CHECKED_MONTHS) {
                    val oldestKey = checkedMonths.keys.firstOrNull()
                    if (oldestKey != null) checkedMonths.remove(oldestKey)
                }
            }

            CalendarMonthResult(
                state = if (isNetworkOnline()) CalendarLoadState.COMPLETE else CalendarLoadState.OFFLINE,
                records = merged,
                asOf = complete.asOf
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IncompleteCalendarReadException) {
            CalendarMonthResult(
                state = if (!isNetworkOnline()) CalendarLoadState.OFFLINE else CalendarLoadState.PARTIAL,
                records = localInitial,
                asOf = checkedBefore?.asOf
            )
        } catch (_: Exception) {
            CalendarMonthResult(
                state = if (!isNetworkOnline()) CalendarLoadState.OFFLINE else CalendarLoadState.ERROR,
                records = localInitial,
                asOf = checkedBefore?.asOf
            )
        }
    }

    private data class CompleteMonthRead(
        val items: List<WatchLog>,
        val ids: Set<String>,
        val asOf: String
    )

    private suspend fun readCalendarMonthComplete(
        month: String,
        zone: ZoneId,
        media: CalendarMedia,
        includeWishlist: Boolean,
        userId: String,
        deviceId: String
    ): CompleteMonthRead {
        val (expectedFromMs, expectedToMs) = TimelineCalendarHelper.calendarMonthBoundsMillis(month, zone)
        val items = mutableListOf<WatchLog>()
        val ids = LinkedHashSet<String>()
        val seenCursors = HashSet<String>()
        var cursor: String? = null
        var firstAsOf: String? = null
        var restarted = false

        while (true) {
            val page = try {
                api.getCalendarMonthPage(
                    month = month,
                    timeZone = zone.id,
                    contentType = media.queryParam,
                    includeWishlist = includeWishlist,
                    limit = 50,
                    cursor = cursor,
                    userIdOverride = userId,
                    deviceIdOverride = deviceId
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: ApiException) {
                if (cursor == null) throw err
                if (!restarted && isStaleCursorError(err)) {
                    restarted = true
                    cursor = null
                    firstAsOf = null
                    items.clear()
                    ids.clear()
                    seenCursors.clear()
                    continue
                }
                if (err.statusCode == 401) throw err
                throw IncompleteCalendarReadException("Calendar pagination interrupted", err)
            } catch (err: Exception) {
                if (cursor == null) throw err
                throw IncompleteCalendarReadException("Calendar pagination failed", err)
            }

            val pageFromMs = RecordDate.parseInstantMillis(page.from)
            val pageToMs = RecordDate.parseInstantMillis(page.to)
            val pageAsOfMs = RecordDate.parseInstantMillis(page.asOf)
            val firstAsOfMs = firstAsOf?.let { RecordDate.parseInstantMillis(it) }
            if (pageAsOfMs <= 0L ||
                pageFromMs != expectedFromMs ||
                pageToMs != expectedToMs ||
                (firstAsOfMs != null && pageAsOfMs != firstAsOfMs)
            ) {
                throw IncompleteCalendarReadException("Invalid calendar page boundaries or asOf")
            }
            if (firstAsOf == null) firstAsOf = page.asOf

            for (item in page.items) {
                if (item.id.isBlank() ||
                    !ids.add(item.id) ||
                    !TimelineCalendarHelper.matchesCalendarFilter(item, media, includeWishlist) ||
                    !RecordDate.recordDateInput(item.watchedAt, zone).startsWith("$month-")
                ) {
                    throw IncompleteCalendarReadException("Unexpected record in calendar month page")
                }
                items.add(item)
            }

            if (page.complete && page.nextCursor == null) {
                return CompleteMonthRead(items = items, ids = ids, asOf = firstAsOf)
            }
            val next = page.nextCursor
            if (page.complete || next.isNullOrBlank() || !seenCursors.add(next)) {
                throw IncompleteCalendarReadException("Invalid calendar pagination cursor state")
            }
            cursor = next
        }
    }

    private fun isStaleCursorError(err: ApiException): Boolean =
        err.statusCode == 409 && (
            err.errorCode == "cursor_stale" ||
                err.message.contains("cursor_stale", ignoreCase = true) ||
                err.rawBody.contains("cursor_stale", ignoreCase = true)
            )

    suspend fun loadRecall(revision: Long = _recordRevision.value): RecallUiModel? {
        val zone = zoneProvider()
        val localToday = LocalDate.ofInstant(nowProvider(), zone).toString()
        val snap = prefs.current
        val uid = snap.userId?.takeIf { it.isNotBlank() }
        val did = snap.deviceId?.takeIf { it.isNotBlank() }
        if (uid == null || did == null || isAccountProtected()) {
            return null
        }

        val scopeKey = "$uid|$did|${zone.id}|$localToday"

        fun markUnknown(): RecallUiModel? {
            val evalId = synchronized(stateLock) {
                if (cachedRecall?.scopeKey == scopeKey) cachedRecall = null
                val existing = cachedUnknownRecall
                if (existing != null && existing.scopeKey == scopeKey) {
                    existing.evaluationId
                } else {
                    val created = UUID.randomUUID().toString().lowercase()
                    cachedUnknownRecall = CachedUnknownRecall(scopeKey, created)
                    created
                }
            }
            queueCalendarEvent(
                eventName = EVENT_RECALL_ELIGIBILITY,
                properties = mapOf(
                    "evaluationId" to JsonPrimitive(evalId),
                    "policyVersion" to JsonPrimitive(RECALL_POLICY_VERSION),
                    "eligibility" to JsonPrimitive("unknown"),
                    "source" to JsonPrimitive("unknown"),
                    "complete" to JsonPrimitive(false)
                ),
                onceKey = evalId,
                explicitOwnerUserId = uid
            )
            return null
        }

        return try {
            if (!isNetworkOnline() || db.outboxDao().getAll().isNotEmpty()) {
                return markUnknown()
            }

            val cached = synchronized(stateLock) {
                cachedRecall?.takeIf { it.scopeKey == scopeKey && it.revision == revision }?.response
            }
            val response = cached ?: api.getCalendarRecall(
                timeZone = zone.id,
                userIdOverride = uid,
                deviceIdOverride = did
            )

            // Validate active account didn't change mid-flight
            val currentSnap = prefs.current
            if (currentSnap.userId?.takeIf { it.isNotBlank() } != uid ||
                currentSnap.deviceId?.takeIf { it.isNotBlank() } != did ||
                isAccountProtected()
            ) {
                return null
            }

            if (!isValidRecallResponse(response, localToday)) {
                return markUnknown()
            }

            var resolvedLocalRecord: WatchLog? = null
            if (response.candidate != null) {
                val remoteRecord = response.candidate.record
                upsertLogsFromServerPage(listOf(remoteRecord))
                val localEntity = db.watchLogDao().getById(remoteRecord.id)
                    ?: db.watchLogDao().getActiveByTitleId(remoteRecord.title.id)
                        .firstOrNull { it.id == remoteRecord.id }
                val localTitle = localEntity?.let { db.titleDao().getById(it.titleId)?.toModel() }
                if (localEntity == null ||
                    localTitle == null ||
                    localEntity.deletedAt != null ||
                    localEntity.status != LogStatus.DONE.name ||
                    localEntity.syncStatus != "synced" ||
                    RecordDate.parseInstantMillis(localEntity.watchedAt) != RecordDate.parseInstantMillis(remoteRecord.watchedAt)
                ) {
                    return markUnknown()
                }
                val remoteUpdatedMs = RecordDate.parseInstantMillis(remoteRecord.updatedAt)
                val localUpdatedMs = RecordDate.parseInstantMillis(localEntity.updatedAt)
                if (remoteUpdatedMs > 0L && localUpdatedMs > 0L && localUpdatedMs != remoteUpdatedMs) {
                    return markUnknown()
                }
                resolvedLocalRecord = localEntity.toModel(localTitle)
            }

            if (!isNetworkOnline() || db.outboxDao().getAll().isNotEmpty()) {
                return markUnknown()
            }
            val afterSnap = prefs.current
            if (afterSnap.userId?.takeIf { it.isNotBlank() } != uid ||
                afterSnap.deviceId?.takeIf { it.isNotBlank() } != did ||
                isAccountProtected()
            ) {
                return null
            }

            synchronized(stateLock) {
                if (cached == null) {
                    cachedRecall = CachedRecallResult(scopeKey, revision, response)
                }
                cachedUnknownRecall = null
            }

            queueCalendarEvent(
                eventName = EVENT_RECALL_ELIGIBILITY,
                properties = mapOf(
                    "evaluationId" to JsonPrimitive(response.evaluationId),
                    "policyVersion" to JsonPrimitive(RECALL_POLICY_VERSION),
                    "eligibility" to JsonPrimitive(response.eligibility),
                    "source" to JsonPrimitive("server"),
                    "complete" to JsonPrimitive(true)
                ),
                onceKey = response.evaluationId,
                explicitOwnerUserId = uid
            )

            val candidate = response.candidate ?: return null
            val finalRecord = resolvedLocalRecord ?: candidate.record
            if (isRecallDismissed(uid, response.weekStart, finalRecord.id)) {
                return null
            }
            RecallUiModel(
                evaluationId = response.evaluationId,
                policyVersion = response.policyVersion,
                weekStart = response.weekStart,
                window = candidate.window,
                record = finalRecord
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            markUnknown()
        }
    }

    private fun isValidRecallResponse(response: RecallEvaluationResponse, localToday: String): Boolean {
        if (!isCanonicalLowercaseUuid(response.evaluationId)) return false
        if (response.policyVersion != RECALL_POLICY_VERSION) return false
        if (response.localDate != localToday) return false
        if (RecordDate.parseInstantMillis(response.evaluatedAt) <= 0L) return false
        if (response.eligibility == "ineligible") {
            return response.candidate == null
        }
        if (response.eligibility == "eligible") {
            val candidate = response.candidate ?: return false
            if (candidate.window !in VALID_RECALL_WINDOWS) return false
            val rec = candidate.record
            return rec.id.isNotBlank() &&
                rec.title.id.isNotBlank() &&
                rec.status == LogStatus.DONE &&
                rec.deletedAt == null &&
                RecordDate.parseToLocalDate(rec.watchedAt, zoneProvider()) != null
        }
        return false
    }

    fun isRecallDismissed(userId: String, weekStart: String, logId: String): Boolean {
        if (userId.isBlank() || weekStart.isBlank() || logId.isBlank()) return false
        val raw = recallPrefs.getString(dismissalKey(userId), null) ?: return false
        val record = runCatching { json.decodeFromString<RecallDismissalRecord>(raw) }.getOrNull() ?: return false
        return record.weekStart == weekStart && logId in record.ids
    }

    fun dismissRecall(userId: String, weekStart: String, logId: String) {
        if (userId.isBlank() || weekStart.isBlank() || logId.isBlank()) return
        val existingIds = recallPrefs.getString(dismissalKey(userId), null)
            ?.let { runCatching { json.decodeFromString<RecallDismissalRecord>(it) }.getOrNull() }
            ?.takeIf { it.weekStart == weekStart }
            ?.ids
            .orEmpty()
        val updated = RecallDismissalRecord(
            weekStart = weekStart,
            ids = (existingIds + logId).distinct()
        )
        recallPrefs.edit().putString(dismissalKey(userId), json.encodeToString(updated)).apply()
    }

    fun trackEntryImpression() {
        queueCalendarEvent(eventName = EVENT_CALENDAR_ENTRY_IMPRESSION, onceKey = "session")
    }

    fun trackCalendarOpen() {
        trackEntryImpression()
        queueCalendarEvent(eventName = EVENT_CALENDAR_OPEN)
    }

    fun trackMonthChange() {
        queueCalendarEvent(eventName = EVENT_CALENDAR_MONTH_CHANGE)
    }

    fun trackDaySelect() {
        queueCalendarEvent(eventName = EVENT_CALENDAR_DAY_SELECT)
    }

    fun trackRecallImpression(evaluationId: String) {
        if (!isCanonicalLowercaseUuid(evaluationId)) return
        queueCalendarEvent(
            eventName = EVENT_RECALL_IMPRESSION,
            properties = mapOf(
                "evaluationId" to JsonPrimitive(evaluationId),
                "policyVersion" to JsonPrimitive(RECALL_POLICY_VERSION)
            ),
            onceKey = evaluationId
        )
    }

    fun trackRecallDetailOpened(evaluationId: String) {
        if (!isCanonicalLowercaseUuid(evaluationId)) return
        queueCalendarEvent(
            eventName = EVENT_RECALL_DETAIL_OPEN,
            properties = mapOf(
                "evaluationId" to JsonPrimitive(evaluationId),
                "policyVersion" to JsonPrimitive(RECALL_POLICY_VERSION)
            ),
            onceKey = evaluationId
        )
    }

    private fun queueCalendarEvent(
        eventName: String,
        properties: Map<String, JsonElement> = emptyMap(),
        onceKey: String? = null,
        explicitOwnerUserId: String? = null
    ) {
        if (!remoteAnalyticsEnabled || isAccountProtected()) return
        val owner = explicitOwnerUserId ?: prefs.current.userId?.takeIf { it.isNotBlank() }
        val clientId = prefs.analyticsClientId
        val actorKey = owner ?: clientId
        val sanitizedProps = sanitizeCalendarProperties(eventName, properties) ?: return

        synchronized(stateLock) {
            if (onceKey != null) {
                val dedupKey = "$actorKey|$eventName|$onceKey"
                if (eventName in RECALL_EVENTS) {
                    val persistedSeen = readPersistedSeenKeys()
                    if (dedupKey in persistedSeen || dedupKey in sessionSeenKeys) return
                    sessionSeenKeys.add(dedupKey)
                    writePersistedSeenKey(dedupKey)
                } else {
                    if (!sessionSeenKeys.add(dedupKey)) return
                }
            }

            val event = PendingCalendarAnalyticsEvent(
                eventId = UUID.randomUUID().toString().lowercase(),
                eventName = eventName,
                occurredAt = DateTimeFormatter.ISO_INSTANT.format(nowProvider()),
                sessionId = sessionId,
                ownerUserId = owner,
                clientId = clientId,
                properties = sanitizedProps
            )
            val queue = readPendingQueueLocked().toMutableList()
            queue.add(event)
            writePendingQueueLocked(queue)
        }

        scheduleFlushCalendarEvents()
    }

    fun scheduleFlushCalendarEvents() {
        if (!remoteAnalyticsEnabled || !isNetworkOnline() || isAccountProtected()) return
        val job = repoScope.launch {
            flushCalendarEventsNow()
        }
        inFlightFlushJobs.add(job)
        job.invokeOnCompletion { inFlightFlushJobs.remove(job) }
    }

    suspend fun flushCalendarEventsNow() {
        if (!remoteAnalyticsEnabled || !isNetworkOnline() || isAccountProtected()) return
        flushMutex.withLock {
            val nowMs = nowProvider().toEpochMilli()
            val currentOwner = prefs.current.userId?.takeIf { it.isNotBlank() }
            val currentClientId = prefs.analyticsClientId

            val snapshotQueue = synchronized(stateLock) {
                val all = readPendingQueueLocked()
                val valid = all.filter { ev ->
                    val ts = RecordDate.parseInstantMillis(ev.occurredAt)
                    ts > 0L && (nowMs - ts) <= MAX_EVENT_AGE_MS
                }
                if (valid.size != all.size) {
                    writePendingQueueLocked(valid)
                }
                valid
            }
            if (snapshotQueue.isEmpty()) return

            for (event in snapshotQueue) {
                if (!remoteAnalyticsEnabled || !isNetworkOnline() || isAccountProtected()) return
                val liveOwner = prefs.current.userId?.takeIf { it.isNotBlank() }
                if (liveOwner != currentOwner) return
                // Strict cross-account attribution guard: never send an event owned by a different account/anonymous state.
                if (event.ownerUserId != currentOwner || event.clientId != currentClientId) {
                    continue
                }
                val req = TrackAnalyticsEventRequest(
                    eventId = event.eventId,
                    eventName = event.eventName,
                    sessionId = event.sessionId,
                    platform = NATIVE_ANDROID_PLATFORM,
                    clientVersion = BuildConfig.VERSION_NAME,
                    locale = prefs.current.locale,
                    occurredAt = event.occurredAt,
                    properties = event.properties
                )
                val outcome = api.trackCalendarAnalyticsEvent(
                    req = req,
                    explicitClientId = event.clientId,
                    explicitOwnerUserId = event.ownerUserId
                )
                when (outcome) {
                    CalendarEventSendOutcome.SENT,
                    CalendarEventSendOutcome.DROP_BAD_REQUEST -> {
                        synchronized(stateLock) {
                            val remaining = readPendingQueueLocked().filterNot { it.eventId == event.eventId }
                            writePendingQueueLocked(remaining)
                        }
                    }
                    CalendarEventSendOutcome.RETRYABLE_FAILURE -> {
                        return
                    }
                }
            }
        }
    }

    internal suspend fun awaitFlushIdleForTest() {
        val snapshot = inFlightFlushJobs.toList()
        if (snapshot.isNotEmpty()) {
            snapshot.joinAll()
        }
    }

    internal fun pendingQueuedEventsForTest(): List<PendingCalendarAnalyticsEvent> =
        synchronized(stateLock) { readPendingQueueLocked() }

    internal fun persistedSeenKeysForTest(): List<String> =
        synchronized(stateLock) { readPersistedSeenKeys() }

    private fun sanitizeCalendarProperties(
        eventName: String,
        incoming: Map<String, JsonElement>
    ): Map<String, JsonElement>? {
        if (eventName in CALENDAR_EVENTS) {
            return emptyMap()
        }
        if (eventName !in RECALL_EVENTS) return null
        val evalId = (incoming["evaluationId"] as? JsonPrimitive)?.content ?: return null
        val policyVersion = (incoming["policyVersion"] as? JsonPrimitive)?.content ?: return null
        if (!isCanonicalLowercaseUuid(evalId) || policyVersion != RECALL_POLICY_VERSION) return null

        val safe = linkedMapOf<String, JsonElement>(
            "evaluationId" to JsonPrimitive(evalId),
            "policyVersion" to JsonPrimitive(RECALL_POLICY_VERSION)
        )
        if (eventName == EVENT_RECALL_ELIGIBILITY) {
            val eligibility = (incoming["eligibility"] as? JsonPrimitive)?.content ?: return null
            val source = (incoming["source"] as? JsonPrimitive)?.content ?: return null
            val completeElem = incoming["complete"] as? JsonPrimitive ?: return null
            val complete = completeElem.content.toBooleanStrictOrNull() ?: return null
            if (eligibility !in VALID_ELIGIBILITIES || source !in VALID_SOURCES) return null
            if (complete == (eligibility == "unknown") || (complete && source == "unknown")) return null
            safe["eligibility"] = JsonPrimitive(eligibility)
            safe["source"] = JsonPrimitive(source)
            safe["complete"] = JsonPrimitive(complete)
        }
        return safe
    }

    private fun readPendingQueueLocked(): List<PendingCalendarAnalyticsEvent> {
        val raw = analyticsPrefs.getString(KEY_PENDING_EVENTS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<PendingCalendarAnalyticsEvent>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun writePendingQueueLocked(events: List<PendingCalendarAnalyticsEvent>) {
        if (events.isEmpty()) {
            analyticsPrefs.edit().remove(KEY_PENDING_EVENTS).apply()
        } else {
            analyticsPrefs.edit().putString(KEY_PENDING_EVENTS, json.encodeToString(events)).apply()
        }
    }

    private fun readPersistedSeenKeys(): List<String> {
        val raw = analyticsPrefs.getString(KEY_SEEN_RECALL_KEYS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private fun writePersistedSeenKey(key: String) {
        val current = readPersistedSeenKeys().toMutableList()
        if (key !in current) {
            current.add(key)
            val trimmed = if (current.size > MAX_PERSISTED_SEEN_KEYS) {
                current.takeLast(MAX_PERSISTED_SEEN_KEYS)
            } else {
                current
            }
            analyticsPrefs.edit().putString(KEY_SEEN_RECALL_KEYS, json.encodeToString(trimmed)).apply()
        }
    }

    private fun filterLocalMonthRecords(
        logs: List<WatchLog>,
        outboxLogIds: Set<String>,
        month: String,
        media: CalendarMedia,
        includeWishlist: Boolean,
        zone: ZoneId,
        checked: CheckedMonthSnapshot?
    ): List<WatchLog> {
        val checkedAsOfMs = checked?.asOf?.let { RecordDate.parseInstantMillis(it) } ?: 0L
        return logs.filter { log ->
            if (!TimelineCalendarHelper.matchesCalendarFilter(log, media, includeWishlist)) return@filter false
            val matchesChecked = checked == null ||
                log.id in checked.ids ||
                log.id in outboxLogIds ||
                log.syncStatus == "pending" ||
                log.syncStatus == "failed" ||
                (checkedAsOfMs > 0L && RecordDate.parseInstantMillis(log.updatedAt) > checkedAsOfMs)
            if (!matchesChecked) return@filter false
            RecordDate.recordDateInput(log.watchedAt, zone).startsWith("$month-")
        }
    }

    private suspend fun readAllActiveLocalLogs(): List<WatchLog> {
        val entities = db.watchLogDao().getActiveLogs()
        val titles = db.titleDao().getAll().associate { it.id to it.toModel() }
        return entities.map { entity ->
            val title = titles[entity.titleId] ?: Title(
                id = entity.titleId,
                type = TitleType.MOVIE,
                name = "Unknown"
            )
            entity.toModel(title)
        }
    }

    private suspend fun readOutboxTargetLogIds(): Set<String> =
        db.outboxDao().getAll().mapTo(HashSet()) { it.targetLogId }

    private fun monthCacheKey(
        userId: String?,
        deviceId: String?,
        month: String,
        zoneId: String,
        media: CalendarMedia,
        includeWishlist: Boolean
    ): String = "${userId.orEmpty()}|${deviceId.orEmpty()}|$month|$zoneId|${media.queryParam}|$includeWishlist"

    private fun dismissalKey(userId: String): String = "dismissed_$userId"

    companion object {
        const val NATIVE_ANDROID_PLATFORM = "android_native"
        const val RECALL_POLICY_VERSION = "v1"
        const val EVENT_CALENDAR_ENTRY_IMPRESSION = "calendar_entry_impression"
        const val EVENT_CALENDAR_OPEN = "calendar_open"
        const val EVENT_CALENDAR_MONTH_CHANGE = "calendar_month_change"
        const val EVENT_CALENDAR_DAY_SELECT = "calendar_day_select"
        const val EVENT_RECALL_ELIGIBILITY = "recall_eligibility"
        const val EVENT_RECALL_IMPRESSION = "recall_impression"
        const val EVENT_RECALL_DETAIL_OPEN = "recall_detail_open"

        private val CALENDAR_EVENTS = setOf(
            EVENT_CALENDAR_ENTRY_IMPRESSION,
            EVENT_CALENDAR_OPEN,
            EVENT_CALENDAR_MONTH_CHANGE,
            EVENT_CALENDAR_DAY_SELECT
        )
        private val RECALL_EVENTS = setOf(
            EVENT_RECALL_ELIGIBILITY,
            EVENT_RECALL_IMPRESSION,
            EVENT_RECALL_DETAIL_OPEN
        )
        private val VALID_RECALL_WINDOWS = setOf("year", "six_months", "month")
        private val VALID_ELIGIBILITIES = setOf("eligible", "ineligible", "unknown")
        private val VALID_SOURCES = setOf("server", "local", "unknown")

        private const val RECALL_PREFS_NAME = "ottline.calendar_recall"
        private const val ANALYTICS_PREFS_NAME = "ottline.calendar_analytics"
        private const val KEY_PENDING_EVENTS = "pending_events_json"
        private const val KEY_SEEN_RECALL_KEYS = "seen_recall_keys_json"
        private const val MAX_CHECKED_MONTHS = 24
        private const val MAX_PERSISTED_SEEN_KEYS = 200
        private const val MAX_EVENT_AGE_MS = 35L * 24L * 60L * 60L * 1000L

        internal fun isCanonicalLowercaseUuid(value: String?): Boolean {
            if (value == null || value.length != 36) return false
            val parsed = runCatching { UUID.fromString(value).toString() }.getOrNull() ?: return false
            return parsed == value
        }
    }
}
