package com.watchlog.api.service;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

final class SeriesContinueCandidates {
    private static final Comparator<WatchLogEntity> RECENCY = Comparator
            .comparing((WatchLogEntity log) -> log.getWatchedAt().toInstant())
            .thenComparing(log -> log.getCreatedAt().toInstant())
            .thenComparing(log -> log.getId().toString());

    private SeriesContinueCandidates() {}

    static Optional<WatchLogEntity> latestEligible(List<WatchLogEntity> activeLogs, LocalDate today, ZoneId zone) {
        Map<SeriesIdentity, WatchLogEntity> latestBySeries = new HashMap<>();
        for (WatchLogEntity log : activeLogs) {
            TitleEntity title = log.getTitle();
            if (title != null && title.getType() == TitleType.series) {
                latestBySeries.merge(SeriesIdentity.of(title), log,
                        (previous, current) -> RECENCY.compare(previous, current) >= 0 ? previous : current);
            }
        }

        LocalDate earliest = today.minusDays(14);
        LocalDate latest = today.minusDays(2);
        return latestBySeries.values().stream()
                .filter(log -> log.getStatus() == Status.IN_PROGRESS)
                .filter(log -> {
                    LocalDate watched = log.getWatchedAt().atZoneSameInstant(zone).toLocalDate();
                    return !watched.isBefore(earliest) && !watched.isAfter(latest);
                })
                .max(RECENCY);
    }

    private record SeriesIdentity(UUID titleId, String provider, String providerId) {
        static SeriesIdentity of(TitleEntity title) {
            String provider = title.getProvider();
            String providerId = title.getProviderId();
            if (provider != null && !provider.isBlank() && !"LOCAL".equals(provider)
                    && providerId != null && !providerId.isBlank()) {
                return new SeriesIdentity(null, provider, providerId);
            }
            return new SeriesIdentity(title.getId(), null, null);
        }
    }
}
