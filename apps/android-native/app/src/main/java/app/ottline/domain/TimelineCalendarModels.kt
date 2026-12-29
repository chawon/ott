package app.ottline.domain

import app.ottline.model.LogStatus
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class CalendarMedia(val queryParam: String, val filterKey: String) {
    ALL("all", "ALL"),
    VIDEO("video", "VIDEO"),
    BOOK("book", "BOOK");

    companion object {
        fun fromFilterKey(typeFilter: String?): CalendarMedia = when (typeFilter?.trim()?.uppercase()) {
            "BOOK" -> BOOK
            "VIDEO", "MOVIE", "SERIES", "TV" -> VIDEO
            else -> ALL
        }
    }
}

enum class CalendarLoadState {
    LOADING,
    COMPLETE,
    OFFLINE,
    PARTIAL,
    ERROR,
    UNCONNECTED
}

object TimelineCalendarHelper {
    private val MONTH_REGEX = Regex("""^\d{4}-(0[1-9]|1[0-2])$""")
    private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    private val ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE

    fun isValidMonthKey(month: String?): Boolean =
        !month.isNullOrBlank() && MONTH_REGEX.matches(month) && runCatching { YearMonth.parse(month) }.isSuccess

    fun isValidCalendarDay(day: String?): Boolean {
        if (day.isNullOrBlank() || !DATE_REGEX.matches(day)) return false
        return runCatching { LocalDate.parse(day, ISO_DATE).format(ISO_DATE) == day }.getOrDefault(false)
    }

    fun resolveEffectiveMonth(month: String?, today: String): String {
        if (isValidMonthKey(month)) return month!!
        return today.take(7)
    }

    fun shiftCalendarMonth(month: String, offset: Int): String {
        val parsed = runCatching { YearMonth.parse(month) }.getOrNull() ?: return month
        val shifted = parsed.plusMonths(offset.toLong())
        val formatted = "%04d-%02d".format(shifted.year, shifted.monthValue)
        return if (MONTH_REGEX.matches(formatted)) formatted else month
    }

    fun shiftCalendarDay(day: String, offset: Int): String {
        val parsed = runCatching { LocalDate.parse(day, ISO_DATE) }.getOrNull() ?: return day
        return parsed.plusDays(offset.toLong()).format(ISO_DATE)
    }

    fun calendarMonthBoundsMillis(month: String, zone: ZoneId): Pair<Long, Long> {
        val ym = YearMonth.parse(month)
        val fromMs = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val toMs = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return fromMs to toMs
    }

    /**
     * Builds Sunday-first 7-column weeks for [month], padded with `null` outside the month.
     */
    fun calendarWeeks(month: String): List<List<String?>> {
        val ym = runCatching { YearMonth.parse(month) }.getOrNull() ?: return emptyList()
        val firstDay = ym.atDay(1)
        val firstWeekday = firstDay.dayOfWeek.value % 7 // SUNDAY(7)->0, MONDAY(1)->1, ..., SATURDAY(6)->6
        val daysInMonth = ym.lengthOfMonth()
        val totalCells = ((firstWeekday + daysInMonth + 6) / 7) * 7
        val cells = List(totalCells) { index ->
            val dayOfMonth = index - firstWeekday + 1
            if (dayOfMonth in 1..daysInMonth) {
                ym.atDay(dayOfMonth).format(ISO_DATE)
            } else {
                null
            }
        }
        return cells.chunked(7)
    }

    fun weekdayShortLabels(locale: String): List<String> =
        if (locale == "en") {
            listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        } else {
            listOf("일", "월", "화", "수", "목", "금", "토")
        }

    fun matchesCalendarFilter(
        log: WatchLog,
        media: CalendarMedia,
        includeWishlist: Boolean
    ): Boolean {
        if (log.deletedAt != null || log.title.id.isBlank()) return false
        val statusAllowed = log.status == LogStatus.DONE ||
            log.status == LogStatus.IN_PROGRESS ||
            (includeWishlist && log.status == LogStatus.WISHLIST)
        if (!statusAllowed) return false
        return when (media) {
            CalendarMedia.ALL -> true
            CalendarMedia.BOOK -> log.title.type == TitleType.BOOK
            CalendarMedia.VIDEO -> log.title.type != TitleType.BOOK
        }
    }

    /**
     * Groups records into local calendar dates (`YYYY-MM-DD`) within [month], deduplicating by
     * `log.id` and sorting each day's entries by `watchedAt` instant descending, then `id` ascending.
     */
    fun groupCalendarRecords(
        logs: List<WatchLog>,
        month: String,
        zone: ZoneId = ZoneId.systemDefault()
    ): Map<String, List<WatchLog>> {
        val byDay = linkedMapOf<String, MutableList<WatchLog>>()
        val seen = HashSet<String>()
        for (log in logs) {
            if (!seen.add(log.id)) continue
            val day = RecordDate.recordDateInput(log.watchedAt, zone)
            if (!day.startsWith("$month-")) continue
            byDay.getOrPut(day) { mutableListOf() }.add(log)
        }
        val comparator = Comparator<WatchLog> { a, b ->
            val cmp = RecordDate.parseInstantMillis(b.watchedAt)
                .compareTo(RecordDate.parseInstantMillis(a.watchedAt))
            if (cmp != 0) cmp else a.id.compareTo(b.id)
        }
        byDay.values.forEach { it.sortWith(comparator) }
        return byDay
    }

    /**
     * Picks the representative cover record for a day cell: prefers the first `DONE` record with
     * a poster/cover image, falling back to the first record of that day.
     */
    fun calendarDayCover(logs: List<WatchLog>): WatchLog? =
        logs.firstOrNull { log ->
            log.status == LogStatus.DONE && !(log.seasonPosterUrl ?: log.title.posterUrl).isNullOrBlank()
        } ?: logs.firstOrNull()

    fun formatDayAccessibilityLabel(day: String, count: Int, locale: String): String {
        val fullDate = RecordDate.formatCalendarDayFull(day, locale)
        if (count <= 0) return fullDate
        return if (locale == "en") {
            if (count == 1) "$fullDate, 1 record" else "$fullDate, $count records"
        } else {
            "$fullDate, 기록 ${count}건"
        }
    }

    fun recallWindowLabel(window: String?, locale: String): String? = when (window) {
        "year" -> if (locale == "en") "Around a year ago" else "1년 전 이맘때"
        "six_months" -> if (locale == "en") "Around six months ago" else "반년 전 이맘때"
        "month" -> if (locale == "en") "Around a month ago" else "한 달 전 이맘때"
        else -> null
    }
}
