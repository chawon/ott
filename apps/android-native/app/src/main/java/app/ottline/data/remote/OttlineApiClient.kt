package app.ottline.data.remote

import android.os.Build
import app.ottline.BuildConfig
import app.ottline.data.local.AppPreferences
import app.ottline.model.AuthPairRequest
import app.ottline.model.AuthRegisterResponse
import app.ottline.model.CalendarMonthPageResponse
import app.ottline.model.Comment
import app.ottline.model.CreateCommentRequest
import app.ottline.model.CreateDiscussionRequest
import app.ottline.model.CreateFeedbackMessageRequest
import app.ottline.model.CreateFeedbackThreadRequest
import app.ottline.model.DeviceInfo
import app.ottline.model.Discussion
import app.ottline.model.DiscussionListItem
import app.ottline.model.DiscussionReactionState
import app.ottline.model.DiscussionReactionType
import app.ottline.model.EpisodeOption
import app.ottline.model.FeedbackCategory
import app.ottline.model.FeedbackThreadDetail
import app.ottline.model.FeedbackThreadSummary
import app.ottline.model.PersonalReport
import app.ottline.model.RecallEvaluationResponse
import app.ottline.model.RecommendationExclusion
import app.ottline.model.RecommendationExclusionItem
import app.ottline.model.RecommendationGenerateRequest
import app.ottline.model.RecommendationGenerateResult
import app.ottline.model.RecommendationItem
import app.ottline.model.RecommendationState
import app.ottline.model.ResolveBookClassificationsRequest
import app.ottline.model.ResolveBookClassificationsResponse
import app.ottline.model.SeasonOption
import app.ottline.model.SyncPullResponse
import app.ottline.model.SyncPushRequest
import app.ottline.model.SyncPushResponse
import app.ottline.model.TimelinePageResponse
import app.ottline.model.Title
import app.ottline.model.TitleSearchItem
import app.ottline.model.TitleType
import app.ottline.model.TmdbMetadata
import app.ottline.model.ToggleReactionRequest
import app.ottline.model.TrackAnalyticsEventRequest
import app.ottline.model.UpdateUserProfileRequest
import app.ottline.model.UserProfile
import app.ottline.model.WatchLog
import app.ottline.model.WatchLogHistory
import app.ottline.model.YearEndShareCardPayload
import app.ottline.ui.layout.AdaptiveLayoutMetrics
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

open class ApiException(
    val statusCode: Int,
    override val message: String,
    val errorCode: String? = null,
    val rawBody: String = ""
) : IOException(message)

enum class CalendarEventSendOutcome {
    SENT,
    DROP_BAD_REQUEST,
    RETRYABLE_FAILURE
}

class RecommendationApiException(
    statusCode: Int,
    message: String,
    val state: RecommendationState? = null
) : ApiException(statusCode, message)

data class RecommendationTimeouts(
    val stateReadTimeoutMs: Long = 10_000L,
    val stateCallTimeoutMs: Long = 12_000L,
    val generateReadTimeoutMs: Long = 125_000L,
    val generateCallTimeoutMs: Long = 125_000L,
    val exclusionReadTimeoutMs: Long = 20_000L,
    val catalogReadTimeoutMs: Long = 20_000L
)

