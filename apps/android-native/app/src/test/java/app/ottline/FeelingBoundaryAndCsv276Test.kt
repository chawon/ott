package app.ottline

import app.ottline.domain.CsvExporter
import app.ottline.domain.RecordFeelings
import app.ottline.model.LogStatus
import app.ottline.model.Occasion
import app.ottline.model.Place
import app.ottline.model.Title
import app.ottline.model.TitleType
import app.ottline.model.WatchLog
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM verification for Issue #276 (`docs/changes/feeling-score-and-csv-contract-2026-12-08.md`):
 * - Exact `4.5` and `3.0` display/feeling boundaries across video/book and KO/EN
 * - Exact 14-column (`A`~`N`) CSV headers preserving `A`~`M` indices + numeric `평점` / `Rating` at `N`
 * - Localized type/status/place/occasion labels, UTF-8 BOM + CRLF, Invariant decimal formatting, and formula neutralization
 */
class FeelingBoundaryAndCsv276Test {

    @Test
    fun resolveFeeling_matchesFullContractBoundaryTable() {
        data class Case(
            val rating: Double?,
            val expectedValue: Int?,
            val koMovie: String?,
            val koBook: String?,
            val enMovie: String?,
            val enBook: String?
        )

        val cases = listOf(
            Case(null, null, null, null, null, null),
            Case(Double.NaN, null, null, null, null, null),
            Case(Double.NEGATIVE_INFINITY, null, null, null, null, null),
            Case(Double.POSITIVE_INFINITY, null, null, null, null, null),
            Case(-1.0, null, null, null, null, null),
            Case(0.0, null, null, null, null, null),
            Case(0.1, 1, "아쉬워요", "아쉬워요", "Disappointing", "Disappointing"),
            Case(0.5, 1, "아쉬워요", "아쉬워요", "Disappointing", "Disappointing"),
            Case(1.0, 1, "아쉬워요", "아쉬워요", "Disappointing", "Disappointing"),
            Case(1.5, 1, "아쉬워요", "아쉬워요", "Disappointing", "Disappointing"),
            Case(2.0, 1, "아쉬워요", "아쉬워요", "Disappointing", "Disappointing"),
            Case(2.5, 1, "아쉬워요", "아쉬워요", "Disappointing", "Disappointing"),
            Case(2.9, 1, "아쉬워요", "아쉬워요", "Disappointing", "Disappointing"),
            Case(2.99, 1, "아쉬워요", "아쉬워요", "Disappointing", "Disappointing"),
            Case(3.0, 3, "볼만해요", "무난해요", "Worth watching", "Not bad"),
            Case(3.5, 3, "볼만해요", "무난해요", "Worth watching", "Not bad"),
            Case(4.0, 3, "볼만해요", "무난해요", "Worth watching", "Not bad"),
            Case(4.4, 3, "볼만해요", "무난해요", "Worth watching", "Not bad"),
            Case(4.49, 3, "볼만해요", "무난해요", "Worth watching", "Not bad"),
            Case(4.5, 5, "최고예요", "인생책", "Excellent", "Life-changing"),
            Case(4.8, 5, "최고예요", "인생책", "Excellent", "Life-changing"),
            Case(5.0, 5, "최고예요", "인생책", "Excellent", "Life-changing"),
            Case(5.01, null, null, null, null, null),
            Case(6.0, null, null, null, null, null)
        )

        for (c in cases) {
            val movieKo = RecordFeelings.resolveFeeling(c.rating, isBook = false, locale = "ko")
            val bookKo = RecordFeelings.resolveFeeling(c.rating, isBook = true, locale = "ko")
            val movieEn = RecordFeelings.resolveFeeling(c.rating, isBook = false, locale = "en")
            val bookEn = RecordFeelings.resolveFeeling(c.rating, isBook = true, locale = "en")

            assertEquals("movieKo value for ${c.rating}", c.expectedValue, movieKo?.value)
            assertEquals("movieKo label for ${c.rating}", c.koMovie, movieKo?.label)
            assertEquals("bookKo label for ${c.rating}", c.koBook, bookKo?.label)
            assertEquals("movieEn label for ${c.rating}", c.enMovie, movieEn?.label)
            assertEquals("bookEn label for ${c.rating}", c.enBook, bookEn?.label)
        }
    }

