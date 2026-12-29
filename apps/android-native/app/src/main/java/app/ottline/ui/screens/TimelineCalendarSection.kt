package app.ottline.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.ottline.data.RecallUiModel
import app.ottline.domain.CalendarLoadState
import app.ottline.domain.CalendarMedia
import app.ottline.domain.RecordDate
import app.ottline.domain.TimelineCalendarHelper
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.ui.components.PosterImage
import app.ottline.ui.components.RecordFeelingBadge
import app.ottline.ui.components.tmdbResizeUrl
import app.ottline.ui.i18n.LocalAppLocale
import app.ottline.ui.i18n.OttlineStrings
import app.ottline.ui.i18n.tr
import app.ottline.ui.theme.LocalOttlinePalette
import coil3.compose.SubcomposeAsyncImage
import java.time.ZoneId

@Composable
private fun Modifier.onViewportImpression(
    key: Any,
    minVisibleFraction: Float = 0.2f,
    onVisible: () -> Unit
): Modifier {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnVisible by rememberUpdatedState(onVisible)
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var hasVisibleIntersection by remember(key) { mutableStateOf(false) }
    var reported by remember(key) { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(key, isResumed, hasVisibleIntersection) {
        if (!reported && isResumed && hasVisibleIntersection) {
            reported = true
            currentOnVisible()
        }
    }

    return this.onGloballyPositioned { coordinates ->
        if (reported || !coordinates.isAttached) return@onGloballyPositioned
        val size = coordinates.size
        val totalArea = size.width.toFloat() * size.height.toFloat()
        if (totalArea <= 0f) {
            hasVisibleIntersection = false
            return@onGloballyPositioned
        }
        val root = coordinates.findRootCoordinates()
        val rootSize = root.size
        val rootBounds = Rect(0f, 0f, rootSize.width.toFloat(), rootSize.height.toFloat())
        val clippedInRoot = root.localBoundingBoxOf(coordinates, clipBounds = true)
        val intersection = clippedInRoot.intersect(rootBounds)
        val visibleArea = if (intersection.width > 0f && intersection.height > 0f) {
            intersection.width * intersection.height
        } else {
            0f
        }
        hasVisibleIntersection = (visibleArea / totalArea) >= minVisibleFraction
    }
}

@Composable
fun CalendarViewSwitch(
    isCalendarMode: Boolean,
    onSelectCalendarMode: (Boolean) -> Unit,
    onVisible: () -> Unit,
    activeFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = true
) {
    val palette = LocalOttlinePalette.current
    val activeAccent = if (palette.isDark) palette.ink else palette.brandNavy
    val groupLabel = tr("타임라인 보기", "Timeline view")

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .onViewportImpression(
                key = "calendar_view_switch",
                minVisibleFraction = 0.2f,
                onVisible = onVisible
            )
            .semantics { contentDescription = groupLabel }
            .testTag("calendar_view_switch")
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            ViewSwitchSegment(
                label = tr("목록", "List"),
                icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                selected = !isCalendarMode,
                activeAccent = activeAccent,
                onClick = { onSelectCalendarMode(false) },
                modifier = Modifier
                    .weight(1f)
                    .then(if (!isCalendarMode) Modifier.focusRequester(activeFocusRequester) else Modifier)
                    .testTag("calendar_view_list")
            )
            ViewSwitchSegment(
                label = tr("달력", "Calendar"),
                icon = Icons.Outlined.CalendarMonth,
                selected = isCalendarMode,
                activeAccent = activeAccent,
                onClick = { onSelectCalendarMode(true) },
                modifier = Modifier
                    .weight(1f)
                    .then(if (isCalendarMode) Modifier.focusRequester(activeFocusRequester) else Modifier)
                    .testTag("calendar_view_calendar")
            )
        }
    }
}

