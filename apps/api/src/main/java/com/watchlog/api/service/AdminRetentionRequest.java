package com.watchlog.api.service;

import com.watchlog.api.dto.AdminRetentionDto.Months;
import com.watchlog.api.dto.AdminRetentionDto.PartialMonth;
import com.watchlog.api.dto.AdminRetentionDto.Window;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

record AdminRetentionRequest(AdminAnalyticsWindow window, Months months, String scope, OffsetDateTime generatedAt) {
    private static final Set<Integer> DAYS = Set.of(7, 14, 28, 30, 90, 180);
    private static final Set<String> SCOPES = Set.of("all", "movie", "series", "book");
    private static final Pattern ISO_DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    static AdminRetentionRequest parse(String days, String end, String rawScope, OffsetDateTime now) {
        int size;
        try {
            size = days == null ? 28 : Integer.parseInt(days);
        } catch (NumberFormatException invalid) {
            throw new AdminAnalyticsRequestException("unsupported_analytics_window");
        }
        if (!DAYS.contains(size)) {
            throw new AdminAnalyticsRequestException("unsupported_analytics_window");
        }
        String scope = rawScope == null ? "all" : rawScope.toLowerCase(Locale.ROOT);
        if (!SCOPES.contains(scope)) {
            throw new AdminAnalyticsRequestException("unsupported_retention_scope");
        }
        LocalDate date = null;
        if (end != null) {
            if (!ISO_DATE.matcher(end).matches()) {
                throw new AdminAnalyticsRequestException("invalid_analytics_end");
            }
            try {
                date = LocalDate.parse(end);
            } catch (DateTimeParseException invalid) {
                throw new AdminAnalyticsRequestException("invalid_analytics_end");
            }
        }
        var window = AdminAnalyticsWindow.completed(size, date, now);
        var endMonth = YearMonth.from(window.end());
        var anchor = endMonth.minusMonths(1);
        var completed = IntStream.range(0, 6).mapToObj(index -> anchor.minusMonths(5 - index)).toList();
        var partial = window.end().getDayOfMonth() == 1 ? null
                : new PartialMonth(endMonth, AdminAnalyticsWindow.midnight(endMonth.atDay(1)), window.to());
        var months = new Months(anchor, completed, completed.subList(0, 5), partial);
        return new AdminRetentionRequest(window, months, scope,
                now.atZoneSameInstant(AdminAnalyticsWindow.KST).toOffsetDateTime());
    }

    Window responseWindow() {
        return new Window(window.days(), window.from(), window.to(), window.end());
    }
}
