package com.watchlog.api.service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

record AdminAnalyticsWindow(int days, LocalDate end) {
    static final ZoneId KST = ZoneId.of("Asia/Seoul");

    static AdminAnalyticsWindow completed(int days, LocalDate end, OffsetDateTime now) {
        var today = now.atZoneSameInstant(KST).toLocalDate();
        if (end != null && end.isAfter(today)) {
            throw new AdminAnalyticsRequestException("invalid_analytics_end");
        }
        return new AdminAnalyticsWindow(days, end == null ? today : end);
    }

    LocalDate start() {
        return end.minusDays(days);
    }

    OffsetDateTime from() {
        return midnight(start());
    }

    OffsetDateTime to() {
        return midnight(end);
    }

    static OffsetDateTime midnight(LocalDate date) {
        return date.atStartOfDay(KST).toOffsetDateTime();
    }

}
