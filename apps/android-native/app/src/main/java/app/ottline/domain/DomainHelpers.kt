package app.ottline.domain

import app.ottline.model.BookClassification
import app.ottline.model.DiscussionListItem
import app.ottline.model.LogStatus
import app.ottline.model.Occasion
import app.ottline.model.PersonalReport
import app.ottline.model.Place
import app.ottline.model.Provider
import app.ottline.model.SeasonalRecap
import app.ottline.model.SeasonalRecapPoster
import app.ottline.model.Title
import app.ottline.model.TitleSearchItem
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import app.ottline.model.YearEndShareCardPayload
import app.ottline.model.YearEndShareMoment
import app.ottline.model.YearEndSharePosterItem
import app.ottline.ui.i18n.OttlineStrings
import java.math.BigDecimal
import java.net.URI
import java.net.URLDecoder
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * Calendar-only date handling (faithful port of `apps/web/lib/recordDate.ts`).
 * - Never exposes time-of-day in UI.
 * - Preserves original ISO timestamp & timezone offset when calendar date is unchanged.
 */
object RecordDate {
    private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun nowIso(zone: ZoneId = ZoneId.systemDefault()): String =
        OffsetDateTime.now(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    fun todayInputDate(zone: ZoneId = ZoneId.systemDefault()): String =
        LocalDate.now(zone).format(DATE_FMT)

    fun recordDateInput(iso: String?, zone: ZoneId = ZoneId.systemDefault()): String {
        if (iso.isNullOrBlank()) return todayInputDate(zone)
        return parseToLocalDate(iso, zone)?.format(DATE_FMT) ?: todayInputDate(zone)
    }

    fun formatDisplayDate(iso: String?, locale: String, zone: ZoneId = ZoneId.systemDefault()): String {
        val ld = iso?.let { parseToLocalDate(it, zone) } ?: return ""
        return if (locale == "en") {
            ld.format(DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.ENGLISH))
        } else {
            "${ld.year}년 ${ld.monthValue}월 ${ld.dayOfMonth}일"
        }
    }

    /**
     * Matches `HomeTimelineView.tsx` `today`:
     * - ko: `"11월 7일 토요일"` (`month: "long", day: "numeric", weekday: "long"`)
     * - en: `"Sat, Nov 7"` (`month: "short", day: "numeric", weekday: "short"`)
     */
    fun formatHomeToday(
        locale: String,
        zone: ZoneId = ZoneId.systemDefault(),
        today: LocalDate = LocalDate.now(zone)
    ): String {
        return if (locale == "en") {
            today.format(DateTimeFormatter.ofPattern("EEE, MMM d", java.util.Locale.ENGLISH))
        } else {
            today.format(DateTimeFormatter.ofPattern("M월 d일 EEEE", java.util.Locale.KOREAN))
        }
    }

    /**
     * Matches `HomeTimelineView.tsx` `featuredDate`:
     * - ko: `"11월 7일 (토)"`
     * - en: `"Sat, November 7"`
     */
    fun formatFeaturedDate(iso: String?, locale: String, zone: ZoneId = ZoneId.systemDefault()): String {
        val ld = iso?.let { parseToLocalDate(it, zone) } ?: return ""
        return if (locale == "en") {
            ld.format(DateTimeFormatter.ofPattern("EEE, MMMM d", java.util.Locale.ENGLISH))
        } else {
            ld.format(DateTimeFormatter.ofPattern("M월 d일 (E)", java.util.Locale.KOREAN))
        }
    }

    /**
     * Matches `HomeTimelineView.tsx` month entries & `DiscussionList.tsx` `formatShortDate`:
     * - ko: `"11월 7일"`
     * - en: `"Nov 7"`
     */
    fun formatShortMonthDay(iso: String?, locale: String, zone: ZoneId = ZoneId.systemDefault()): String {
        val ld = iso?.let { parseToLocalDate(it, zone) } ?: return ""
        return if (locale == "en") {
            ld.format(DateTimeFormatter.ofPattern("MMM d", java.util.Locale.ENGLISH))
        } else {
            "${ld.monthValue}월 ${ld.dayOfMonth}일"
        }
    }

    fun monthKey(iso: String?, zone: ZoneId = ZoneId.systemDefault()): String {
        val ld = iso?.let { parseToLocalDate(it, zone) } ?: LocalDate.now(zone)
        return "%04d-%02d".format(ld.year, ld.monthValue)
    }

    fun formatMonthLabel(monthKey: String, locale: String): String {
        val parts = monthKey.split("-")
        if (parts.size != 2) return monthKey
        val year = parts[0].toIntOrNull() ?: return monthKey
        val month = parts[1].toIntOrNull() ?: return monthKey
        return if (locale == "en") {
            LocalDate.of(year, month, 1).format(DateTimeFormatter.ofPattern("MMM yyyy", java.util.Locale.ENGLISH))
        } else {
            "${year}년 ${month}월"
        }
    }