    @Test
    fun isPresetScore_recognizesOnlyExactPresets() {
        assertTrue(RecordFeelings.isPresetScore(5.0))
        assertTrue(RecordFeelings.isPresetScore(3.0))
        assertTrue(RecordFeelings.isPresetScore(1.0))

        assertFalse(RecordFeelings.isPresetScore(4.995))
        assertFalse(RecordFeelings.isPresetScore(4.5))
        assertFalse(RecordFeelings.isPresetScore(4.0))
        assertFalse(RecordFeelings.isPresetScore(3.005))
        assertFalse(RecordFeelings.isPresetScore(1.5))
        assertFalse(RecordFeelings.isPresetScore(0.0))
        assertFalse(RecordFeelings.isPresetScore(Double.NaN))
        assertFalse(RecordFeelings.isPresetScore(null))
    }

    @Test
    fun csvExporter_preservesAtoMColumnsAppendsNumericRatingNLocalizesLabelsAndGuardsFormulas() {
        val sampleLogs = listOf(
            WatchLog(
                id = "l1",
                title = Title(
                    id = "t1",
                    type = TitleType.MOVIE,
                    name = "=cmd|'/C calc'!A0",
                    year = 2024,
                    directors = listOf("봉준호")
                ),
                status = LogStatus.DONE,
                rating = 4.5,
                note = "+SUM(1,2)",
                ott = "@넷플릭스",
                place = Place.THEATER,
                occasion = Occasion.ALONE,
                watchedAt = "2026-12-08T12:00:00+09:00",
                createdAt = "2026-12-08T12:00:00+09:00"
            ),
            WatchLog(
                id = "l2",
                title = Title(
                    id = "t2",
                    type = TitleType.BOOK,
                    name = "한강, \"소년이 온다\"",
                    year = 2014,
                    author = "-한강"
                ),
                status = LogStatus.IN_PROGRESS,
                rating = 3.0,
                note = "\t탭 시작",
                ott = "도서관",
                place = Place.LIBRARY,
                occasion = Occasion.BREAK,
                watchedAt = "2026-12-09T12:00:00+09:00",
                createdAt = "2026-12-09T12:00:00+09:00"
            ),
            WatchLog(
                id = "l3",
                title = Title(
                    id = "t3",
                    type = TitleType.SERIES,
                    name = "세브란스",
                    year = 2025
                ),
                status = LogStatus.DONE,
                rating = 1.5,
                note = "\r캐리지 리턴",
                ott = "Apple TV+",
                seasonNumber = 2,
                episodeNumber = 10,
                place = Place.HOME,
                occasion = Occasion.DATE,
                watchedAt = "2026-12-10T12:00:00+09:00",
                createdAt = "2026-12-10T12:00:00+09:00"
            ),
            WatchLog(
                id = "l4",
                title = Title(
                    id = "t4",
                    type = TitleType.MOVIE,
                    name = "무표정",
                    year = 2026
                ),
                status = LogStatus.WISHLIST,
                rating = null,
                note = null,
                watchedAt = "2026-12-11T12:00:00+09:00",
                createdAt = "2026-12-11T12:00:00+09:00"
            ),
            WatchLog(
                id = "l5",
                title = Title(
                    id = "t5",
                    type = TitleType.MOVIE,
                    name = "범위 밖",
                    year = 2026
                ),
                status = LogStatus.DONE,
                rating = 5.01,
                watchedAt = "2026-12-12T12:00:00+09:00",
                createdAt = "2026-12-12T12:00:00+09:00"
            )
        )

        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            val koCsv = CsvExporter.buildCsv(sampleLogs, "ko")
            assertTrue(koCsv.startsWith("\uFEFF"))
            val koBody = koCsv.removePrefix("\uFEFF")
            assertFalse(koBody.endsWith("\r\n"))

            val koLines = koBody.split("\r\n")
            assertEquals(6, koLines.size)
            assertEquals(
                listOf("기록일", "유형", "제목", "연도", "저자/제작", "상태", "느낌", "플랫폼", "장소", "상황", "시즌", "회차", "메모", "평점"),
                parseCsvRow(koLines[0])
            )

            val koRow1 = parseCsvRow(koLines[1])
            assertEquals(
                listOf("2026-12-08", "영화", "'=cmd|'/C calc'!A0", "2024", "봉준호", "봤어요", "최고예요", "'@넷플릭스", "극장", "혼자", "", "", "'+SUM(1,2)", "4.5"),
                koRow1
            )
            // Ensure NO raw internal enums remain in KO row
            assertFalse(koLines[1].contains("DONE"))
            assertFalse(koLines[1].contains("THEATER"))
            assertFalse(koLines[1].contains("ALONE"))

            val koRow2 = parseCsvRow(koLines[2])
            assertEquals(
                listOf("2026-12-09", "책", "한강, \"소년이 온다\"", "2014", "'-한강", "읽는 중", "무난해요", "도서관", "도서관", "휴식", "", "", "'\t탭 시작", "3"),
                koRow2
            )

            val koRow3 = parseCsvRow(koLines[3])
            assertEquals(
                listOf("2026-12-10", "시리즈", "세브란스", "2025", "", "봤어요", "아쉬워요", "Apple TV+", "집", "데이트", "2", "10", "'\r캐리지 리턴", "1.5"),
                koRow3
            )

            val koRow4 = parseCsvRow(koLines[4])
            assertEquals("", koRow4[6])
            assertEquals("", koRow4[13])

            val koRow5 = parseCsvRow(koLines[5])
            assertEquals("", koRow5[6])
            assertEquals("", koRow5[13])

            // EN CSV verification
            val enCsv = CsvExporter.buildCsv(sampleLogs, "en")
            val enLines = enCsv.removePrefix("\uFEFF").split("\r\n")
            assertEquals(
                listOf("Date", "Type", "Title", "Year", "Author/Creator", "Status", "Feeling", "Platform", "Place", "Occasion", "Season", "Episode", "Note", "Rating"),
                parseCsvRow(enLines[0])
            )
            val enRow1 = parseCsvRow(enLines[1])
            assertEquals(
                listOf("2026-12-08", "Movie", "'=cmd|'/C calc'!A0", "2024", "봉준호", "Watched", "Excellent", "'@넷플릭스", "Theater", "Alone", "", "", "'+SUM(1,2)", "4.5"),
                enRow1
            )
            val enRow2 = parseCsvRow(enLines[2])
            assertEquals("Book", enRow2[1])
            assertEquals("Reading", enRow2[5])
            assertEquals("Not bad", enRow2[6])
            assertEquals("3", enRow2[13])

            // Check integer & half-step formatting with no trailing .0
            assertEquals("5", CsvExporter.formatNumericRating(5.0))
            assertEquals("4", CsvExporter.formatNumericRating(4.0))
            assertEquals("3.5", CsvExporter.formatNumericRating(3.5))
            assertEquals("1", CsvExporter.formatNumericRating(1.0))
            assertEquals("", CsvExporter.formatNumericRating(0.0))
            assertEquals("", CsvExporter.formatNumericRating(Double.NaN))
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    private fun parseCsvRow(line: String): List<String> {
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i += 1
                    } else {
                        inQuotes = false
                    }
                } else {
                    cur.append(c)
                }
            } else {
                when (c) {
                    ',' -> {
                        cells.add(cur.toString())
                        cur.clear()
                    }
                    '"' -> inQuotes = true
                    else -> cur.append(c)
                }
            }
            i += 1
        }
        cells.add(cur.toString())
        assertFalse("Unbalanced quotes in row: $line", inQuotes)
        return cells
    }
}
