package app.ottline.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ottline.data.OttlineRepository
import app.ottline.data.local.PreferencesSnapshot
import app.ottline.domain.ResolvedYearEndRecap
import app.ottline.domain.YearEndCardTheme
import app.ottline.domain.YearEndRecapBuilder
import app.ottline.domain.YearEndRecapPeriod
import app.ottline.domain.YearEndRecapSource
import app.ottline.model.Occasion
import app.ottline.model.Place
import app.ottline.model.SeasonalRecap
import app.ottline.model.TitleType
import app.ottline.model.YearEndShareCardPayload
import app.ottline.ui.components.PosterImage
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.i18n.OttlineStrings
import app.ottline.ui.i18n.tr
import app.ottline.ui.theme.LocalOttlinePalette
import app.ottline.ui.util.CardExporter
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps the active KST instant fresh across screen resume (`ON_RESUME`), local log updates,
 * KST midnight rollovers, and the `2027-01-11T00:00:00+09:00` campaign end boundary so
 * open Home/Report screens never hold a stale recap window.
 */
@Composable
internal fun rememberLiveYearEndNow(
    triggerKey: Any? = null,
    clock: () -> Instant = { Instant.now() },
    checkIntervalCapMs: Long = 60_000L
): Instant {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestClock by rememberUpdatedState(clock)
    var resumeTick by remember { mutableIntStateOf(0) }
    var timerTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val sampledNow = clock()
    val currentNow = remember(triggerKey, resumeTick, timerTick, sampledNow) {
        latestClock()
    }

    LaunchedEffect(currentNow, checkIntervalCapMs) {
        val waitMs = YearEndRecapBuilder.millisUntilNextCheck(
            now = currentNow,
            maxSliceMs = checkIntervalCapMs
        )
        if (waitMs != null) {
            delay(waitMs)
            timerTick++
        }
    }

    return currentNow
}

internal data class YearEndRenderRequest(
    val userId: String,
    val locale: String,
    val payload: YearEndShareCardPayload
)