    fun formatCalendarMonthHeading(monthKey: String, locale: String): String {
        val parts = monthKey.split("-")
        if (parts.size != 2) return monthKey
        val year = parts[0].toIntOrNull() ?: return monthKey
        val month = parts[1].toIntOrNull() ?: return monthKey
        return if (locale == "en") {
            LocalDate.of(year, month, 1).format(DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH))
        } else {
            "${year}년 ${month}월"
        }
    }

    fun formatCalendarDayFull(dayIso: String, locale: String): String {
        val ld = runCatching { LocalDate.parse(dayIso, DATE_FMT) }.getOrNull() ?: return dayIso
        return if (locale == "en") {
            ld.format(DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", java.util.Locale.ENGLISH))
        } else {
            ld.format(DateTimeFormatter.ofPattern("yyyy년 M월 d일 EEEE", java.util.Locale.KOREAN))
        }
    }

    fun formatLastChecked(iso: String?, locale: String, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (iso.isNullOrBlank()) return null
        val instant = runCatching { Instant.parse(iso) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull()
            ?: return null
        val zdt = instant.atZone(zone)
        return if (locale == "en") {
            zdt.format(DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a", java.util.Locale.ENGLISH))
        } else {
            zdt.format(DateTimeFormatter.ofPattern("yyyy. M. d. HH:mm", java.util.Locale.KOREAN))
        }
    }

    fun formatMonthYearPart(monthKey: String): String {
        if (monthKey == "undated" || monthKey.length < 4) return ""
        return monthKey.take(4)
    }

    fun formatMonthShortPart(monthKey: String, locale: String): String {
        val parts = monthKey.split("-")
        if (parts.size != 2) return monthKey
        val year = parts[0].toIntOrNull() ?: return monthKey
        val month = parts[1].toIntOrNull() ?: return monthKey
        return if (locale == "en") {
            LocalDate.of(year, month, 1).format(DateTimeFormatter.ofPattern("MMM", java.util.Locale.ENGLISH))
        } else {
            "${month}월"
        }
    }

    fun resolveWatchedAt(
        selectedDate: String?,
        previousIso: String? = null,
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val trimmed = selectedDate?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return previousIso?.takeIf { it.isNotBlank() } ?: nowIso(zone)
        }
        val targetDate = runCatching { LocalDate.parse(trimmed, DATE_FMT) }.getOrNull()
            ?: return previousIso?.takeIf { it.isNotBlank() } ?: nowIso(zone)

        if (!previousIso.isNullOrBlank()) {
            val prevDate = parseToLocalDate(previousIso, zone)
            if (prevDate == targetDate) {
                return previousIso
            }
        }

        val zdt = ZonedDateTime.of(targetDate.atTime(12, 0), zone)
        return zdt.toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }

    fun parseInstantMillis(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        runCatching { return Instant.parse(iso).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(iso).toInstant().toEpochMilli() }
        runCatching {
            val ld = LocalDate.parse(iso.take(10), DATE_FMT)
            return ld.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return 0L
    }

    fun parseToLocalDate(iso: String, zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        runCatching { return OffsetDateTime.parse(iso).atZoneSameInstant(zone).toLocalDate() }
        runCatching { return Instant.parse(iso).atZone(zone).toLocalDate() }
        runCatching { return LocalDate.parse(iso.take(10), DATE_FMT) }
        return null
    }
}

/**
 * Qualitative feeling mapping (`ratingDisplay` in `apps/web/lib/utils.ts` + `RecordParts.tsx` parity).
 * - Valid ratings are finite numbers in `(0.0, 5.0]`.
 * - Buckets: `>= 4.5` -> `5`, `>= 3.0` -> `3`, `< 3.0` -> `1` (legacy 2 / 4 / 4.5 select a display bucket while keeping their saved numeric score until edited).
 */
object RecordFeelings {
    data class FeelingDisplay(
        val value: Int,
        val label: String
    )

    val PRESET_SCORES = listOf(5.0, 3.0, 1.0)

    fun isPresetScore(rating: Double?): Boolean =
        rating != null && rating.isFinite() && PRESET_SCORES.any { it == rating }

    fun resolveFeeling(rating: Double?, isBook: Boolean, locale: String): FeelingDisplay? {
        if (rating == null || !rating.isFinite() || rating <= 0.0 || rating > 5.0) return null
        val bucket = when {
            rating >= 4.5 -> 5
            rating >= 3.0 -> 3
            else -> 1
        }
        val label = when (bucket) {
            5 -> if (isBook) {
                if (locale == "en") "Life-changing" else "인생책"
            } else {
                if (locale == "en") "Excellent" else "최고예요"
            }
            3 -> if (isBook) {
                if (locale == "en") "Not bad" else "무난해요"
            } else {
                if (locale == "en") "Worth watching" else "볼만해요"
            }
            else -> if (locale == "en") "Disappointing" else "아쉬워요"
        }
        return FeelingDisplay(value = bucket, label = label)
    }

    fun feelingLabel(rating: Double?, isBook: Boolean, locale: String): String? =
        resolveFeeling(rating, isBook, locale)?.label
}

/**
 * Home & Timeline moment summaries (faithful port of `timelineMoments.ts`).
 */
object TimelineMoments {
    data class MomentChip<T>(val value: T, val count: Int)

    fun selectFeaturedMemory(logs: List<WatchLog>): WatchLog? {
        if (logs.isEmpty()) return null
        return logs.maxWithOrNull(
            compareBy<WatchLog> { scoreMemoryRichness(it) }
                .thenBy { RecordDate.parseInstantMillis(it.watchedAt) }
        )
    }

    private fun scoreMemoryRichness(log: WatchLog): Int {
        var score = 0
        if (!log.note.isNullOrBlank()) score += 4
        if (log.place != null) score += 2
        if (log.occasion != null) score += 2
        if (log.rating != null) score += 1
        if (!log.title.posterUrl.isNullOrBlank() || !log.seasonPosterUrl.isNullOrBlank()) score += 1
        return score
    }

    fun frequentPlaces(logs: List<WatchLog>, limit: Int = 3): List<MomentChip<Place>> {
        return logs.asSequence()
            .filter { it.status != LogStatus.WISHLIST }
            .mapNotNull { it.place }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<Place, Int>> { it.value }.thenBy { it.key.name })
            .take(limit)
            .map { MomentChip(it.key, it.value) }
    }

    fun frequentOccasions(logs: List<WatchLog>, limit: Int = 3): List<MomentChip<Occasion>> {
        return logs.asSequence()
            .filter { it.status != LogStatus.WISHLIST }
            .mapNotNull { it.occasion }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<Occasion, Int>> { it.value }.thenBy { it.key.name })
            .take(limit)
            .map { MomentChip(it.key, it.value) }
    }

    fun availableMonths(logs: List<WatchLog>, zone: ZoneId = ZoneId.systemDefault()): List<String> {
        val keys = logs.map { RecordDate.monthKey(it.watchedAt, zone) }.toSortedSet(compareByDescending { it })
        if (keys.isEmpty()) {
            return listOf(RecordDate.monthKey(null, zone))
        }
        return keys.toList()
    }
}

/**
 * Bookshelf & ISBN-13 normalization + KDC 000..900 grouping (faithful port of `bookshelf.ts`).
 */
object BookshelfBuilder {
    data class BookshelfBook(
        val key: String,
        val title: Title,
        val status: LogStatus,
        val loggedAt: String,
        val isbn13: String?,
        val classification: BookClassification?
    )

    data class BookshelfGroup(
        val major: Int,
        val code: String,
        val books: List<BookshelfBook>
    )

    data class Bookshelf(
        val books: List<BookshelfBook>,
        val groups: List<BookshelfGroup>,
        val recentBooks: List<BookshelfBook>,
        val unclassifiedBooks: List<BookshelfBook>,
        val categoryCount: Int
    )

    private fun isbn13CheckDigit(firstTwelveDigits: String): Char {
        var sum = 0
        for (i in 0 until 12) {
            val digit = firstTwelveDigits[i].digitToInt()
            sum += digit * if (i % 2 == 0) 1 else 3
        }
        return ('0'.code + ((10 - (sum % 10)) % 10)).toChar()
    }

    fun isValidIsbn13(value: String): Boolean {
        if (value.length != 13 || !value.all { it.isDigit() }) return false
        return isbn13CheckDigit(value.substring(0, 12)) == value[12]
    }

    fun isValidIsbn10(value: String): Boolean {
        if (!Regex("""^\d{9}[\dX]$""").matches(value)) return false
        var sum = 0
        for (i in 0 until 10) {
            val digit = if (value[i] == 'X') 10 else value[i].digitToInt()
            sum += digit * (10 - i)
        }
        return sum % 11 == 0
    }

    fun normalizeBookIsbn13(title: Title): String? {
        val providerIsbn = if (title.provider == Provider.NAVER || title.provider == Provider.KAKAO) {
            title.providerId.orEmpty()
        } else {
            ""
        }
        val raw13 = listOf(title.isbn13.orEmpty(), providerIsbn)
            .map { it.replace(Regex("""\D"""), "") }
            .firstOrNull { isValidIsbn13(it) }
        if (raw13 != null) return raw13

        val raw10 = listOf(title.isbn10.orEmpty(), providerIsbn)
            .map { it.uppercase().replace(Regex("""[^0-9X]"""), "") }
            .firstOrNull { isValidIsbn10(it) }
            ?: return null

        val firstTwelve = "978${raw10.substring(0, 9)}"
        return "$firstTwelve${isbn13CheckDigit(firstTwelve)}"
    }