class OttlineApiClient(
    private val prefs: AppPreferences,
    val httpClient: OkHttpClient = defaultOkHttpClient(),
    var onAuthRevoked: (() -> Unit)? = null,
    val recommendationTimeouts: RecommendationTimeouts = RecommendationTimeouts(),
    private val isTabletOverride: Boolean? = null
) {
    private val recommendationStateClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .readTimeout(recommendationTimeouts.stateReadTimeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(recommendationTimeouts.stateCallTimeoutMs, TimeUnit.MILLISECONDS)
            .build()
    }

    private val recommendationGenerateClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .retryOnConnectionFailure(false)
            .readTimeout(recommendationTimeouts.generateReadTimeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(recommendationTimeouts.generateCallTimeoutMs, TimeUnit.MILLISECONDS)
            .build()
    }

    private val recommendationExclusionClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .readTimeout(recommendationTimeouts.exclusionReadTimeoutMs, TimeUnit.MILLISECONDS)
            .build()
    }

    private val recommendationCatalogClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .readTimeout(recommendationTimeouts.catalogReadTimeoutMs, TimeUnit.MILLISECONDS)
            .build()
    }

    private val shareCardClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .readTimeout(25_000L, TimeUnit.MILLISECONDS)
            .callTimeout(30_000L, TimeUnit.MILLISECONDS)
            .build()
    }
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = true
        coerceInputValues = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun apiRoot(): String {
        val base = prefs.current.apiBaseUrl.trimEnd('/')
        return if (base.endsWith("/api")) base else "$base/api"
    }

    private fun webRoot(): String {
        val base = prefs.current.apiBaseUrl.trimEnd('/')
        return if (base.endsWith("/api")) base.removeSuffix("/api") else base
    }

    private fun userAgent(): String {
        val release = Build.VERSION.RELEASE ?: "15"
        val model = Build.MODEL ?: "Android"
        val isTablet = isTabletOverride ?: prefs.isTabletDevice
        return AdaptiveLayoutMetrics.buildAndroidUserAgent(
            release = release,
            model = model,
            versionName = BuildConfig.VERSION_NAME,
            isTablet = isTablet
        )
    }

    private fun buildRequest(
        path: String,
        method: String = "GET",
        bodyJson: String? = null,
        includeAuth: Boolean = false,
        extraHeaders: Map<String, String> = emptyMap(),
        userIdOverride: String? = null,
        deviceIdOverride: String? = null,
        localeOverride: String? = null
    ): Request {
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        val fullUrl = "${apiRoot()}$normalizedPath"
        val snap = prefs.current
        val effectiveLocale = localeOverride ?: snap.locale
        val builder = Request.Builder()
            .url(fullUrl)
            .header("Accept", "application/json")
            .header("Accept-Language", effectiveLocale)
            .header("X-Client-Platform", "android_native")
            .header("X-Book-Search-Capability", "google_books_v1")
            .header("User-Agent", userAgent())

        val host = fullUrl.toHttpUrlOrNull()?.host.orEmpty()
        if (host.contains("ngrok", ignoreCase = true)) {
            builder.header("ngrok-skip-browser-warning", "true")
        }

        if (includeAuth) {
            val uid = userIdOverride ?: snap.userId
            val did = deviceIdOverride ?: snap.deviceId
            uid?.let { builder.header("X-User-Id", it) }
            did?.let { builder.header("X-Device-Id", it) }
        }

        for ((k, v) in extraHeaders) {
            builder.header(k, v)
        }

        val reqBody = when {
            bodyJson != null -> bodyJson.toRequestBody(jsonMediaType)
            method == "POST" || method == "PUT" || method == "PATCH" -> "{}".toRequestBody(jsonMediaType)
            else -> null
        }

        builder.method(method, reqBody)
        return builder.build()
    }

    private suspend inline fun <reified T> executeJson(
        path: String,
        method: String = "GET",
        bodyJson: String? = null,
        includeAuth: Boolean = false,
        extraHeaders: Map<String, String> = emptyMap(),
        userIdOverride: String? = null,
        deviceIdOverride: String? = null
    ): T = withContext(Dispatchers.IO) {
        val snapBefore = prefs.current
        val reqUserId = if (includeAuth) (userIdOverride ?: snapBefore.userId)?.takeIf { it.isNotBlank() } else null
        val reqDeviceId = if (includeAuth) (deviceIdOverride ?: snapBefore.deviceId)?.takeIf { it.isNotBlank() } else null
        val hadAuth = includeAuth && reqUserId != null && reqDeviceId != null
        val request = buildRequest(
            path = path,
            method = method,
            bodyJson = bodyJson,
            includeAuth = includeAuth,
            extraHeaders = extraHeaders,
            userIdOverride = reqUserId,
            deviceIdOverride = reqDeviceId
        )
        httpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                if (hadAuth && response.code == 401) {
                    val current = prefs.current
                    if (current.userId == reqUserId && current.deviceId == reqDeviceId) {
                        onAuthRevoked?.invoke()
                    }
                }
                val parsedObj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                val parsedErrorCode = parsedObj?.get("error")?.jsonPrimitive?.content
                    ?: parsedObj?.get("code")?.jsonPrimitive?.content
                val parsedMessage = parsedObj?.get("message")?.jsonPrimitive?.content
                    ?: parsedErrorCode
                throw ApiException(
                    statusCode = response.code,
                    message = parsedMessage?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}",
                    errorCode = parsedErrorCode?.takeIf { it.isNotBlank() },
                    rawBody = raw
                )
            }
            if (T::class == Unit::class) {
                return@withContext Unit as T
            }
            json.decodeFromString<T>(raw)
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    // --- Auth & Profile ---

    suspend fun register(): AuthRegisterResponse =
        executeJson("/auth/register", method = "POST", bodyJson = "{}")

    suspend fun pair(code: String, oldUserId: String?): AuthRegisterResponse =
        executeJson(
            "/auth/pair",
            method = "POST",
            bodyJson = json.encodeToString(AuthPairRequest(code = code.trim(), oldUserId = oldUserId))
        )

    suspend fun getDevices(): List<DeviceInfo> =
        executeJson("/auth/devices", includeAuth = true)

    suspend fun unlinkDevice(deviceId: String) {
        executeJson<Unit>("/auth/devices/${enc(deviceId)}", method = "DELETE", includeAuth = true)
    }

    suspend fun unlinkAllDevices() {
        executeJson<Unit>("/auth/devices/all", method = "DELETE", includeAuth = true)
    }

    suspend fun deleteAccount(
        userIdOverride: String? = null,
        deviceIdOverride: String? = null
    ) {
        executeJson<Unit>(
            "/auth/account",
            method = "DELETE",
            includeAuth = true,
            userIdOverride = userIdOverride,
            deviceIdOverride = deviceIdOverride
        )
    }

    suspend fun getProfile(): UserProfile =
        executeJson("/auth/profile", includeAuth = true)

    /**
     * Fetches the profile (including `pairingCode`) for explicit credentials without mutating
     * current `prefs` or triggering `onAuthRevoked` for the active account.
     */
    suspend fun getProfileForCredentials(userId: String, deviceId: String): UserProfile =
        withContext(Dispatchers.IO) {
            val request = buildRequest(
                path = "/auth/profile",
                method = "GET",
                includeAuth = true,
                userIdOverride = userId,
                deviceIdOverride = deviceId
            )
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw ApiException(response.code, "HTTP ${response.code}")
                }
                json.decodeFromString<UserProfile>(raw)
            }
        }

    suspend fun updateProfile(req: UpdateUserProfileRequest): UserProfile =
        executeJson(
            "/auth/profile",
            method = "PATCH",
            bodyJson = json.encodeToString(req),
            includeAuth = true
        )

    // --- Sync ---

    suspend fun pushSync(req: SyncPushRequest): SyncPushResponse =
        executeJson(
            "/sync/push",
            method = "POST",
            bodyJson = json.encodeToString(req),
            includeAuth = true
        )

    suspend fun pullSync(since: String?): SyncPullResponse {
        val q = if (!since.isNullOrBlank()) "?since=${enc(since)}" else ""
        return executeJson("/sync/pull$q", includeAuth = true)
    }

    // --- Catalog & Search ---

    suspend fun searchTitles(query: String, typeFilter: String? = null): List<TitleSearchItem> {
        val wireType = when (typeFilter?.lowercase()) {
            "movie" -> "&type=movie"
            "series", "tv" -> "&type=tv"
            "book" -> "&type=book"
            else -> ""
        }
        return executeJson("/titles/search?q=${enc(query.trim())}$wireType")
    }

    suspend fun getPopularTitles(limit: Int = 12): List<TitleSearchItem> =
        executeJson("/titles/popular?limit=$limit")

    suspend fun getTitle(id: String): Title =
        executeJson("/titles/${enc(id)}")

    suspend fun getTmdbMetadata(type: TitleType, providerId: String): TmdbMetadata {
        val segment = if (type == TitleType.SERIES) "series" else "movie"
        return executeJson("/tmdb/$segment/${enc(providerId)}")
    }

    suspend fun getTvSeasons(providerId: String): List<SeasonOption> =
        executeJson("/tmdb/tv/${enc(providerId)}/seasons")

    suspend fun getTvEpisodes(providerId: String, seasonNumber: Int): List<EpisodeOption> =
        executeJson("/tmdb/tv/${enc(providerId)}/seasons/$seasonNumber")

    suspend fun resolveBookClassifications(isbn13s: List<String>): ResolveBookClassificationsResponse =
        executeJson(
            "/titles/book-classifications/resolve",
            method = "POST",
            bodyJson = json.encodeToString(ResolveBookClassificationsRequest(isbn13s))
        )

    // --- Logs & History ---

    suspend fun getLogsPage(
        limit: Int = 50,
        cursor: String? = null,
        contentType: String? = null,
        status: String? = null,
        origin: String? = null,
        ott: String? = null,
        place: String? = null,
        occasion: String? = null,
        query: String? = null
    ): TimelinePageResponse {
        val params = buildList {
            add("limit=$limit")
            add("sort=history")
            if (!cursor.isNullOrBlank()) add("cursor=${enc(cursor)}")
            if (!contentType.isNullOrBlank() && contentType != "ALL") add("contentType=${enc(contentType.lowercase())}")
            if (!status.isNullOrBlank() && status != "ALL") add("status=${enc(status)}")
            if (!origin.isNullOrBlank() && origin != "ALL") add("origin=${enc(origin)}")
            if (!ott.isNullOrBlank()) add("ott=${enc(ott)}")
            if (!place.isNullOrBlank()) add("place=${enc(place)}")
            if (!occasion.isNullOrBlank()) add("occasion=${enc(occasion)}")
            if (!query.isNullOrBlank()) add("q=${enc(query)}")
        }.joinToString("&")
        return executeJson("/logs/page?$params", includeAuth = true)
    }

    suspend fun getLogsByTitle(titleId: String, limit: Int = 1): List<WatchLog> =
        executeJson("/logs?titleId=${enc(titleId)}&limit=$limit", includeAuth = true)

    suspend fun getLogHistory(logId: String, limit: Int = 50): List<WatchLogHistory> =
        executeJson("/logs/${enc(logId)}/history?limit=$limit", includeAuth = true)

    // --- Share URL metadata resolver (direct HTML OG title extraction for opaque share links) ---

    suspend fun resolveSharedUrlTitle(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent())
                .header("Accept-Language", prefs.current.locale)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val html = resp.body?.string()?.take(65_536) ?: return@use null
                val ogMatch = Regex(
                    """<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""",
                    RegexOption.IGNORE_CASE
                ).find(html) ?: Regex(
                    """<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:title["']""",
                    RegexOption.IGNORE_CASE
                ).find(html)
                val titleMatch = ogMatch ?: Regex(
                    """<title[^>]*>([^<]+)</title>""",
                    RegexOption.IGNORE_CASE
                ).find(html)
                titleMatch?.groupValues?.getOrNull(1)
                    ?.replace("&amp;", "&")
                    ?.replace("&quot;", "\"")
                    ?.replace("&#39;", "'")
                    ?.trim()
            }
        }.getOrNull()
    }

    // --- Discussions & Together ---

    suspend fun getDiscussionsAll(limit: Int = 100): List<DiscussionListItem> =
        executeJson("/discussions/all?limit=$limit")

    suspend fun getDiscussionsLatest(limit: Int = 6, days: Int = 14): List<DiscussionListItem> =
        executeJson("/discussions/latest?limit=$limit&days=$days")

    suspend fun getDiscussionById(discussionId: String): DiscussionListItem =
        executeJson("/discussions/${enc(discussionId)}")

    suspend fun getDiscussionByTitle(titleId: String): Discussion? =
        runCatching {
            executeJson<Discussion>("/discussions?titleId=${enc(titleId)}")
        }.getOrNull()

    suspend fun createDiscussion(titleId: String): Discussion =
        executeJson(
            "/discussions",
            method = "POST",
            bodyJson = json.encodeToString(CreateDiscussionRequest(titleId)),
            includeAuth = true
        )

    suspend fun getComments(discussionId: String, limit: Int = 200): List<Comment> =
        executeJson("/discussions/${enc(discussionId)}/comments?limit=$limit")

    suspend fun createComment(discussionId: String, req: CreateCommentRequest): Comment =
        executeJson(
            "/discussions/${enc(discussionId)}/comments",
            method = "POST",
            bodyJson = json.encodeToString(req),
            includeAuth = true
        )

    suspend fun getMyReactions(discussionId: String): DiscussionReactionState =
        executeJson("/discussions/${enc(discussionId)}/reactions/me", includeAuth = true)

    suspend fun toggleReaction(discussionId: String, type: DiscussionReactionType): DiscussionReactionState =
        executeJson(
            "/discussions/${enc(discussionId)}/reactions",
            method = "PUT",
            bodyJson = json.encodeToString(ToggleReactionRequest(type)),
            includeAuth = true
        )

    // --- Recommendations, Report, Feedback, Analytics ---

    private fun parseRecommendationStateOrNull(raw: String): RecommendationState? {
        if (raw.isBlank()) return null
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            if (obj["quota"] != null && obj["items"] != null) {
                json.decodeFromString<RecommendationState>(raw)
            } else {
                null
            }
        }.getOrNull()
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            runCatching { cancel() }
        }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isCancelled) {
                    response.close()
                } else {
                    cont.resume(response)
                }
            }
        })
    }

    private suspend inline fun <reified T> executeRecommendationJson(
        client: OkHttpClient,
        path: String,
        method: String = "GET",
        bodyJson: String? = null,
        userId: String,
        deviceId: String,
        locale: String
    ): Pair<Int, T> = withContext(Dispatchers.IO) {
        val request = buildRequest(
            path = path,
            method = method,
            bodyJson = bodyJson,
            includeAuth = true,
            extraHeaders = mapOf("Cache-Control" to "no-store"),
            userIdOverride = userId,
            deviceIdOverride = deviceId,
            localeOverride = locale
        )
        client.newCall(request).awaitResponse().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                if (response.code == 401 && prefs.current.userId == userId) {
                    onAuthRevoked?.invoke()
                }
                val parsedState = parseRecommendationStateOrNull(raw)
                val parsedMessage = runCatching {
                    val obj = json.parseToJsonElement(raw).jsonObject
                    obj["message"]?.jsonPrimitive?.content
                        ?: obj["error"]?.jsonPrimitive?.content
                }.getOrNull()
                throw RecommendationApiException(
                    statusCode = response.code,
                    message = parsedMessage?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}",
                    state = parsedState
                )
            }
            if (T::class == Unit::class) {
                return@withContext response.code to (Unit as T)
            }
            response.code to json.decodeFromString<T>(raw)
        }
    }

    /** Legacy array endpoint kept for backward-compatibility verification with Android 2.0.4. */
    suspend fun getRecommendations(refresh: Boolean, excluded: Set<String>): List<RecommendationItem> {
        val params = buildList {
            if (refresh) add("refresh=true")
            excluded.forEach { add("excluded=${enc(it)}") }
        }.joinToString("&")
        val suffix = if (params.isNotEmpty()) "?$params" else ""
        return executeJson("/recommendations$suffix", includeAuth = true)
    }

    suspend fun getRecommendationState(
        userId: String = prefs.current.userId.orEmpty(),
        deviceId: String = prefs.current.deviceId.orEmpty(),
        locale: String = prefs.current.locale
    ): RecommendationState {
        val (_, state) = executeRecommendationJson<RecommendationState>(
            client = recommendationStateClient,
            path = "/recommendations/state",
            method = "GET",
            userId = userId,
            deviceId = deviceId,
            locale = locale
        )
        return state
    }

    suspend fun generateRecommendations(
        requestId: String,
        userId: String = prefs.current.userId.orEmpty(),
        deviceId: String = prefs.current.deviceId.orEmpty(),
        locale: String = prefs.current.locale
    ): RecommendationGenerateResult {
        val (statusCode, state) = executeRecommendationJson<RecommendationState>(
            client = recommendationGenerateClient,
            path = "/recommendations/generate",
            method = "POST",
            bodyJson = json.encodeToString(RecommendationGenerateRequest(requestId = requestId)),
            userId = userId,
            deviceId = deviceId,
            locale = locale
        )
        return RecommendationGenerateResult(statusCode = statusCode, state = state)
    }

    suspend fun putRecommendationExclusion(
        item: RecommendationExclusionItem,
        userId: String = prefs.current.userId.orEmpty(),
        deviceId: String = prefs.current.deviceId.orEmpty(),
        locale: String = prefs.current.locale
    ): RecommendationExclusion {
        val (_, exclusion) = executeRecommendationJson<RecommendationExclusion>(
            client = recommendationExclusionClient,
            path = "/recommendations/exclusions",
            method = "PUT",
            bodyJson = json.encodeToString(item),
            userId = userId,
            deviceId = deviceId,
            locale = locale
        )
        return exclusion
    }

    suspend fun deleteRecommendationExclusion(
        key: String,
        userId: String = prefs.current.userId.orEmpty(),
        deviceId: String = prefs.current.deviceId.orEmpty(),
        locale: String = prefs.current.locale
    ) {
        executeRecommendationJson<Unit>(
            client = recommendationExclusionClient,
            path = "/recommendations/exclusions/${enc(key)}",
            method = "DELETE",
            userId = userId,
            deviceId = deviceId,
            locale = locale
        )
    }

    suspend fun searchRecommendationCatalog(
        name: String,
        type: TitleType,
        year: Int? = null,
        author: String? = null,
        userId: String = prefs.current.userId.orEmpty(),
        deviceId: String = prefs.current.deviceId.orEmpty(),
        locale: String = prefs.current.locale
    ): List<TitleSearchItem> {
        val params = buildList {
            add("name=${enc(name.trim())}")
            add("type=${enc(type.wireValue)}")
            if (year != null) add("year=$year")
            if (!author.isNullOrBlank()) add("author=${enc(author.trim())}")
        }.joinToString("&")
        val (_, items) = executeRecommendationJson<List<TitleSearchItem>>(
            client = recommendationCatalogClient,
            path = "/recommendations/catalog?$params",
            method = "GET",
            userId = userId,
            deviceId = deviceId,
            locale = locale
        )
        return items
    }

    suspend fun getMyReport(
        recap: String? = null,
        userIdOverride: String? = null,
        deviceIdOverride: String? = null
    ): PersonalReport {
        val cleaned = recap?.trim()?.takeIf { it.isNotEmpty() }
        val suffix = if (cleaned != null) "?recap=${enc(cleaned)}" else ""
        return executeJson(
            path = "/nalytic/me/report$suffix",
            includeAuth = true,
            userIdOverride = userIdOverride,
            deviceIdOverride = deviceIdOverride
        )
    }

    /**
     * Renders a stateless 2026 Year-End Share Card PNG via Web `POST /{ko|en}/og/share-card`.
     * Intentionally omits all identity headers (`X-User-Id`, `X-Device-Id`, `X-Client-Id`) and cookies.
     */
    suspend fun renderYearEndShareCardPng(
        payload: YearEndShareCardPayload,
        locale: String
    ): ByteArray = withContext(Dispatchers.IO) {
        val lang = if (locale.trim().lowercase().startsWith("en")) "en" else "ko"
        val fullUrl = "${webRoot()}/$lang/og/share-card"
        val bodyJson = json.encodeToString(payload)
        val reqBuilder = Request.Builder()
            .url(fullUrl)
            .header("Accept", "image/png")
            .header("Accept-Language", lang)
            .header("X-Client-Platform", "android_native")
            .header("User-Agent", userAgent())
            .post(bodyJson.toRequestBody(jsonMediaType))
        val host = fullUrl.toHttpUrlOrNull()?.host.orEmpty()
        if (host.contains("ngrok", ignoreCase = true)) {
            reqBuilder.header("ngrok-skip-browser-warning", "true")
        }
        shareCardClient.newCall(reqBuilder.build()).awaitResponse().use { response ->
            val bytes = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                throw ApiException(response.code, "HTTP ${response.code}")
            }
            val contentType = response.header("Content-Type").orEmpty()
            val isPngHeader = bytes.size >= 8 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte()
            if (bytes.isEmpty() || (!contentType.startsWith("image/png", ignoreCase = true) && !isPngHeader)) {
                throw IOException("Unexpected share card content type: $contentType")
            }
            bytes
        }
    }

    suspend fun getFeedbackThreads(): List<FeedbackThreadSummary> =
        executeJson("/feedback/threads", includeAuth = true)

    suspend fun createFeedbackThread(
        category: FeedbackCategory,
        subject: String?,
        body: String
    ): FeedbackThreadDetail =
        executeJson(
            "/feedback/threads",
            method = "POST",
            bodyJson = json.encodeToString(
                CreateFeedbackThreadRequest(
                    category = category,
                    subject = subject?.trim()?.takeIf { it.isNotEmpty() },
                    body = body.trim()
                )
            ),
            includeAuth = true
        )

    suspend fun getFeedbackThreadDetail(threadId: String): FeedbackThreadDetail =
        executeJson("/feedback/threads/${enc(threadId)}", includeAuth = true)

    suspend fun sendFeedbackMessage(threadId: String, body: String): FeedbackThreadDetail =
        executeJson(
            "/feedback/threads/${enc(threadId)}/messages",
            method = "POST",
            bodyJson = json.encodeToString(CreateFeedbackMessageRequest(body.trim())),
            includeAuth = true
        )

    suspend fun getCalendarMonthPage(
        month: String,
        timeZone: String,
        contentType: String,
        includeWishlist: Boolean,
        limit: Int = 50,
        cursor: String? = null,
        userIdOverride: String? = null,
        deviceIdOverride: String? = null
    ): CalendarMonthPageResponse {
        val query = buildList {
            add("month=${enc(month)}")
            add("timeZone=${enc(timeZone)}")
            add("contentType=${enc(contentType)}")
            add("includeWishlist=$includeWishlist")
            add("limit=$limit")
            if (!cursor.isNullOrBlank()) add("cursor=${enc(cursor)}")
        }.joinToString("&")
        return executeJson(
            path = "/logs/calendar/month?$query",
            includeAuth = true,
            extraHeaders = mapOf("Cache-Control" to "no-store"),
            userIdOverride = userIdOverride,
            deviceIdOverride = deviceIdOverride
        )
    }

    suspend fun getCalendarRecall(
        timeZone: String,
        userIdOverride: String? = null,
        deviceIdOverride: String? = null
    ): RecallEvaluationResponse =
        executeJson(
            path = "/logs/calendar/recall?timeZone=${enc(timeZone)}",
            includeAuth = true,
            extraHeaders = mapOf("Cache-Control" to "no-store"),
            userIdOverride = userIdOverride,
            deviceIdOverride = deviceIdOverride
        )

    suspend fun trackAnalyticsEvent(req: TrackAnalyticsEventRequest): Boolean {
        return runCatching {
            val extra = mutableMapOf("X-Client-Id" to prefs.analyticsClientId)
            prefs.current.userId?.takeIf { it.isNotBlank() }?.let { extra["X-User-Id"] = it }
            executeJson<Unit>(
                "/nalytic/events",
                method = "POST",
                bodyJson = json.encodeToString(req),
                includeAuth = false,
                extraHeaders = extra
            )
            true
        }.getOrDefault(false)
    }

    suspend fun trackCalendarAnalyticsEvent(
        req: TrackAnalyticsEventRequest,
        explicitClientId: String,
        explicitOwnerUserId: String?
    ): CalendarEventSendOutcome = withContext(Dispatchers.IO) {
        val extra = mutableMapOf("X-Client-Id" to explicitClientId)
        explicitOwnerUserId?.takeIf { it.isNotBlank() }?.let { extra["X-User-Id"] = it }
        try {
            val request = buildRequest(
                path = "/nalytic/events",
                method = "POST",
                bodyJson = json.encodeToString(req),
                includeAuth = false,
                extraHeaders = extra
            )
            httpClient.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> CalendarEventSendOutcome.SENT
                    response.code == 400 -> CalendarEventSendOutcome.DROP_BAD_REQUEST
                    else -> CalendarEventSendOutcome.RETRYABLE_FAILURE
                }
            }
        } catch (_: IOException) {
            CalendarEventSendOutcome.RETRYABLE_FAILURE
        } catch (_: Exception) {
            CalendarEventSendOutcome.RETRYABLE_FAILURE
        }
    }

    suspend fun pingHealth(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = buildRequest("/discussions/all?limit=1")
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                "HTTP ${resp.code} (${prefs.current.apiBaseUrl})"
            }
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