private data class RenderedYearEndCard(
    val request: YearEndRenderRequest,
    val pngBytes: ByteArray,
    val bitmap: Bitmap?
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YearEndRecapSection(
    period: YearEndRecapPeriod,
    resolved: ResolvedYearEndRecap,
    prefsSnapshot: PreferencesSnapshot,
    repository: OttlineRepository,
    postSaveGuidance: String?,
    onOpenTitleDetail: (String) -> Unit,
    onStartFirstRecord: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val locale = LocalAppLocale.current
    val palette = LocalOttlinePalette.current
    val scope = rememberCoroutineScope()

    val recap = resolved.recap
    var selectedThemeName by rememberSaveable { mutableStateOf(YearEndCardTheme.FILM.name) }
    val selectedTheme = remember(selectedThemeName) {
        runCatching { YearEndCardTheme.valueOf(selectedThemeName) }.getOrDefault(YearEndCardTheme.FILM)
    }
    // Privacy default OFF (`장소·상황 기본 해제`)
    var includeMoment by rememberSaveable { mutableStateOf(false) }

    val availableMoment = remember(recap) { recap?.let { YearEndRecapBuilder.moment(it) } }
    val effectiveIncludeMoment = availableMoment != null && includeMoment

    val renderRequest = remember(recap, selectedTheme, effectiveIncludeMoment, locale, prefsSnapshot.userId) {
        val payload = recap?.let {
            YearEndRecapBuilder.buildSharePayload(
                recap = it,
                theme = selectedTheme,
                includeMoment = effectiveIncludeMoment,
                format = "story"
            )
        }
        payload?.let {
            YearEndRenderRequest(
                userId = prefsSnapshot.userId.orEmpty(),
                locale = locale,
                payload = it
            )
        }
    }
    val latestRenderRequest by rememberUpdatedState(renderRequest)

    var renderedCard by remember { mutableStateOf<RenderedYearEndCard?>(null) }
    var renderingPreview by remember { mutableStateOf(false) }
    var exportingAction by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var trackedImpression by remember(prefsSnapshot.userId) { mutableStateOf(false) }

    val offlineErrorMsg = tr(
        "연말 공유 카드를 만들려면 인터넷 연결을 확인한 뒤 다시 시도해 주세요.",
        "Check your internet connection and try again to create your year-end share card."
    )
    val savedSuccessMsg = tr(
        "공유 카드를 갤러리에 저장했어요.",
        "Saved your share card to the gallery."
    )
    val saveFailedMsg = tr(
        "공유 카드를 저장하지 못했어요. 다시 시도해 주세요.",
        "Could not save your share card. Please try again."
    )
    val shareChooserTitle = tr("2026 연말 공유 카드", "2026 year-end share card")

    fun cardEventProps(payload: YearEndShareCardPayload): Map<String, Any?> = mapOf(
        "recapKey" to YearEndRecapBuilder.RECAP_KEY,
        "source" to resolved.source.wireValue,
        "theme" to payload.theme,
        "includeMoment" to (payload.moment != null),
        "totalLogs" to payload.totalLogs,
        "posterCount" to payload.posterItems.size
    )

    LaunchedEffect(recap != null, prefsSnapshot.userId) {
        if (!trackedImpression) {
            trackedImpression = true
            repository.trackEvent(
                "year_end_recap_impression",
                mapOf(
                    "recapKey" to YearEndRecapBuilder.RECAP_KEY,
                    "source" to resolved.source.wireValue,
                    "totalLogs" to (recap?.totalLogs ?: 0),
                    "posterCount" to (recap?.posters?.size ?: 0)
                )
            )
        }
    }

    LaunchedEffect(renderRequest, retryNonce) {
        val req = renderRequest ?: run {
            renderedCard = null
            renderingPreview = false
            previewError = null
            return@LaunchedEffect
        }
        if (renderedCard?.request == req) {
            previewError = null
            return@LaunchedEffect
        }
        if (!repository.isNetworkOnline()) {
            renderingPreview = false
            previewError = offlineErrorMsg
            return@LaunchedEffect
        }
        renderingPreview = true
        previewError = null
        try {
            val pngBytes = repository.api.renderYearEndShareCardPng(req.payload, req.locale)
            val bitmap = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
            }
            if (latestRenderRequest == req && repository.prefs.current.userId.orEmpty() == req.userId) {
                renderedCard = RenderedYearEndCard(request = req, pngBytes = pngBytes, bitmap = bitmap)
                previewError = null
                repository.trackEvent("year_end_recap_card_generate", cardEventProps(req.payload))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (latestRenderRequest == req) {
                previewError = offlineErrorMsg
            }
        } finally {
            if (latestRenderRequest == req) {
                renderingPreview = false
            }
        }
    }

    suspend fun ensureCurrentPngBytes(req: YearEndRenderRequest): ByteArray? {
        val cached = renderedCard
        if (cached != null && cached.request == req) return cached.pngBytes
        if (!repository.isNetworkOnline()) {
            statusIsError = true
            statusMessage = offlineErrorMsg
            previewError = offlineErrorMsg
            return null
        }
        return try {
            val bytes = repository.api.renderYearEndShareCardPng(req.payload, req.locale)
            val bitmap = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            if (latestRenderRequest != req || repository.prefs.current.userId.orEmpty() != req.userId) {
                return null
            }
            renderedCard = RenderedYearEndCard(request = req, pngBytes = bytes, bitmap = bitmap)
            previewError = null
            repository.trackEvent("year_end_recap_card_generate", cardEventProps(req.payload))
            bytes
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (latestRenderRequest == req) {
                statusIsError = true
                statusMessage = offlineErrorMsg
                previewError = offlineErrorMsg
            }
            null
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.brandNavy.copy(alpha = 0.30f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = tr("2026 연말 결산", "2026 Year-End Recap"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.ink
                )
                Text(
                    text = if (period.isJanuary) {
                        tr(
                            "2026년 전체 기록 (${period.startDate} ~ ${period.endDate})",
                            "Full 2026 timeline (${period.startDate} – ${period.endDate})"
                        )
                    } else {
                        tr(
                            "올해 지금까지 (${period.startDate} ~ ${period.endDate})",
                            "So far in 2026 (${period.startDate} – ${period.endDate})"
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedInk
                )
                if (resolved.source == YearEndRecapSource.LOCAL && !prefsSnapshot.userId.isNullOrBlank()) {
                    Text(
                        text = tr("이 기기에 저장된 기록 기준이에요.", "Based on records saved on this device."),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.brandNavy
                    )
                }
            }

            if (!postSaveGuidance.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.paperStrong,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = postSaveGuidance,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.ink,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (recap == null) {
                // 0-record or WISHLIST-only invitation state
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = tr(
                            "2026년 기억에 남은 한 편부터 남겨볼까요?",
                            "Start your 2026 recap with one title"
                        ),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.ink
                    )
                    Text(
                        text = if (resolved.hasWishlist) {
                            tr(
                                "담아둔 예정 작품 외에 올해 실제로 보고 읽은 작품을 한 편 남기면 연말 카드가 열려요.",
                                "Beyond your wishlist, keep one movie, series, or book you actually watched or read in 2026 to open your year-end card."
                            )
                        } else {
                            tr(
                                "올해 실제로 보고 읽은 영화·시리즈·책 한 편을 골라 ‘기록 남기기’를 누르면 바로 연말 공유 카드를 열 수 있어요.",
                                "Choose a movie, series, or book from 2026 and tap ‘Keep this record’ to open your year-end share card."
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.mutedInk
                    )
                    Button(
                        onClick = onStartFirstRecord,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.brandOrange,
                            contentColor = palette.onBrandOrange
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = tr("기록 남기기", "Keep a record"),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                val normalized = remember(recap) { YearEndRecapBuilder.normalizeTypeCounts(recap) }
                val counts = normalized.typeCounts.orEmpty()
                val movieCount = counts["movie"] ?: 0
                val seriesCount = counts["series"] ?: 0
                val bookCount = counts["book"] ?: 0
                val mediaSummary = buildList {
                    if (movieCount > 0) add(tr("영화 ${movieCount}편", "$movieCount movies"))
                    if (seriesCount > 0) add(tr("시리즈 ${seriesCount}편", "$seriesCount series"))
                    if (bookCount > 0) add(tr("책 ${bookCount}권", "$bookCount books"))
                }.joinToString(" · ")

                // 1-record dedicated 2:3 hero vs multi-record strip (never shows noteFillPct!)
                if (normalized.totalLogs == 1 && normalized.posters.size == 1) {
                    val only = normalized.posters.first()
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTitleDetail(only.titleId) }
                    ) {
                        PosterImage(
                            posterUrl = only.posterUrl,
                            titleName = only.title,
                            titleType = TitleType.fromWire(only.titleType),
                            modifier = Modifier
                                .width(104.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(8.dp)),
                            widthBucket = "w342"
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = tr("올해 내 타임라인에 남긴 소중한 한 편", "One story kept warm in 2026"),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.brandNavy
                            )
                            Text(
                                text = only.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (mediaSummary.isNotBlank()) {
                                Text(
                                    text = mediaSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.mutedInk
                                )
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr(
                                "올해 함께한 기록 ${normalized.totalLogs}건",
                                "${normalized.totalLogs} stories kept in 2026"
                            ),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.ink
                        )
                        if (mediaSummary.isNotBlank()) {
                            Text(
                                text = mediaSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mutedInk
                            )
                        }
                        if (normalized.posters.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(normalized.posters, key = { "yr2026_${it.titleId}" }) { p ->
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .width(80.dp)
                                            .clickable { onOpenTitleDetail(p.titleId) }
                                    ) {
                                        PosterImage(
                                            posterUrl = p.posterUrl,
                                            titleName = p.title,
                                            titleType = TitleType.fromWire(p.titleType),
                                            modifier = Modifier
                                                .width(80.dp)
                                                .aspectRatio(2f / 3f)
                                                .clip(RoundedCornerShape(6.dp)),
                                            widthBucket = "w342"
                                        )
                                        Text(
                                            text = p.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.mutedInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Style B (Cinema film) vs Style C (Postcard & ticket) selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr("공유 카드 스타일", "Share card style"),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.ink
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val filmSelected = selectedTheme == YearEndCardTheme.FILM
                        val postcardSelected = selectedTheme == YearEndCardTheme.POSTCARD
                        val selectedStateLabel = tr("선택됨", "Selected")
                        val unselectedStateLabel = tr("선택 안 됨", "Not selected")
                        FilterChip(
                            selected = filmSelected,
                            onClick = {
                                selectedThemeName = YearEndCardTheme.FILM.name
                                statusMessage = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            label = { Text(tr("시네마 필름", "Cinema film")) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .semantics {
                                    stateDescription = if (filmSelected) selectedStateLabel else unselectedStateLabel
                                }
                        )
                        FilterChip(
                            selected = postcardSelected,
                            onClick = {
                                selectedThemeName = YearEndCardTheme.POSTCARD.name
                                statusMessage = null
                            },
                            shape = RoundedCornerShape(8.dp),
                            label = { Text(tr("오픈 엽서 & 티켓", "Postcard & ticket")) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .semantics {
                                    stateDescription = if (postcardSelected) selectedStateLabel else unselectedStateLabel
                                }
                        )
                    }
                }

                // Opt-in moment toggle (hidden when no place/occasion exists)
                if (availableMoment != null) {
                    val momentSummary = buildList {
                        availableMoment.place?.let { Place.fromWire(it) }?.let { add(OttlineStrings.placeLabel(it, locale)) }
                        availableMoment.occasion?.let { Occasion.fromWire(it) }?.let { add(OttlineStrings.occasionLabel(it, locale)) }
                    }.joinToString(" · ")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = tr("장소·상황 카드에 담기", "Include place and occasion"),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = palette.ink
                            )
                            Text(
                                text = buildString {
                                    if (momentSummary.isNotBlank()) {
                                        append(momentSummary)
                                        append(" · ")
                                    }
                                    append(
                                        tr(
                                            "비공개 메모와 기록 연결 코드는 담기지 않아요.",
                                            "Private notes and connection codes are never included."
                                        )
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mutedInk
                            )
                        }
                        Switch(
                            checked = includeMoment,
                            onCheckedChange = {
                                includeMoment = it
                                statusMessage = null
                            }
                        )
                    }
                }

                // Live server PNG preview (or distinct local schematic preview while loading/offline)
                val matchingBitmap = renderedCard?.takeIf { it.request == renderRequest }?.bitmap
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selectedTheme == YearEndCardTheme.FILM) Color(0xFF12100E) else Color(0xFFF3EEE4),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .fillMaxWidth()
                            .aspectRatio(9f / 16f)
                    ) {
                        if (matchingBitmap != null) {
                            Image(
                                bitmap = matchingBitmap.asImageBitmap(),
                                contentDescription = tr("2026 연말 공유 카드 미리보기", "2026 year-end share card preview"),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            YearEndSchematicPreview(
                                recap = normalized,
                                theme = selectedTheme,
                                includeMoment = effectiveIncludeMoment,
                                locale = locale,
                                loading = renderingPreview
                            )
                        }
                    }
                }

                if (!previewError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.paperStrong,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = previewError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mutedInk,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { retryNonce++ },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.heightIn(min = 40.dp)
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr("다시 시도", "Retry"))
                            }
                        }
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (statusIsError) palette.danger else palette.brandNavy
                    )
                }

                // Export buttons: Share (brandOrange) & Save PNG
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            val req = latestRenderRequest ?: return@Button
                            if (exportingAction) return@Button
                            scope.launch {
                                exportingAction = true
                                statusMessage = null
                                try {
                                    val pngBytes = ensureCurrentPngBytes(req) ?: return@launch
                                    if (latestRenderRequest != req || repository.prefs.current.userId.orEmpty() != req.userId) {
                                        return@launch
                                    }
                                    val shareUrl = YearEndRecapBuilder.yearEndShareUrl(req.locale)
                                    val props = cardEventProps(req.payload)
                                    CardExporter.sharePngBytesWithCompletion(
                                        context = context,
                                        pngBytes = pngBytes,
                                        fileNamePrefix = "ottline_2026_${req.payload.theme}",
                                        chooserTitle = shareChooserTitle,
                                        shareText = shareUrl,
                                        onTargetChosen = {
                                            if (repository.prefs.current.userId.orEmpty() == req.userId) {
                                                repository.trackEvent("year_end_recap_card_web_share", props)
                                            }
                                        }
                                    )
                                } finally {
                                    exportingAction = false
                                }
                            }
                        },
                        enabled = !exportingAction && renderRequest != null,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.brandOrange,
                            contentColor = palette.onBrandOrange
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("이미지 공유", "Share image"), fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = {
                            val req = latestRenderRequest ?: return@OutlinedButton
                            if (exportingAction) return@OutlinedButton
                            scope.launch {
                                exportingAction = true
                                statusMessage = null
                                try {
                                    val pngBytes = ensureCurrentPngBytes(req) ?: return@launch
                                    if (latestRenderRequest != req || repository.prefs.current.userId.orEmpty() != req.userId) {
                                        return@launch
                                    }
                                    val saved = CardExporter.savePngBytesToGallery(
                                        context = context,
                                        pngBytes = pngBytes,
                                        fileNamePrefix = "ottline_2026_${req.payload.theme}"
                                    )
                                    if (saved.isSuccess && repository.prefs.current.userId.orEmpty() == req.userId) {
                                        repository.trackEvent("year_end_recap_card_download", cardEventProps(req.payload))
                                    }
                                    if (latestRenderRequest == req) {
                                        statusIsError = saved.isFailure
                                        statusMessage = if (saved.isSuccess) savedSuccessMsg else saveFailedMsg
                                    }
                                } finally {
                                    exportingAction = false
                                }
                            }
                        },
                        enabled = !exportingAction && renderRequest != null,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("사진 저장", "Save image"))
                    }
                }
            }
        }
    }
}