    private fun bookIdentity(title: Title, isbn13: String?): String = when {
        !isbn13.isNullOrBlank() -> "isbn:$isbn13"
        title.provider != null && !title.providerId.isNullOrBlank() -> "provider:${title.provider}:${title.providerId}"
        else -> "title:${title.id}"
    }

    fun build(logs: List<WatchLog>, classifications: Collection<BookClassification> = emptyList()): Bookshelf {
        val byIsbn = classifications.associateBy { it.isbn13 }
        val unique = linkedMapOf<String, BookshelfBook>()

        for (log in logs) {
            if (log.deletedAt != null || log.title.type != TitleType.BOOK) continue
            val isbn13 = normalizeBookIsbn13(log.title)
            val key = bookIdentity(log.title, isbn13)
            val loggedAt = log.updatedAt ?: log.watchedAt
            val candidate = BookshelfBook(
                key = key,
                title = log.title,
                status = log.status,
                loggedAt = loggedAt,
                isbn13 = isbn13,
                classification = isbn13?.let { byIsbn[it] }
            )
            val existing = unique[key]
            if (existing == null || RecordDate.parseInstantMillis(candidate.loggedAt) > RecordDate.parseInstantMillis(existing.loggedAt)) {
                unique[key] = candidate
            }
        }

        val books = unique.values.sortedByDescending { RecordDate.parseInstantMillis(it.loggedAt) }
        val groups = (0..9).map { major ->
            BookshelfGroup(
                major = major,
                code = "${major}00",
                books = books.filter {
                    it.classification?.status == "RESOLVED" && it.classification.kdcMajor == major
                }
            )
        }
        val unclassified = books.filter {
            it.classification?.status != "RESOLVED" || it.classification.kdcMajor == null
        }

        return Bookshelf(
            books = books,
            groups = groups,
            recentBooks = books.take(8),
            unclassifiedBooks = unclassified,
            categoryCount = groups.count { it.books.isNotEmpty() }
        )
    }
}

/**
 * Local fallback & instant Personal Report builder (faithful port of `report.ts`).
 */
object PersonalReportBuilder {
    fun isH1RecapVisible(now: Instant): Boolean {
        val start = OffsetDateTime.parse("2026-07-01T00:00:00+09:00").toInstant()
        val end = OffsetDateTime.parse("2026-08-01T00:00:00+09:00").toInstant()
        return !now.isBefore(start) && now.isBefore(end)
    }

    private fun pct(num: Int, den: Int): Double {
        if (den <= 0) return 0.0
        return ((num.toDouble() / den.toDouble()) * 1000.0).roundToInt() / 10.0
    }

    private fun maxEntry(counts: Map<String, Int>): String =
        counts.maxByOrNull { it.value }?.key ?: "-"

    fun build(
        logs: List<WatchLog>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): PersonalReport {
        val active = logs.filter { it.deletedAt == null }
        if (active.isEmpty()) return PersonalReport()

        val total = active.size
        val thisMonthCount = active.count {
            val d = RecordDate.parseToLocalDate(it.watchedAt, zone)
            d != null && d.year == today.year && d.monthValue == today.monthValue
        }
        val doneCount = active.count { it.status == LogStatus.DONE }
        val ratedCount = active.count { it.rating != null }
        val notedCount = active.count { !it.note.isNullOrBlank() }

        val topType = maxEntry(active.groupingBy { it.title.type.wireValue }.eachCount())
        val topPlace = maxEntry(active.mapNotNull { it.place?.name }.groupingBy { it }.eachCount())
        val topOccasion = maxEntry(active.mapNotNull { it.occasion?.name }.groupingBy { it }.eachCount())

        val genreCounts = mutableMapOf<String, Int>()
        active.filter {
            val d = RecordDate.parseToLocalDate(it.watchedAt, zone)
            d != null && d.year == today.year && d.monthValue == today.monthValue
        }.forEach { log ->
            log.title.genres?.forEach { g ->
                if (g.isNotBlank()) genreCounts[g] = (genreCounts[g] ?: 0) + 1
            }
        }
        val monthlyTopGenreEntry = genreCounts.maxByOrNull { it.value }

        val uniqueDates = active.mapNotNull { RecordDate.parseToLocalDate(it.watchedAt, zone) }
            .toSortedSet()
            .toList()

        var longestStreak = 0
        var runStreak = 0
        var prevDate: LocalDate? = null
        for (d in uniqueDates) {
            runStreak = if (prevDate != null && ChronoUnit.DAYS.between(prevDate, d) == 1L) {
                runStreak + 1
            } else {
                1
            }
            if (runStreak > longestStreak) longestStreak = runStreak
            prevDate = d
        }

        var currentStreak = 0
        var cursorDate = today
        val dateSet = uniqueDates.toSet()
        if (!dateSet.contains(cursorDate) && dateSet.contains(cursorDate.minusDays(1))) {
            cursorDate = cursorDate.minusDays(1)
        }
        while (dateSet.contains(cursorDate)) {
            currentStreak++
            cursorDate = cursorDate.minusDays(1)
        }

        val latestLog = active.maxByOrNull { RecordDate.parseInstantMillis(it.watchedAt) }
        val lastDate = latestLog?.let { RecordDate.parseToLocalDate(it.watchedAt, zone) }
        val daysSinceLast = if (lastDate != null) {
            ChronoUnit.DAYS.between(lastDate, today).coerceAtLeast(0).toInt()
        } else 0

        // Previous week Monday..Sunday
        val currentMonday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val prevMonday = currentMonday.minusDays(7)
        val prevSunday = currentMonday.minusDays(1)
        val prevWeekItems = active.filter {
            val d = RecordDate.parseToLocalDate(it.watchedAt, zone)
            d != null && !d.isBefore(prevMonday) && !d.isAfter(prevSunday)
        }

        val continueSeries = active
            .filter { it.title.type == TitleType.SERIES }
            .groupBy { log ->
                val p = log.title.provider
                val pid = log.title.providerId?.trim()
                if (p != null && p != Provider.LOCAL && !pid.isNullOrEmpty()) {
                    "ext:${p.name}:$pid"
                } else {
                    "id:${log.title.id}"
                }
            }
            .values
            .mapNotNull { seriesLogs ->
                seriesLogs.maxWithOrNull(
                    compareBy<WatchLog> { RecordDate.parseToLocalDate(it.watchedAt, zone) ?: LocalDate.MIN }
                        .thenBy { RecordDate.parseInstantMillis(it.updatedAt ?: it.watchedAt) }
                        .thenBy { RecordDate.parseInstantMillis(it.watchedAt) }
                )
            }
            .filter { it.status == LogStatus.IN_PROGRESS }
            .maxByOrNull { RecordDate.parseInstantMillis(it.updatedAt ?: it.watchedAt) }

        val yearEndPeriod = YearEndRecapBuilder.period(now = today.atStartOfDay(YearEndRecapBuilder.KST_ZONE).plusHours(12).toInstant())
        val h1Start = LocalDate.of(today.year, 1, 1)
        val h1End = LocalDate.of(today.year, 6, 30)
        val h1Logs = active.filter {
            val d = RecordDate.parseToLocalDate(it.watchedAt, zone)
            d != null && !d.isBefore(h1Start) && !d.isAfter(h1End)
        }
        val seasonalRecap = when {
            yearEndPeriod != null -> YearEndRecapBuilder.summarizeLogs(active, yearEndPeriod).recap
            isH1RecapVisible(today) && h1Logs.isNotEmpty() -> SeasonalRecap(
                key = "${today.year}-H1",
                startDate = h1Start.toString(),
                endDate = h1End.toString(),
                totalLogs = h1Logs.size,
                topType = maxEntry(h1Logs.groupingBy { it.title.type.wireValue }.eachCount()),
                topPlace = maxEntry(h1Logs.mapNotNull { it.place?.name }.groupingBy { it }.eachCount()),
                topOccasion = maxEntry(h1Logs.mapNotNull { it.occasion?.name }.groupingBy { it }.eachCount()),
                doneRatePct = pct(h1Logs.count { it.status == LogStatus.DONE }, h1Logs.size),
                noteFillPct = pct(h1Logs.count { !it.note.isNullOrBlank() }, h1Logs.size),
                posters = toPosterList(h1Logs).take(6)
            )
            else -> null
        }

        return PersonalReport(
            totalLogs = total,
            thisMonthLogs = thisMonthCount,
            doneRatePct = pct(doneCount, total),
            ratingFillPct = pct(ratedCount, total),
            noteFillPct = pct(notedCount, total),
            topType = topType,
            topPlace = topPlace,
            topOccasion = topOccasion,
            streakDays = currentStreak,
            longestStreakDays = longestStreak,
            lastLoggedAt = latestLog?.watchedAt,
            previousWeekLogs = prevWeekItems.size,
            previousWeekPosters = toPosterList(prevWeekItems).take(6),
            monthlyTopGenre = monthlyTopGenreEntry?.key ?: "-",
            monthlyTopGenreCount = monthlyTopGenreEntry?.value ?: 0,
            daysSinceLastLog = daysSinceLast,
            continueSeriesTitleId = continueSeries?.title?.id,
            continueSeriesTitle = continueSeries?.title?.name,
            continueSeriesSeasonNumber = continueSeries?.seasonNumber,
            continueSeriesEpisodeNumber = continueSeries?.episodeNumber,
            seasonalRecap = seasonalRecap
        )
    }

