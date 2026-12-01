package com.watchlog.api.service;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;
import com.watchlog.api.repo.WatchLogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnalyticsSeriesContinueTest {
    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-09T00:15:00+09:00");

    private final WatchLogRepository logs = mock(WatchLogRepository.class);
    private final AnalyticsService service = new AnalyticsService(
            null, null, null, null, logs, null, "",
            OffsetDateTime.parse("2026-12-01T00:00:00+09:00"),
            Clock.fixed(NOW.toInstant(), ZoneOffset.UTC)
    );

    @ParameterizedTest
    @EnumSource(value = Status.class, names = {"DONE", "WISHLIST"})
    void newerNonProgressRecordWithAnEpisodeHidesOlderProgressAcrossExternalTitleIds(Status status) {
        var previousTitle = series("Series");
        var currentTitle = series("Series (current)");
        for (var title : List.of(previousTitle, currentTitle)) {
            title.setProvider("TMDB");
            title.setProviderId("12345");
        }
        when(logs.findByUserId(USER_ID)).thenReturn(List.of(
                log(previousTitle, Status.IN_PROGRESS, 5),
                log(currentTitle, status, 3)
        ));

        var report = service.personalReport(USER_ID);
        assertThat(report.continueSeriesTitleId()).isNull();
        assertThat(report.continueSeriesSeasonNumber()).isNull();
        assertThat(report.continueSeriesEpisodeNumber()).isNull();
    }

    @Test
    void latestSeriesStateIsSelectedBeforeWindowAndDeletedRecordsDoNotMaskProgress() {
        var tooRecent = series("Too recent");
        var eligible = series("Eligible");
        var deleted = log(eligible, Status.DONE, 1);
        deleted.setDeletedAt(NOW);
        when(logs.findByUserId(USER_ID)).thenReturn(List.of(
                log(tooRecent, Status.IN_PROGRESS, 1),
                log(tooRecent, Status.IN_PROGRESS, 5),
                log(eligible, Status.IN_PROGRESS, 14),
                deleted
        ));

        assertThat(service.personalReport(USER_ID).continueSeriesTitleId()).isEqualTo(eligible.getId());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 14, 15})
    void usesInclusiveKoreanCalendarBoundaries(int daysAgo) {
        var title = series("Series");
        var record = log(title, Status.IN_PROGRESS, daysAgo);
        record.setWatchedAt(record.getWatchedAt().withOffsetSameInstant(ZoneOffset.UTC));
        when(logs.findByUserId(USER_ID)).thenReturn(List.of(record));

        assertThat(service.personalReport(USER_ID).continueSeriesTitleId())
                .isEqualTo(daysAgo == 2 || daysAgo == 14 ? title.getId() : null);
    }

    private static TitleEntity series(String name) {
        return new TitleEntity(UUID.randomUUID(), TitleType.series, name);
    }

    private static WatchLogEntity log(TitleEntity title, Status status, int daysAgo) {
        var log = new WatchLogEntity(UUID.randomUUID(), title, status);
        log.setWatchedAt(NOW.minusDays(daysAgo));
        log.setSeasonNumber(1);
        log.setEpisodeNumber(3);
        return log;
    }
}