@Composable
private fun ViewSwitchSegment(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    activeAccent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalOttlinePalette.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) palette.paperStrong else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, activeAccent) else null,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                this.selected = selected
                this.role = Role.Tab
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) activeAccent else palette.mutedInk,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) activeAccent else palette.mutedInk,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarFilterRow(
    media: CalendarMedia,
    includeWishlist: Boolean,
    onSelectMedia: (CalendarMedia) -> Unit,
    onToggleWishlist: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = true
) {
    val palette = LocalOttlinePalette.current
    val activeAccent = if (palette.isDark) palette.ink else palette.brandNavy
    val wishlistLabel = tr("아껴둔 이야기 포함", "Include saved for later")

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
    ) {
        listOf(
            CalendarMedia.ALL to tr("전체", "All"),
            CalendarMedia.VIDEO to tr("영상", "Video"),
            CalendarMedia.BOOK to tr("책", "Book")
        ).forEach { (option, label) ->
            val tabSelected = media == option
            FilterChip(
                selected = tabSelected,
                onClick = { onSelectMedia(option) },
                shape = RoundedCornerShape(8.dp),
                label = {
                    Text(
                        text = label,
                        fontWeight = if (tabSelected) FontWeight.SemiBold else FontWeight.Medium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = palette.card,
                    labelColor = palette.mutedInk,
                    selectedContainerColor = palette.paperStrong,
                    selectedLabelColor = activeAccent
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = tabSelected,
                    borderColor = palette.border,
                    selectedBorderColor = activeAccent,
                    borderWidth = 1.dp,
                    selectedBorderWidth = 1.dp
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("calendar_media_${option.queryParam}")
            )
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (includeWishlist) palette.paperStrong else palette.card,
            border = BorderStroke(1.dp, if (includeWishlist) activeAccent else palette.border),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .toggleable(
                    value = includeWishlist,
                    role = Role.Checkbox,
                    onValueChange = onToggleWishlist
                )
                .testTag("calendar_include_wishlist")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Checkbox(
                    checked = includeWishlist,
                    onCheckedChange = null,
                    colors = CheckboxDefaults.colors(
                        checkedColor = activeAccent,
                        uncheckedColor = palette.mutedInk,
                        checkmarkColor = if (palette.isDark) palette.background else Color.White
                    )
                )
                Text(
                    text = wishlistLabel,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (includeWishlist) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (includeWishlist) activeAccent else palette.ink,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun MonthlyCalendarCard(
    month: String,
    today: String,
    selectedDay: String?,
    records: List<WatchLog>,
    loadState: CalendarLoadState,
    asOf: String?,
    zoneId: ZoneId,
    onPreviousMonth: () -> Unit,
    onCurrentMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDay: (String) -> Unit,
    onRetry: () -> Unit,
    onLeaveRecord: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalAppLocale.current
    val palette = LocalOttlinePalette.current
    val activeAccent = if (palette.isDark) palette.ink else palette.brandNavy
    val currentMonth = today.take(7)

    val recordsByDay = remember(records, month, zoneId) {
        TimelineCalendarHelper.groupCalendarRecords(records, month, zoneId)
    }
    val weeks = remember(month) { TimelineCalendarHelper.calendarWeeks(month) }
    val weekdays = remember(locale) { TimelineCalendarHelper.weekdayShortLabels(locale) }

    var showDelayedLoading by remember { mutableStateOf(false) }
    LaunchedEffect(loadState) {
        if (loadState == CalendarLoadState.LOADING) {
            val startNs = withFrameNanos { it }
            while (withFrameNanos { it } - startNs < 300_000_000L) {
                // Wait 300ms on Compose's MonotonicFrameClock (Choreographer on device, mainClock in tests)
            }
            showDelayedLoading = true
        } else {
            showDelayedLoading = false
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
            .fillMaxWidth()
            .testTag("monthly_calendar_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            // Month header & navigation controls
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = RecordDate.formatCalendarMonthHeading(month, locale),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.ink,
                        modifier = Modifier
                            .semantics { heading() }
                            .testTag("calendar_month_heading")
                    )
                    if (showDelayedLoading) {
                        val loadingLabel = tr("이달 기록을 불러오고 있어요.", "Loading records for this month.")
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = activeAccent,
                            modifier = Modifier
                                .size(14.dp)
                                .semantics { contentDescription = loadingLabel }
                                .testTag("calendar_loading_indicator")
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onPreviousMonth,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("calendar_prev_month")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronLeft,
                            contentDescription = tr("이전 달", "Previous month"),
                            tint = palette.ink
                        )
                    }

                    val goTodayDesc = tr("이달로 이동", "Go to this month")
                    OutlinedButton(
                        onClick = onCurrentMonth,
                        enabled = month != currentMonth,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .semantics { contentDescription = goTodayDesc }
                            .testTag("calendar_today_month")
                    ) {
                        Text(
                            text = tr("이달", "This month"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1
                        )
                    }

                    IconButton(
                        onClick = onNextMonth,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("calendar_next_month")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = tr("다음 달", "Next month"),
                            tint = palette.ink
                        )
                    }
                }
            }

            // Status notice banner (shown for offline/partial/error/unconnected or confirmed empty month; LOADING uses non-shifting inline indicator)
            if (loadState != CalendarLoadState.LOADING &&
                (loadState != CalendarLoadState.COMPLETE || records.isEmpty())
            ) {
                CalendarStatusNotice(
                    loadState = loadState,
                    asOf = asOf,
                    zoneId = zoneId,
                    onRetry = onRetry,
                    onLeaveRecord = onLeaveRecord
                )
            }

            // 7-column weekday header
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                weekdays.forEach { dayName ->
                    Text(
                        text = dayName,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.mutedInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Calendar week rows
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                weeks.forEach { week ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        week.forEach { day ->
                            if (day == null) {
                                Spacer(modifier = Modifier.weight(1f))
                            } else {
                                val dayItems = recordsByDay[day].orEmpty()
                                CalendarDayCell(
                                    day = day,
                                    items = dayItems,
                                    isToday = day == today,
                                    isSelected = day == selectedDay,
                                    activeAccent = activeAccent,
                                    onClick = { onSelectDay(day) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarStatusNotice(
    loadState: CalendarLoadState,
    asOf: String?,
    zoneId: ZoneId,
    onRetry: () -> Unit,
    onLeaveRecord: () -> Unit
) {
    val locale = LocalAppLocale.current
    val palette = LocalOttlinePalette.current
    val activeAccent = if (palette.isDark) palette.ink else palette.brandNavy

    val message = when (loadState) {
        CalendarLoadState.LOADING -> tr("이달 기록을 불러오고 있어요.", "Loading records for this month.")
        CalendarLoadState.OFFLINE -> tr(
            "오프라인이에요. 이 기기에 저장된 기록을 보여드려요.",
            "You’re offline. Showing records kept on this device."
        )
        CalendarLoadState.PARTIAL -> tr(
            "이달 기록을 일부만 확인했어요. 다시 확인해 주세요.",
            "We could only check part of this month. Please try again."
        )
        CalendarLoadState.ERROR -> tr(
            "이달 기록을 불러오지 못했어요. 이 기기에 저장된 기록을 보여드려요.",
            "Couldn’t load this month. Showing records kept on this device."
        )
        CalendarLoadState.UNCONNECTED -> tr(
            "이 기기에 남겨둔 기록을 볼 수 있어요.",
            "You can browse the records kept on this device."
        )
        CalendarLoadState.COMPLETE -> tr(
            "이달에 남겨둔 기록이 아직 없어요.",
            "You haven’t kept any records this month yet."
        )
    }
    val showLastChecked = loadState in setOf(
        CalendarLoadState.OFFLINE,
        CalendarLoadState.PARTIAL,
        CalendarLoadState.ERROR
    )
    val lastCheckedFormatted = if (showLastChecked) {
        RecordDate.formatLastChecked(asOf, locale, zoneId)
    } else {
        null
    }
    val needsRetry = showLastChecked
    val showLeaveRecord = loadState == CalendarLoadState.COMPLETE || loadState == CalendarLoadState.UNCONNECTED

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = palette.paperStrong,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_status_notice")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.ink
                )
                if (!lastCheckedFormatted.isNullOrBlank()) {
                    Text(
                        text = tr("마지막 확인 $lastCheckedFormatted", "Last checked $lastCheckedFormatted"),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.mutedInk
                    )
                }
            }

            if (needsRetry) {
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("calendar_retry_button")
                ) {
                    Text(
                        text = tr("다시 확인하기", "Try again"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = activeAccent
                    )
                }
            } else if (showLeaveRecord) {
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = onLeaveRecord,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("calendar_leave_record_button")
                ) {
                    Text(
                        text = tr("기록 남기기", "Leave a record"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = activeAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    day: String,
    items: List<WatchLog>,
    isToday: Boolean,
    isSelected: Boolean,
    activeAccent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalAppLocale.current
    val palette = LocalOttlinePalette.current
    val cover = remember(items) { TimelineCalendarHelper.calendarDayCover(items) }
    val dayNumber = remember(day) { day.takeLast(2).toIntOrNull()?.toString() ?: day }
    val a11yLabel = remember(day, items.size, locale) {
        TimelineCalendarHelper.formatDayAccessibilityLabel(day, items.size, locale)
    }

    val cellBorder = when {
        isSelected -> BorderStroke(1.5.dp, activeAccent)
        isToday -> BorderStroke(1.dp, activeAccent.copy(alpha = 0.55f))
        else -> BorderStroke(1.dp, palette.border)
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (isSelected) palette.paperStrong else palette.background,
        border = cellBorder,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = a11yLabel
                role = Role.Button
                selected = isSelected
                testTag = "calendar_day_$day"
                onClick {
                    onClick()
                    true
                }
            }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp)
        ) {
            Text(
                text = dayNumber,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (isSelected || isToday) activeAccent else palette.mutedInk,
                maxLines = 1
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
            ) {
                if (cover != null) {
                    val coverUrl = (cover.seasonPosterUrl ?: cover.title.posterUrl)?.takeIf { it.isNotBlank() }
                    CalendarCellCover(
                        coverUrl = coverUrl,
                        titleName = cover.title.name,
                        titleType = cover.title.type,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (items.size > 1) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = activeAccent,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(2.dp)
                        ) {
                            Text(
                                text = "+${items.size - 1}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (palette.isDark) palette.background else Color.White,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarCellCover(
    coverUrl: String?,
    titleName: String,
    titleType: TitleType,
    modifier: Modifier = Modifier
) {
    val palette = LocalOttlinePalette.current
    val isBook = titleType == TitleType.BOOK
    val candidates = remember(coverUrl) {
        if (coverUrl.isNullOrBlank()) {
            emptyList()
        } else {
            val resized = tmdbResizeUrl(coverUrl, "w342")
            listOfNotNull(resized, coverUrl).distinct()
        }
    }
    var attemptIndex by remember(candidates) { mutableIntStateOf(0) }
    val activeUrl = candidates.getOrNull(attemptIndex)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (isBook) palette.paperStrong else palette.mutedBg)
            .border(0.5.dp, palette.border, RoundedCornerShape(4.dp))
    ) {
        if (activeUrl != null) {
            SubcomposeAsyncImage(
                model = activeUrl,
                contentDescription = null,
                contentScale = if (isBook) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = {
                    if (attemptIndex + 1 < candidates.size) {
                        attemptIndex += 1
                    } else {
                        attemptIndex = candidates.size
                    }
                },
                error = {
                    CalendarCellTitleFallback(titleName = titleName)
                }
            )
        } else {
            CalendarCellTitleFallback(titleName = titleName)
        }
    }
}

@Composable
private fun CalendarCellTitleFallback(titleName: String) {
    val palette = LocalOttlinePalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(2.dp)
    ) {
        Text(
            text = titleName,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Medium
            ),
            color = palette.mutedInk,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarDayDetailPanel(
    selectedDay: String?,
    items: List<WatchLog>,
    loadState: CalendarLoadState,
    onCloseDay: () -> Unit,
    onOpenRecord: (WatchLog) -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalAppLocale.current
    val palette = LocalOttlinePalette.current
    val activeAccent = if (palette.isDark) palette.ink else palette.brandNavy

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
            .fillMaxWidth()
            .testTag("calendar_day_panel")
    ) {
        if (selectedDay == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Text(
                    text = tr(
                        "날짜를 고르면 그날 남긴 기록을 펼칠 수 있어요.",
                        "Choose a day to see the records you kept."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.mutedInk
                )
            }
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = RecordDate.formatCalendarDayFull(selectedDay, locale),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.ink,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                            .testTag("calendar_day_panel_heading")
                    )
                    IconButton(
                        onClick = onCloseDay,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("calendar_close_day_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = tr("날짜별 기록 닫기", "Close records for this day"),
                            tint = palette.mutedInk
                        )
                    }
                }

                if (items.isEmpty()) {
                    val emptyCopy = if (loadState == CalendarLoadState.COMPLETE) {
                        tr("이날에 남겨둔 기록이 아직 없어요.", "You haven’t kept any records for this day yet.")
                    } else {
                        tr(
                            "이 날짜의 기록을 아직 모두 확인하지 못했어요.",
                            "We haven’t checked all the records for this day yet."
                        )
                    }
                    Text(
                        text = emptyCopy,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.mutedInk,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.forEach { log ->
                            CalendarDayRecordRow(
                                log = log,
                                activeAccent = activeAccent,
                                onClick = { onOpenRecord(log) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarDayRecordRow(
    log: WatchLog,
    activeAccent: Color,
    onClick: () -> Unit
) {
    val locale = LocalAppLocale.current
    val palette = LocalOttlinePalette.current
    var spoilerRevealed by rememberSaveable(log.id) { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = palette.background,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_record_${log.id}")
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            PosterImage(
                posterUrl = log.seasonPosterUrl ?: log.title.posterUrl,
                titleName = log.title.name,
                titleType = log.title.type,
                modifier = Modifier.size(width = 48.dp, height = 70.dp),
                widthBucket = "w342"
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = OttlineStrings.statusLabel(log.status, log.title.type, locale),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = activeAccent
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = log.title.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = palette.mutedInk,
                        modifier = Modifier.size(15.dp)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    RecordFeelingBadge(
                        rating = log.rating,
                        titleType = log.title.type,
                        iconSize = 14.dp,
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = palette.ink
                    )
                    if (log.seasonNumber != null) {
                        val ep = log.episodeNumber?.let { if (locale == "en") " · E$it" else " · ${it}화" }.orEmpty()
                        Text(
                            text = (if (locale == "en") "S${log.seasonNumber}" else "시즌 ${log.seasonNumber}") + ep,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.mutedInk
                        )
                    }
                    log.ott?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = palette.mutedInk)
                    }
                    log.place?.let {
                        Text(OttlineStrings.placeLabel(it, locale), style = MaterialTheme.typography.labelSmall, color = palette.mutedInk)
                    }
                    log.occasion?.let {
                        Text(OttlineStrings.occasionLabel(it, locale), style = MaterialTheme.typography.labelSmall, color = palette.mutedInk)
                    }
                }

                if (!log.note.isNullOrBlank()) {
                    if (log.spoiler && !spoilerRevealed) {
                        Text(
                            text = tr("스포일러 포함 문장 · 눌러서 보기", "Spoiler note · Tap to reveal"),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.subtleInk,
                            modifier = Modifier.clickable { spoilerRevealed = true }
                        )
                    } else {
                        Text(
                            text = log.note.trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.mutedInk,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimelineRecallCard(
    recall: RecallUiModel,
    zoneId: ZoneId,
    onVisible: (String) -> Unit,
    onOpen: (RecallUiModel) -> Unit,
    onDismiss: (RecallUiModel) -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalAppLocale.current
    val palette = LocalOttlinePalette.current
    val activeAccent = if (palette.isDark) palette.ink else palette.brandNavy
    val log = recall.record
    val windowLabel = remember(recall.window, locale) {
        TimelineCalendarHelper.recallWindowLabel(recall.window, locale)
    }
    var spoilerRevealed by rememberSaveable(log.id) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
            .fillMaxWidth()
            .onViewportImpression(
                key = recall.evaluationId,
                minVisibleFraction = 0.2f,
                onVisible = { onVisible(recall.evaluationId) }
            )
            .testTag("timeline_recall_card")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = tr("다시 꺼내 보는 기억", "A memory from your timeline"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = activeAccent
                    )
                    if (!windowLabel.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = palette.paperStrong,
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Text(
                                text = windowLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = palette.mutedInk,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { onDismiss(recall) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("timeline_recall_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = tr("회상 카드 닫기", "Dismiss memory card"),
                        tint = palette.mutedInk
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) {
                        onVisible(recall.evaluationId)
                        onOpen(recall)
                    }
                    .padding(vertical = 2.dp)
                    .testTag("timeline_recall_open")
            ) {
                PosterImage(
                    posterUrl = log.seasonPosterUrl ?: log.title.posterUrl,
                    titleName = log.title.name,
                    titleType = log.title.type,
                    modifier = Modifier.size(width = 52.dp, height = 76.dp),
                    widthBucket = "w342"
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = log.title.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            tint = palette.mutedInk,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = RecordDate.formatDisplayDate(log.watchedAt, locale, zoneId),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.mutedInk
                        )
                        RecordFeelingBadge(
                            rating = log.rating,
                            titleType = log.title.type,
                            iconSize = 14.dp,
                            textStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = palette.ink
                        )
                        log.ott?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = palette.mutedInk)
                        }
                        log.place?.let {
                            Text(OttlineStrings.placeLabel(it, locale), style = MaterialTheme.typography.labelSmall, color = palette.mutedInk)
                        }
                        log.occasion?.let {
                            Text(OttlineStrings.occasionLabel(it, locale), style = MaterialTheme.typography.labelSmall, color = palette.mutedInk)
                        }
                    }

                    if (!log.note.isNullOrBlank()) {
                        if (log.spoiler && !spoilerRevealed) {
                            Text(
                                text = tr("스포일러 포함 문장 · 눌러서 보기", "Spoiler note · Tap to reveal"),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.subtleInk,
                                modifier = Modifier.clickable { spoilerRevealed = true }
                            )
                        } else {
                            Text(
                                text = log.note.trim(),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mutedInk,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