    fun isH1RecapVisible(today: LocalDate = LocalDate.now(ZoneId.of("Asia/Seoul"))): Boolean {
        val visibleFrom = LocalDate.of(2026, 7, 1)
        val visibleUntil = LocalDate.of(2026, 8, 1)
        return !today.isBefore(visibleFrom) && today.isBefore(visibleUntil)
    }

    private fun toPosterList(logs: List<WatchLog>): List<SeasonalRecapPoster> {
        data class Candidate(
            val item: SeasonalRecapPoster,
            val bestRating: Double
        )
        return logs.groupBy { it.title.id }
            .map { (titleId, group) ->
                val ordered = group.sortedByDescending { RecordDate.parseInstantMillis(it.watchedAt) }
                val latest = ordered.first()
                val seasonPoster = ordered.firstNotNullOfOrNull { it.seasonPosterUrl?.takeIf { u -> u.isNotBlank() } }
                val basePoster = ordered.firstNotNullOfOrNull { it.title.posterUrl?.takeIf { u -> u.isNotBlank() } }
                val bestRating = ordered.mapNotNull { it.rating }.maxOrNull() ?: 0.0
                Candidate(
                    item = SeasonalRecapPoster(
                        titleId = titleId,
                        title = latest.title.name,
                        titleType = latest.title.type.wireValue,
                        posterUrl = seasonPoster ?: basePoster,
                        count = group.size,
                        lastLoggedAt = latest.watchedAt
                    ),
                    bestRating = bestRating
                )
            }
            .sortedWith(
                compareByDescending<Candidate> { !it.item.posterUrl.isNullOrBlank() }
                    .thenByDescending { it.bestRating }
                    .thenByDescending { it.item.count }
                    .thenByDescending { RecordDate.parseInstantMillis(it.item.lastLoggedAt) }
            )
            .map { it.item }
    }
}

// ============================================================================
// 2026 Year-End Recap Builder (`yearEndRecap.ts` / `yearEndShare.ts` / `publicCatalogCover.ts` parity)
// ============================================================================

data class YearEndRecapPeriod(
    val startDate: String,
    val endDate: String,
    val isJanuary: Boolean
)

enum class YearEndRecordIssue {
    WISHLIST,
    NEW_YEAR,
    OUTSIDE_YEAR
}

enum class YearEndRecapSource(val wireValue: String) {
    SERVER("server"),
    LOCAL("local")
}

enum class YearEndCardTheme(val wireValue: String) {
    FILM("film"),
    POSTCARD("postcard")
}

data class YearEndSummaryResult(
    val recap: SeasonalRecap?,
    val hasWishlist: Boolean
)

data class ResolvedYearEndRecap(
    val recap: SeasonalRecap?,
    val source: YearEndRecapSource,
    val hasWishlist: Boolean
)

object YearEndRecapBuilder {
    const val RECAP_KEY = "2026-YEAR"
    const val FIRST_DAY = "2026-01-01"
    const val LAST_DAY = "2026-12-31"
    val KST_ZONE: ZoneId = ZoneId.of("Asia/Seoul")
    val VISIBLE_FROM: Instant = OffsetDateTime.parse("2026-12-01T00:00:00+09:00").toInstant()
    val VISIBLE_UNTIL: Instant = OffsetDateTime.parse("2027-01-11T00:00:00+09:00").toInstant()
    val MEDIA_ORDER: List<String> = listOf("movie", "series", "book")

    private val TMDB_PATH_REGEX = Regex("""^/t/p/(?:w\d+|original)/[\w.-]+$""")
    private val TMDB_SIZE_REGEX = Regex("""/p/[^/]+/""")
    private val KAKAO_BOOK_PATH_REGEX = Regex("""^/lbook/image/\d+$""")
    private val DIGITS_ONLY_REGEX = Regex("""^\d+$""")
    private val GOOGLE_BOOK_ID_REGEX = Regex("""^[\w-]+$""")
    private val NAVER_BOOK_PATH_REGEX = Regex("""^/(?:cover/|main_)[\w./-]+$""")

    fun period(now: Instant = Instant.now()): YearEndRecapPeriod? {
        if (now.isBefore(VISIBLE_FROM) || !now.isBefore(VISIBLE_UNTIL)) return null
        val today = now.atZone(KST_ZONE).toLocalDate().toString()
        val isJanuary = today > LAST_DAY
        return YearEndRecapPeriod(
            startDate = FIRST_DAY,
            endDate = if (isJanuary) LAST_DAY else today,
            isJanuary = isJanuary
        )
    }

