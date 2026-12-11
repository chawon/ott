package com.watchlog.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.watchlog.api.domain.Occasion;
import com.watchlog.api.domain.Place;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;

public record ChatGptTimelineLogDto(
        Title title, Status status, Integer rating, String ott, LocalDate watchedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer seasonNumber,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer episodeNumber,
        @JsonInclude(JsonInclude.Include.NON_NULL) String note,
        @JsonInclude(JsonInclude.Include.NON_NULL) Place place,
        @JsonInclude(JsonInclude.Include.NON_NULL) Occasion occasion
) {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final BigDecimal TOP_FEELING_THRESHOLD = BigDecimal.valueOf(4.5);

    public static ChatGptTimelineLogDto from(WatchLogEntity log, boolean contextAllowed, boolean includeSeriesPosition) {
        var title = log.getTitle();
        boolean series = includeSeriesPosition && title.getType() == TitleType.series;
        return new ChatGptTimelineLogDto(
                new Title(title.getName(), title.getType(), title.getYear(), httpsPoster(title.getPosterUrl())),
                log.getStatus(),
                feeling(log.getRating()),
                log.getOtt(),
                log.getWatchedAt().atZoneSameInstant(SEOUL).toLocalDate(),
                series ? log.getSeasonNumber() : null,
                series ? log.getEpisodeNumber() : null,
                contextAllowed ? log.getNote() : null,
                contextAllowed ? log.getPlace() : null,
                contextAllowed ? log.getOccasion() : null
        );
    }

    private static Integer feeling(BigDecimal rating) {
        if (rating == null || rating.signum() <= 0 || rating.compareTo(BigDecimal.valueOf(5)) > 0) return null;
        if (rating.compareTo(TOP_FEELING_THRESHOLD) >= 0) return 5;
        return rating.compareTo(BigDecimal.valueOf(3)) >= 0 ? 3 : 1;
    }

    private static String httpsPoster(String posterUrl) {
        if (posterUrl == null) return null;
        try {
            URI uri = URI.create(posterUrl);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getRawUserInfo() == null) {
                return posterUrl;
            }
        } catch (IllegalArgumentException invalidUri) {
            return null;
        }
        return null;
    }

    public record Title(String name, TitleType type, Integer year, String posterUrl) {}
}
