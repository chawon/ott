package com.watchlog.api.service;

import com.watchlog.api.domain.Occasion;
import com.watchlog.api.domain.Place;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;
import com.watchlog.api.dto.SeasonalRecapPosterDto;
import com.watchlog.api.repo.UserRepository;
import com.watchlog.api.repo.WatchLogRepository;
import com.watchlog.api.web.AnalyticsController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AnalyticsYearEndRecapTest {
    private static final UUID USER_ID = id(100);
    private static final UUID DEVICE_ID = id(101);
    private static final String YEAR_END = "2026-YEAR";
    private static final String DEFAULT_START = "2026-12-01T00:00:00+09:00";
    private static final String DECEMBER_REPORT = "2026-12-03T01:00:00Z";

    private final WatchLogRepository logRepository = mock(WatchLogRepository.class);

    @ParameterizedTest
    @CsvSource({
            "2026-11-30T14:59:59.999999Z,",
            "2026-11-30T15:00:00Z,           2026-12-01",
            "2026-12-31T14:59:59.999999Z,    2026-12-31",
            "2026-12-31T15:00:00Z,           2026-12-31",
            "2027-01-10T14:59:59.999999Z,    2026-12-31",
            "2027-01-10T15:00:00Z,"
    })
    void switchesAtTheKoreanCampaignAndYearBoundaries(String now, String expectedEndDate) {
        var title = new TitleEntity(id(1), TitleType.movie, "Calendar movie");
        when(logRepository.findByUserId(USER_ID)).thenReturn(List.of(
                log(1, title, Status.DONE, "2025-12-31T14:59:59.999999Z"),
                log(2, title, Status.DONE, "2025-12-31T15:00:00Z"),
                log(3, title, Status.IN_PROGRESS, "2026-11-30T23:59:59.999999-06:00"),
                log(4, title, Status.DONE, "2026-12-31T14:59:59.999999Z"),
                log(5, title, Status.DONE, "2026-12-31T15:00:00Z")
        ));

        var report = serviceAt(now, DEFAULT_START).personalReport(USER_ID, YEAR_END);
        assertThat(report.totalLogs()).isEqualTo(5);
        if (expectedEndDate == null) {
            assertThat(report.seasonalRecap()).isNull();
            return;
        }
        var recap = report.seasonalRecap();
        assertThat(recap.key()).isEqualTo(YEAR_END);
        assertThat(recap.startDate()).isEqualTo("2026-01-01");
        assertThat(recap.endDate()).isEqualTo(expectedEndDate);
        assertThat(recap.totalLogs()).isEqualTo("2026-12-01".equals(expectedEndDate) ? 2 : 3);
    }

    @Test
    void keepsNormalReportAndReturnsExplicitNullForZeroEligibleLogs() throws Exception {
        var book = new TitleEntity(id(1), TitleType.book, "Book");
        var deleted = log(2, book, Status.DONE, "2026-12-02T12:00:00Z");
        deleted.setDeletedAt(OffsetDateTime.parse(DECEMBER_REPORT));
        var wishlist = log(1, book, Status.WISHLIST, "2026-12-02T12:00:00Z");
        var tomorrow = log(3, book, Status.DONE, "2026-12-03T15:00:00Z");
        for (var records : List.of(List.<WatchLogEntity>of(), List.of(deleted, wishlist, tomorrow))) {
            when(logRepository.findByUserId(USER_ID)).thenReturn(records);
            ObjectNode response = getReport(DECEMBER_REPORT, DEFAULT_START, YEAR_END);

            assertThat(response.get("seasonalRecap").isNull()).isTrue();
            assertThat(response.get("totalLogs").asInt()).isEqualTo(records.isEmpty() ? 0 : 2);
        }
    }

    @Test
    void exposesOneInProgressWorkWithoutAnImageAndPreservesTheNormalJson() throws Exception {
        var book = new TitleEntity(id(1), TitleType.book, "A book without a cover");
        var record = log(1, book, Status.IN_PROGRESS, "2026-12-03T14:59:59.999999Z");
        record.setSeasonPosterUrl(" ");
        when(logRepository.findByUserId(USER_ID)).thenReturn(List.of(record));
        String scheduledStart = "2026-12-03T10:00:00+09:00";

        var before = getReport("2026-12-03T00:59:59.999999Z", scheduledStart, YEAR_END);
        var live = getReport(DECEMBER_REPORT, scheduledStart, YEAR_END);
        var oldClient = getReport(DECEMBER_REPORT, scheduledStart, null);
        assertThat(before.remove("seasonalRecap").isNull()).isTrue();
        assertThat(oldClient.remove("seasonalRecap").isNull()).isTrue();
        var recap = live.remove("seasonalRecap");
        assertThat(live).isEqualTo(before).isEqualTo(oldClient);
        assertThat(recap.get("key").asText()).isEqualTo(YEAR_END);
        assertThat(recap.get("totalLogs").asInt()).isOne();
        assertThat(recap.get("endDate").asText()).isEqualTo("2026-12-03");
        assertThat(recap.get("doneRatePct").asDouble()).isZero();
        assertThat(recap.get("noteFillPct").asDouble()).isZero();
        assertThat(recap.get("typeCounts")).isEqualTo(new ObjectMapper().readTree(
                """
                {"movie": 0, "series": 0, "book": 1}
                """
        ));
        var poster = recap.get("posters").get(0);
        assertThat(poster.get("title").asText()).isEqualTo(book.getName());
        assertThat(poster.get("posterUrl").isNull()).isTrue();
        assertThat(poster.get("lastLoggedAt").asText()).isEqualTo("2026-12-03T14:59:59.999999Z");
    }

    @Test
    void ranksUniqueWorksDeterministicallyAndCountsEveryEligibleRecord() {
        var series = new TitleEntity(id(1), TitleType.series, "Series with several seasons");
        var movie = new TitleEntity(id(2), TitleType.movie, "Film");
        movie.setPosterUrl("https://image.example/film.jpg");
        var lowUuidBook = new TitleEntity(id(3), TitleType.book, "Earlier UUID");
        var highUuidBook = new TitleEntity(UUID.fromString("80000000-0000-4000-8000-000000000003"),
                TitleType.book, "Later UUID");
        var other = new TitleEntity(id(5), TitleType.movie, "Newer without a feeling");
        var lowerRank = new TitleEntity(id(6), TitleType.series, "Last slot");
        var outsideCap = new TitleEntity(id(7), TitleType.series, "Seventh work");

        var bestSeriesRecord = log(1, series, Status.DONE, "2026-12-01T10:00:00Z");
        bestSeriesRecord.setRating(BigDecimal.valueOf(5));
        bestSeriesRecord.setPlace(Place.HOME);
        bestSeriesRecord.setOccasion(Occasion.ALONE);
        var seriesWithImage = log(2, series, Status.DONE, "2026-12-01T10:00:00.000600Z");
        seriesWithImage.setRating(BigDecimal.valueOf(5));
        seriesWithImage.setSeasonPosterUrl("https://image.example/season-2.jpg");
        var competingSeason = log(3, series, Status.DONE, "2026-12-01T10:00:00.000900Z");
        competingSeason.setRating(BigDecimal.valueOf(5));
        competingSeason.setSeasonPosterUrl("https://image.example/season-3.jpg");
        var newestSeriesRecord = log(4, series, Status.IN_PROGRESS, "2026-12-03T00:30:00Z");
        newestSeriesRecord.setRating(BigDecimal.valueOf(5));
        newestSeriesRecord.setSeasonPosterUrl("https://image.example/season-4.jpg");
        var likedMovie = log(5, movie, Status.DONE, "2026-12-01T16:00:00+09:00");
        likedMovie.setRating(BigDecimal.valueOf(3));
        likedMovie.setPlace(Place.CAFE);
        likedMovie.setOccasion(Occasion.FAMILY);

        var wishlist = log(11, series, Status.WISHLIST, "2026-12-03T00:59:00Z");
        wishlist.setPlace(Place.CAFE);
        wishlist.setOccasion(Occasion.FAMILY);
        wishlist.setNote("Wishlist note");
        var deleted = log(12, series, Status.DONE, "2026-12-03T00:59:00Z");
        deleted.setDeletedAt(OffsetDateTime.parse(DECEMBER_REPORT));

        List<WatchLogEntity> logs = List.of(
                log(7, highUuidBook, Status.DONE, "2026-12-02T19:00:00+09:00"),
                likedMovie, deleted, seriesWithImage, wishlist,
                log(8, other, Status.DONE, "2026-12-02T08:00:00Z"),
                newestSeriesRecord,
                log(6, lowUuidBook, Status.DONE, "2026-12-02T10:00:00.000900Z"),
                bestSeriesRecord,
                log(9, lowerRank, Status.IN_PROGRESS, "2026-12-02T07:00:00Z"),
                log(10, outsideCap, Status.IN_PROGRESS, "2026-12-02T06:00:00Z"),
                competingSeason
        );
        when(logRepository.findByUserId(USER_ID)).thenReturn(logs, logs.reversed());

        var service = serviceAt(DECEMBER_REPORT, DEFAULT_START);
        var report = service.personalReport(USER_ID, YEAR_END);
        var recap = report.seasonalRecap();
        assertThat(recap).isEqualTo(service.personalReport(USER_ID, YEAR_END).seasonalRecap());
        assertThat(report.totalLogs()).isEqualTo(11);
        assertThat(recap.totalLogs()).isEqualTo(10);
        assertThat(recap.typeCounts()).containsExactlyInAnyOrderEntriesOf(Map.of("movie", 2, "series", 6, "book", 2));
        assertThat(recap.topType()).isEqualTo("series");
        assertThat(recap.topPlace()).isEqualTo("CAFE");
        assertThat(recap.topOccasion()).isEqualTo("ALONE");
        assertThat(recap.noteFillPct()).isZero();
        assertThat(recap.posters()).extracting(SeasonalRecapPosterDto::titleId)
                .containsExactly(series.getId(), movie.getId(), lowUuidBook.getId(), highUuidBook.getId(),
                        other.getId(), lowerRank.getId());
        assertThat(recap.posters().getFirst().count()).isEqualTo(4);
        assertThat(recap.posters().getFirst().posterUrl()).isEqualTo(seriesWithImage.getSeasonPosterUrl());
        assertThat(recap.posters().getFirst().lastLoggedAt()).isEqualTo(newestSeriesRecord.getWatchedAt());
        assertThat(recap.posters().get(1).posterUrl()).isEqualTo(movie.getPosterUrl());
    }

    @Test
    void preservesTheLegacyJulyRecapShapeAndEligibility() throws Exception {
        var title = new TitleEntity(id(1), TitleType.movie, "Wishlist movie");
        when(logRepository.findByUserId(USER_ID)).thenReturn(
                List.of(log(1, title, Status.WISHLIST, "2026-06-29T20:00:00Z"))
        );

        String july = "2026-07-01T08:00:00Z";
        var recap = getReport(july, DEFAULT_START, null).get("seasonalRecap");
        assertThat(recap.get("key").asText()).isEqualTo("2026-H1");
        assertThat(recap.get("endDate").asText()).isEqualTo("2026-06-30");
        assertThat(recap.get("totalLogs").asInt()).isOne();
        assertThat(recap.has("typeCounts")).isFalse();
        assertThat(getReport(july, DEFAULT_START, YEAR_END).get("seasonalRecap").isNull()).isTrue();
    }

    private AnalyticsService serviceAt(String now, String visibleFrom) {
        return new AnalyticsService(
                mock(JdbcTemplate.class), mock(AnalyticsMetricsQuery.class),
                mock(AcquisitionAnalyticsQuery.class), null, logRepository, mock(UserRepository.class),
                "", OffsetDateTime.parse(visibleFrom), Clock.fixed(Instant.parse(now), ZoneOffset.UTC)
        );
    }

    private ObjectNode getReport(String now, String visibleFrom, String requestedRecap) throws Exception {
        AuthService auth = mock(AuthService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new AnalyticsController(serviceAt(now, visibleFrom), auth)).build();
        var request = get("/api/nalytic/me/report")
                .header("X-User-Id", USER_ID.toString())
                .header("X-Device-Id", DEVICE_ID.toString());
        if (requestedRecap != null) {
            request.queryParam("recap", requestedRecap);
        }
        String response = mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        verify(auth).requireActiveDevice(USER_ID, DEVICE_ID);
        return (ObjectNode) new ObjectMapper().readTree(response);
    }

    private static UUID id(int suffix) {
        return UUID.fromString("10000000-0000-4000-8000-%012d".formatted(suffix));
    }

    private static WatchLogEntity log(int id, TitleEntity title, Status status, String watchedAt) {
        var record = new WatchLogEntity(id(id), title, status);
        record.setUserId(USER_ID);
        record.setWatchedAt(OffsetDateTime.parse(watchedAt));
        return record;
    }
}