    /**
     * Returns the next KST calendar boundary relevant to the 2026 Year-End Recap window:
     * - Before campaign start -> `VISIBLE_FROM` (`2026-12-01T00:00:00+09:00`)
     * - During campaign -> next KST midnight (`00:00:00+09:00`), capped at `VISIBLE_UNTIL`
     *   (`2027-01-11T00:00:00+09:00`)
     * - At or after `VISIBLE_UNTIL` -> `null`
     */
    fun nextBoundaryInstant(now: Instant = Instant.now()): Instant? {
        if (now.isBefore(VISIBLE_FROM)) return VISIBLE_FROM
        if (!now.isBefore(VISIBLE_UNTIL)) return null
        val nextKstMidnight = now.atZone(KST_ZONE)
            .toLocalDate()
            .plusDays(1)
            .atStartOfDay(KST_ZONE)
            .toInstant()
        return if (nextKstMidnight.isBefore(VISIBLE_UNTIL)) nextKstMidnight else VISIBLE_UNTIL
    }

    fun millisUntilNextCheck(now: Instant = Instant.now(), maxSliceMs: Long = 60_000L): Long? {
        val boundary = nextBoundaryInstant(now) ?: return null
        val remaining = Duration.between(now, boundary).toMillis()
        val withBuffer = (remaining + 50L).coerceAtLeast(100L)
        return withBuffer.coerceAtMost(maxSliceMs.coerceAtLeast(100L))
    }

    /**
     * Deterministic content signature for local logs + active period so ReportScreen re-queries
     * `GET /api/me/report?recap=2026-YEAR` whenever status/date/rating/place/occasion/poster changes
     * (even when `logs.size` is unchanged, e.g. `WISHLIST -> DONE`) and never reverts to a stale
     * pre-edit server recap.
     */
    fun logsDigest(logs: List<WatchLog>, period: YearEndRecapPeriod?): String {
        val sb = StringBuilder()
        sb.append(period?.startDate ?: "none")
        sb.append('|')
        sb.append(period?.endDate ?: "none")
        sb.append('|')
        sb.append(period?.isJanuary ?: false)
        logs.asSequence()
            .filter { it.deletedAt == null }
            .sortedBy { it.id }
            .forEach { log ->
                sb.append('\n')
                sb.append(log.id).append('|')
                sb.append(log.status.name).append('|')
                sb.append(log.watchedAt).append('|')
                sb.append(log.updatedAt.orEmpty()).append('|')
                sb.append(log.rating?.toString().orEmpty()).append('|')
                sb.append(log.place?.name.orEmpty()).append('|')
                sb.append(log.occasion?.name.orEmpty()).append('|')
                sb.append(log.seasonPosterUrl.orEmpty()).append('|')
                sb.append(log.title.id).append('|')
                sb.append(log.title.type.wireValue).append('|')
                sb.append(log.title.name).append('|')
                sb.append(log.title.posterUrl.orEmpty())
            }
        return sb.toString()
    }

    fun recordIssue(log: WatchLog, period: YearEndRecapPeriod): YearEndRecordIssue? {
        if (log.status == LogStatus.WISHLIST) return YearEndRecordIssue.WISHLIST
        val rawIso = log.watchedAt.ifBlank { log.createdAt }
        val day = RecordDate.parseToLocalDate(rawIso, KST_ZONE)?.toString() ?: return YearEndRecordIssue.OUTSIDE_YEAR
        if (period.isJanuary && day > LAST_DAY) return YearEndRecordIssue.NEW_YEAR
        if (day < period.startDate || day > period.endDate) return YearEndRecordIssue.OUTSIDE_YEAR
        return null
    }

    private fun preferredRecordComparator(tieByLogId: Boolean): Comparator<WatchLog> =
        Comparator { a, b ->
            val doneCmp = (if (b.status == LogStatus.DONE) 1 else 0) - (if (a.status == LogStatus.DONE) 1 else 0)
            if (doneCmp != 0) return@Comparator doneCmp

            val ratingA = a.rating?.takeIf { it >= 3.0 } ?: 0.0
            val ratingB = b.rating?.takeIf { it >= 3.0 } ?: 0.0
            val ratingCmp = ratingB.compareTo(ratingA)
            if (ratingCmp != 0) return@Comparator ratingCmp

            val msA = RecordDate.parseInstantMillis(a.watchedAt.ifBlank { a.createdAt })
            val msB = RecordDate.parseInstantMillis(b.watchedAt.ifBlank { b.createdAt })
            val msCmp = msB.compareTo(msA)
            if (msCmp != 0) return@Comparator msCmp

            if (tieByLogId) {
                a.id.lowercase().compareTo(b.id.lowercase())
            } else {
                a.title.id.lowercase().compareTo(b.title.id.lowercase())
            }
        }

    private fun topCode(counts: Map<String, Int>): String =
        counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()
            ?.key ?: "-"

    private fun roundPct(num: Int, den: Int): Double {
        if (den <= 0) return 0.0
        return ((num.toDouble() / den.toDouble()) * 1000.0).roundToInt() / 10.0
    }

    fun summarizeLogs(logs: List<WatchLog>, period: YearEndRecapPeriod): YearEndSummaryResult {
        val titles = LinkedHashMap<String, MutableList<WatchLog>>()
        val types = mutableMapOf<String, Int>()
        val places = mutableMapOf<String, Int>()
        val occasions = mutableMapOf<String, Int>()
        var totalLogs = 0
        var doneCount = 0
        var noteCount = 0
        var hasWishlist = false

        for (log in logs) {
            if (log.deletedAt != null) continue
            val rawIso = log.watchedAt.ifBlank { log.createdAt }
            val day = RecordDate.parseToLocalDate(rawIso, KST_ZONE)?.toString() ?: continue
            if (day < period.startDate || day > period.endDate) continue
            if (log.status == LogStatus.WISHLIST) {
                hasWishlist = true
                continue
            }
            if (log.status != LogStatus.DONE && log.status != LogStatus.IN_PROGRESS) continue

            totalLogs++
            if (log.status == LogStatus.DONE) doneCount++
            if (!log.note.isNullOrBlank()) noteCount++
            val typeWire = log.title.type.wireValue
            types[typeWire] = (types[typeWire] ?: 0) + 1
            log.place?.name?.let { places[it] = (places[it] ?: 0) + 1 }
            log.occasion?.name?.let { occasions[it] = (occasions[it] ?: 0) + 1 }
            titles.getOrPut(log.title.id) { mutableListOf() }.add(log)
        }

        if (totalLogs == 0) {
            return YearEndSummaryResult(recap = null, hasWishlist = hasWishlist)
        }

        val withinGroupCmp = preferredRecordComparator(tieByLogId = true)
        val acrossGroupCmp = preferredRecordComparator(tieByLogId = false)
        val rankedGroups = titles.values
            .map { group -> group.sortedWith(withinGroupCmp) }
            .sortedWith { gA, gB -> acrossGroupCmp.compare(gA.first(), gB.first()) }

        val posters = rankedGroups.take(6).map { group ->
            val best = group.first()
            val poster = group.firstNotNullOfOrNull { rec ->
                rec.seasonPosterUrl?.trim()?.takeIf { it.isNotEmpty() }
                    ?: rec.title.posterUrl?.trim()?.takeIf { it.isNotEmpty() }
            }
            val latestIso = group.maxByOrNull { RecordDate.parseInstantMillis(it.watchedAt.ifBlank { it.createdAt }) }
                ?.watchedAt
                ?.ifBlank { best.createdAt }
                ?: best.watchedAt
            SeasonalRecapPoster(
                titleId = best.title.id,
                title = best.title.name,
                titleType = best.title.type.wireValue,
                posterUrl = poster,
                count = group.size,
                lastLoggedAt = latestIso
            )
        }

        val normalizedTypeCounts = linkedMapOf(
            "movie" to (types["movie"] ?: 0),
            "series" to (types["series"] ?: 0),
            "book" to (types["book"] ?: 0)
        )

        val recap = SeasonalRecap(
            key = RECAP_KEY,
            startDate = period.startDate,
            endDate = period.endDate,
            totalLogs = totalLogs,
            topType = topCode(types),
            topPlace = topCode(places),
            topOccasion = topCode(occasions),
            doneRatePct = roundPct(doneCount, totalLogs),
            noteFillPct = roundPct(noteCount, totalLogs),
            posters = posters,
            typeCounts = normalizedTypeCounts
        )
        return YearEndSummaryResult(recap = recap, hasWishlist = hasWishlist)
    }