@Composable
private fun YearEndSchematicPreview(
    recap: SeasonalRecap,
    theme: YearEndCardTheme,
    includeMoment: Boolean,
    locale: String,
    loading: Boolean
) {
    val isFilm = theme == YearEndCardTheme.FILM
    val bgColor = if (isFilm) Color(0xFF12100E) else Color(0xFFF3EEE4)
    val labelBg = Color(0xFFF8F6F2)
    val ink = Color(0xFF0F0F0F)
    val navy = Color(0xFF1E4D8C)
    val orange = Color(0xFFFF9933)
    val signature = if (locale == "en") "2026 RECAP" else "오티티라인"
    val cardTitle = if (isFilm) {
        if (locale == "en") "2026 on the timeline" else "2026 그날의 온기"
    } else {
        if (locale == "en") "2026 Memory Ticket" else "2026 기억 보관표"
    }
    val momentText = if (includeMoment) {
        YearEndRecapBuilder.moment(recap)?.let { m ->
            buildList {
                m.place?.let { Place.fromWire(it) }?.let { add(OttlineStrings.placeLabel(it, locale)) }
                m.occasion?.let { Occasion.fromWire(it) }?.let { add(OttlineStrings.occasionLabel(it, locale)) }
            }.joinToString(" · ")
        }.orEmpty()
    } else ""

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            if (isFilm) {
                Text(
                    text = "▪ ▪ ▪  ▶ SCENE 01 · 2026  ▪ ▪ ▪",
                    color = orange,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("ottline", color = navy, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("ON THE TIMELINE", color = orange, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Representative posters area (strict 2:3 when single record)
            val firstPoster = recap.posters.firstOrNull()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
            ) {
                if (firstPoster != null) {
                    PosterImage(
                        posterUrl = firstPoster.posterUrl,
                        titleName = firstPoster.title,
                        titleType = TitleType.fromWire(firstPoster.titleType),
                        modifier = Modifier
                            .width(116.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(4.dp)),
                        widthBucket = "w342"
                    )
                }
                if (loading) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        CircularProgressIndicator(
                            color = orange,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = labelBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(10.dp)
                ) {
                    Text(
                        text = cardTitle,
                        color = ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = buildString {
                            append(
                                if (recap.totalLogs == 1) {
                                    if (locale == "en") "One story kept warm in 2026" else "올해 내 타임라인에 남긴 소중한 한 편"
                                } else {
                                    if (locale == "en") "${recap.totalLogs} stories together" else "올해 함께 모은 ${recap.totalLogs}편"
                                }
                            )
                            if (momentText.isNotBlank()) {
                                append(" · ")
                                append(momentText)
                            }
                        },
                        color = Color(0xFF55514B),
                        fontSize = 10.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Text("ON THE TIMELINE", color = orange, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                        Text(signature, color = navy, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