    fun resolveRecap(
        period: YearEndRecapPeriod,
        localLogs: List<WatchLog>,
        hasPendingSync: Boolean,
        serverReport: PersonalReport?,
        serverReportFresh: Boolean = true
    ): ResolvedYearEndRecap {
        val localSummary = summarizeLogs(localLogs, period)
        val validServerRecap = if (serverReportFresh) {
            serverReport?.seasonalRecap?.takeIf { candidate ->
                candidate.key == RECAP_KEY &&
                    candidate.startDate == period.startDate &&
                    candidate.endDate == period.endDate &&
                    candidate.totalLogs > 0 &&
                    candidate.posters.isNotEmpty()
            }?.let { normalizeTypeCounts(it) }
        } else {
            null
        }

        if (hasPendingSync || !serverReportFresh || (validServerRecap == null && localSummary.recap != null)) {
            return ResolvedYearEndRecap(
                recap = localSummary.recap,
                source = YearEndRecapSource.LOCAL,
                hasWishlist = localSummary.hasWishlist
            )
        }
        if (validServerRecap != null) {
            return ResolvedYearEndRecap(
                recap = validServerRecap,
                source = YearEndRecapSource.SERVER,
                hasWishlist = localSummary.hasWishlist
            )
        }
        return ResolvedYearEndRecap(
            recap = null,
            source = if (serverReport != null && serverReportFresh) YearEndRecapSource.SERVER else YearEndRecapSource.LOCAL,
            hasWishlist = localSummary.hasWishlist
        )
    }

    fun normalizeTypeCounts(recap: SeasonalRecap): SeasonalRecap {
        val existing = recap.typeCounts
        val m = existing?.get("movie")?.coerceAtLeast(0) ?: 0
        val s = existing?.get("series")?.coerceAtLeast(0) ?: 0
        val b = existing?.get("book")?.coerceAtLeast(0) ?: 0
        if (existing != null && m + s + b == recap.totalLogs) {
            return recap.copy(typeCounts = linkedMapOf("movie" to m, "series" to s, "book" to b))
        }
        val inferred = mutableMapOf("movie" to 0, "series" to 0, "book" to 0)
        for (p in recap.posters) {
            val k = TitleType.fromWire(p.titleType).wireValue
            inferred[k] = (inferred[k] ?: 0) + p.count.coerceAtLeast(1)
        }
        val inferredSum = inferred.values.sum()
        if (inferredSum == recap.totalLogs) {
            return recap.copy(typeCounts = linkedMapOf("movie" to (inferred["movie"] ?: 0), "series" to (inferred["series"] ?: 0), "book" to (inferred["book"] ?: 0)))
        }
        val fallbackKey = when (recap.topType.lowercase()) {
            "series", "tv" -> "series"
            "book" -> "book"
            else -> "movie"
        }
        val diff = recap.totalLogs - inferredSum
        if (diff > 0) {
            inferred[fallbackKey] = (inferred[fallbackKey] ?: 0) + diff
            return recap.copy(typeCounts = linkedMapOf("movie" to (inferred["movie"] ?: 0), "series" to (inferred["series"] ?: 0), "book" to (inferred["book"] ?: 0)))
        }
        return recap.copy(
            typeCounts = linkedMapOf(
                "movie" to if (fallbackKey == "movie") recap.totalLogs else 0,
                "series" to if (fallbackKey == "series") recap.totalLogs else 0,
                "book" to if (fallbackKey == "book") recap.totalLogs else 0
            )
        )
    }

    fun moment(recap: SeasonalRecap): YearEndShareMoment? {
        val place = recap.topPlace.trim().takeIf { it.isNotEmpty() && it != "-" }
            ?.let { Place.fromWire(it)?.name }
        val occasion = recap.topOccasion.trim().takeIf { it.isNotEmpty() && it != "-" }
            ?.let { Occasion.fromWire(it)?.name }
        if (place == null && occasion == null) return null
        return YearEndShareMoment(place = place, occasion = occasion)
    }

    private fun parseQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        for (pair in rawQuery.split("&")) {
            val idx = pair.indexOf('=')
            val k = if (idx >= 0) pair.substring(0, idx) else pair
            if (k == key) {
                val rawVal = if (idx >= 0) pair.substring(idx + 1) else ""
                return runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrNull()
            }
        }
        return null
    }

    private fun originalBookCoverUrl(source: String): String {
        val uri = runCatching { URI(source.trim()) }.getOrNull() ?: return source
        val host = uri.host?.lowercase().orEmpty()
        // Kakao thumbnail proxy `search1.kakaocdn.net/thumb/.../?fname=https%3A%2F%2Ft1.daumcdn.net%2Flbook%2Fimage%2F...`
        if (host.endsWith("kakaocdn.net") && uri.path.orEmpty().contains("/thumb/")) {
            val fname = parseQueryParam(uri.rawQuery, "fname")
            if (!fname.isNullOrBlank()) return fname
        }
        return source
    }

    /**
     * Faithful port of `apps/web/lib/publicCatalogCover.ts` — allows only canonical public catalog
     * cover hosts so no private or untrusted URL is ever passed to `POST /{locale}/og/share-card`.
     */
    fun publicCatalogCoverUrl(source: String?): String? {
        val raw = source?.trim()?.takeIf { it.isNotEmpty() && it.length <= 2048 } ?: return null
        val candidate = originalBookCoverUrl(raw)
        if (candidate.length > 2048) return null
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        if (!uri.userInfo.isNullOrEmpty() || uri.port != -1) return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.path.orEmpty()

        return when {
            host == "image.tmdb.org" && TMDB_PATH_REGEX.matches(path) -> {
                "https://image.tmdb.org${path.replaceFirst(TMDB_SIZE_REGEX, "/p/w780/")}"
            }
            host == "t1.daumcdn.net" && KAKAO_BOOK_PATH_REGEX.matches(path) -> {
                val ts = parseQueryParam(uri.rawQuery, "timestamp")
                val suffix = if (ts != null && DIGITS_ONLY_REGEX.matches(ts)) "?timestamp=$ts" else ""
                "https://t1.daumcdn.net$path$suffix"
            }
            host == "books.google.com" && path == "/books/content" -> {
                val id = parseQueryParam(uri.rawQuery, "id")
                if (id.isNullOrBlank() || !GOOGLE_BOOK_ID_REGEX.matches(id)) return null
                "https://books.google.com/books/content?id=$id&printsec=frontcover&img=1&zoom=1"
            }
            (host == "bookthumb-phinf.pstatic.net" || host == "shopping-phinf.pstatic.net") &&
                NAVER_BOOK_PATH_REGEX.matches(path) -> {
                "https://$host$path"
            }
            else -> null
        }
    }

    fun buildSharePayload(
        recap: SeasonalRecap,
        theme: YearEndCardTheme,
        includeMoment: Boolean,
        format: String = "story"
    ): YearEndShareCardPayload? {
        val normalized = normalizeTypeCounts(recap)
        if (normalized.totalLogs <= 0) return null
        val items = normalized.posters
            .take(6)
            .mapNotNull { poster ->
                val cleanTitle = poster.title.trim().take(240)
                if (cleanTitle.isEmpty()) return@mapNotNull null
                YearEndSharePosterItem(
                    title = cleanTitle,
                    titleType = TitleType.fromWire(poster.titleType).wireValue,
                    posterUrl = publicCatalogCoverUrl(poster.posterUrl)
                )
            }
            .take(normalized.totalLogs)
        if (items.isEmpty()) return null
        val counts = normalized.typeCounts ?: return null
        val sum = (counts["movie"] ?: 0) + (counts["series"] ?: 0) + (counts["book"] ?: 0)
        if (sum != normalized.totalLogs) return null
        val selectedMoment = if (includeMoment) moment(normalized) else null
        return YearEndShareCardPayload(
            cardType = "recap",
            recapKind = "year-end",
            recapKey = RECAP_KEY,
            theme = theme.wireValue,
            format = if (format == "feed") "feed" else "story",
            totalLogs = normalized.totalLogs,
            typeCounts = linkedMapOf(
                "movie" to (counts["movie"] ?: 0),
                "series" to (counts["series"] ?: 0),
                "book" to (counts["book"] ?: 0)
            ),
            posterItems = items,
            moment = selectedMoment
        )
    }

    fun yearEndShareUrl(locale: String): String {
        val lang = if (locale.trim().lowercase().startsWith("en")) "en" else "ko"
        val path = if (lang == "en") "/en" else "/"
        return "https://ottline.app$path?utm_source=recap_share&utm_medium=share_card&utm_campaign=recap_2026_card_share&utm_content=${lang}_android_share"
    }
}

/**
 * Android Share Intent parser (faithful port of `apps/web/lib/shareIntent.ts`).
 */
object ShareIntentParser {
    data class ParseResult(
        val query: String,
        val contentType: String, // "video" | "book"
        val platform: String?
    )

    private val QUOTE_PATTERNS = listOf(
        Regex(""""([^"\n]{1,80})""""),
        Regex("""“([^”\n]{1,80})”"""),
        Regex("""'([^'\n]{1,80})'"""),
        Regex("""‘([^’\n]{1,80})’"""),
        Regex("""《([^》\n]{1,80})》"""),
        Regex("""〈([^〉\n]{1,80})〉"""),
        Regex("""「([^」\n]{1,80})」"""),
        Regex("""『([^』\n]{1,80})』""")
    )

    private fun normalizeText(raw: String): String = raw
        .replace(Regex("""[\u200B-\u200D\uFEFF]"""), "")
        .replace('\u00A0', ' ')
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(Regex("""[ \t]+"""), " ")
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()

    fun extractUrls(sharedText: String?, sharedSubject: String? = null): List<String> {
        val merged = normalizeText(listOfNotNull(sharedSubject, sharedText).joinToString("\n"))
        if (merged.isEmpty()) return emptyList()
        return Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
            .findAll(merged)
            .map { it.value }
            .toList()
    }

    fun inferPlatform(sharedText: String?, sharedSubject: String? = null): String? {
        val merged = normalizeText(listOfNotNull(sharedSubject, sharedText).joinToString("\n"))
        if (merged.isEmpty()) return null
        val lower = merged.lowercase()
        when {
            Regex("""(넷플릭스|netflix)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> return "넷플릭스"
            Regex("""(디즈니\+|디즈니플러스|disney\+)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> return "디즈니플러스"
            Regex("""(apple\s*tv|애플\s*tv|애플티비)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> return "애플티비"
            Regex("""(prime video|프라임\s*비디오|프라임비디오)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> return "프라임비디오"
            Regex("""(tving|티빙)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> return "티빙"
            Regex("""(coupang play|coupangplay|쿠팡플레이)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> return "쿠팡플레이"
            Regex("""(watcha|왓챠)""", RegexOption.IGNORE_CASE).containsMatchIn(lower) -> return "왓챠"
        }
        for (url in extractUrls(merged)) {
            val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
            when {
                host.contains("netflix.com") -> return "넷플릭스"
                host.contains("disneyplus.com") -> return "디즈니플러스"
                host.contains("apple.com") -> return "애플티비"
                host.contains("primevideo.com") -> return "프라임비디오"
                host.contains("tving.com") -> return "티빙"
                host.contains("coupangplay") || host.contains("app.link") -> return "쿠팡플레이"
                host.contains("watcha") -> return "왓챠"
            }
        }
        return null
    }

    fun sanitizeResolvedTitle(rawTitle: String?): String? {
        val source = rawTitle?.trim().orEmpty()
        if (source.isEmpty()) return null
        val cleaned = source
            .replace(Regex("""\s*[|｜-]\s*(TVING|티빙|쿠팡플레이|COUPANG PLAY|NETFLIX|넷플릭스|DISNEY\+?|디즈니플러스|APPLE TV\+?|PRIME VIDEO|왓챠|WATCHA).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*(\d{1,3}\s*(화|회)|EP?\s*\d{1,3}|E\d{1,3})\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*(시즌|season)\s*\d{1,2}\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex(""" {2,}"""), " ")
            .trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }

    fun parse(sharedText: String?, sharedSubject: String? = null): ParseResult? {
        val merged = normalizeText(listOfNotNull(sharedSubject, sharedText).joinToString("\n"))
        if (merged.isEmpty()) return null

        val looksBook = Regex("""(isbn|책|도서|book|author|저자|출판|교보|알라딘|yes24|리디)""", RegexOption.IGNORE_CASE)
            .containsMatchIn(merged)
        val contentType = if (looksBook) "book" else "video"
        val platform = inferPlatform(sharedText, sharedSubject)

        for (p in QUOTE_PATTERNS) {
            val m = p.find(merged)
            if (m != null && m.groupValues[1].isNotBlank()) {
                return ParseResult(m.groupValues[1].trim(), contentType, platform)
            }
        }

        val seasonMatch = Regex("""(.+?)\s*[-:]\s*(시즌|season)\s*\d{1,2}""", RegexOption.IGNORE_CASE).find(merged)
        if (seasonMatch != null) {
            val t = seasonMatch.groupValues[1].trim().trimEnd('.', '!', '?')
            if (t.isNotEmpty()) return ParseResult(t.take(160), contentType, platform)
        }

        val taggedMatch = Regex(
            """(.+?)\s*[-–—]\s*.+?\((apple\s*tv|disney\+?|prime video|netflix|tving|watcha|coupang play)\)""",
            RegexOption.IGNORE_CASE
        ).find(merged)
        if (taggedMatch != null) {
            val base = taggedMatch.groupValues[1].trim().trim('\'', '"', '“', '”', '‘', '’', '《', '》', '〈', '〉', '「', '」', '『', '』')
            if (base.isNotEmpty()) return ParseResult(base.take(160), contentType, platform)
        }

        val withoutUrls = merged.replace(Regex("""https?://\S+""", RegexOption.IGNORE_CASE), " ").trim()
        val cleaned = withoutUrls
            .replace(Regex("""혹시 .*에서 """, RegexOption.IGNORE_CASE), "")
            .replace(Regex("""보셨나요\??""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""읽어보셨나요\??""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""저는 지금\s+(.+?)\s+보고 있습니다[.!?]?""", RegexOption.IGNORE_CASE), "$1")
            .replace(Regex("""여러분도\s+지금\s+바로\s+.+$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[-–—]\s*(프라임 비디오|prime video|넷플릭스|netflix|디즈니\+?|disney\+?|티빙|tving|왓챠|watcha).*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""감상하세요[.!?]?""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\(\s*[을를]\s*\)"""), "")
            .replace(Regex(""" {2,}"""), " ")
            .trim()

        val fallbackLine = withoutUrls.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        val candidate = (cleaned.ifEmpty { fallbackLine }).take(160)

        val lowSignal = candidate.isBlank() ||
            Regex("""^(쿠팡플레이|넷플릭스|디즈니\+?|프라임 비디오|티빙|왓챠|youtube|유튜브)$""", RegexOption.IGNORE_CASE).matches(candidate.trim()) ||
            Regex("""(쿠팡\s*회원이라면|쿠팡플레이에서 보세요|지금 바로|감상해보세요|프라임 비디오에서 감상하세요|watch on|available on)""", RegexOption.IGNORE_CASE).containsMatchIn(candidate)

        if (lowSignal) {
            val fromUrl = extractUrls(merged).firstNotNullOfOrNull { pickQueryFromUrl(it) }
                ?: return null
            return ParseResult(fromUrl, contentType, platform)
        }

        val firstSentence = candidate.split(Regex("""[.!?]\s""")).firstOrNull()?.trim().orEmpty().ifEmpty { candidate }
        return ParseResult(firstSentence.take(160), contentType, platform)
    }

    private fun pickQueryFromUrl(urlRaw: String): String? {
        return runCatching {
            val uri = URI(urlRaw)
            val segments = (uri.path ?: "").split('/').filter { it.isNotBlank() }
            val last = URLDecoder.decode(segments.lastOrNull() ?: return null, "UTF-8").trim()
            if (last.isEmpty()) return null
            if (last.any { it.isLetter() } && (last.contains('-') || last.contains('_'))) {
                return last.replace(Regex("""[-_]+"""), " ").trim().take(160)
            }
            if (Regex("""^[A-Za-z0-9]{8,}$""").matches(last)) return null
            last.take(160)
        }.getOrNull()
    }
}

/**
 * CSV Exporter with UTF-8 BOM and spreadsheet formula-injection protection (port of `export.ts`).
 */
object CsvExporter {
    private val DANGEROUS_PREFIXES = setOf('=', '+', '-', '@', '\t', '\r')

    fun sanitizeCell(raw: String?): String {
        val value = raw.orEmpty()
        if (value.isEmpty()) return ""
        val neutralized = if (value.first() in DANGEROUS_PREFIXES) "'$value" else value
        val needsQuotes = neutralized.contains(',') ||
            neutralized.contains('"') ||
            neutralized.contains('\n') ||
            neutralized.contains('\r') ||
            neutralized.contains('\t')
        return if (needsQuotes) {
            "\"${neutralized.replace("\"", "\"\"")}\""
        } else {
            neutralized
        }
    }

    fun formatNumericRating(rating: Double?): String {
        if (rating == null || !rating.isFinite() || rating <= 0.0 || rating > 5.0) return ""
        return BigDecimal.valueOf(rating).stripTrailingZeros().toPlainString()
    }

    fun buildCsv(logs: List<WatchLog>, locale: String): String {
        val headers = if (locale == "en") {
            listOf(
                "Date", "Type", "Title", "Year", "Author/Creator", "Status",
                "Feeling", "Platform", "Place", "Occasion", "Season", "Episode", "Note", "Rating"
            )
        } else {
            listOf(
                "기록일", "유형", "제목", "연도", "저자/제작", "상태",
                "느낌", "플랫폼", "장소", "상황", "시즌", "회차", "메모", "평점"
            )
        }
        val lines = ArrayList<String>(logs.size + 1)
        lines.add(headers.joinToString(",") { sanitizeCell(it) })
        for (log in logs) {
            val isBook = log.title.type == TitleType.BOOK
            val textCells = listOf(
                RecordDate.recordDateInput(log.watchedAt.ifBlank { log.createdAt }),
                OttlineStrings.titleTypeLabel(log.title.type, locale),
                log.title.name,
                log.title.year?.toString().orEmpty(),
                log.title.author ?: log.title.directors?.joinToString(" / ").orEmpty(),
                OttlineStrings.statusLabel(log.status, log.title.type, locale),
                RecordFeelings.feelingLabel(log.rating, isBook, locale).orEmpty(),
                log.ott.orEmpty(),
                log.place?.let { OttlineStrings.placeLabel(it, locale) }.orEmpty(),
                log.occasion?.let { OttlineStrings.occasionLabel(it, locale) }.orEmpty(),
                log.seasonNumber?.toString().orEmpty(),
                log.episodeNumber?.toString().orEmpty(),
                log.note.orEmpty()
            )
            val numericRatingCell = formatNumericRating(log.rating)
            lines.add((textCells.map { sanitizeCell(it) } + numericRatingCell).joinToString(","))
        }
        return "\uFEFF" + lines.joinToString("\r\n")
    }
}

/**
 * Deduplicated popular-title filler selector (faithful port of `apps/web/lib/titleFallback.ts`).
 */
object TitleFallback {
    private fun fallbackKey(type: TitleType, name: String, year: Int?): String =
        "${type.wireValue}:${name.trim().lowercase()}:${year?.toString().orEmpty()}"

    fun selectPopularTitleFillers(
        discussions: List<DiscussionListItem>,
        trends: List<TitleSearchItem>,
        limit: Int
    ): List<TitleSearchItem> {
        if (limit <= 0 || trends.isEmpty()) return emptyList()
        val providerKeys = discussions.mapNotNull { item ->
            val p = item.titleProvider
            val pid = item.titleProviderId
            if (p != null && !pid.isNullOrBlank()) "$p:$pid" else null
        }.toMutableSet()

        val fallbackKeys = discussions.map { item ->
            fallbackKey(item.titleType, item.titleName, item.titleYear)
        }.toMutableSet()

        val selected = ArrayList<TitleSearchItem>(limit.coerceAtMost(trends.size))
        for (item in trends) {
            if (selected.size >= limit) break
            val pKey = "${item.provider}:${item.providerId}"
            val fKey = fallbackKey(item.type, item.name, item.year)
            if (pKey in providerKeys || fKey in fallbackKeys) continue
            providerKeys.add(pKey)
            fallbackKeys.add(fKey)
            selected.add(item)
        }
        return selected
    }
}
