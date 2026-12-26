package com.watchlog.api.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.regex.Pattern;

final class AdminReportDates {
    private static final Pattern ISO_DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private AdminReportDates() {}

    static LocalDate daily(String value, LocalDate today) {
        if (value == null) return today.minusDays(1);
        var date = parse(value, "invalid_report_date");
        if (!date.isBefore(today)) throw new AdminAnalyticsRequestException("invalid_report_date");
        return date;
    }

    static LocalDate weekly(String value, LocalDate today) {
        var latest = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (value == null) return latest;
        var date = parse(value, "invalid_report_week_end");
        if (date.getDayOfWeek() != DayOfWeek.MONDAY || date.isAfter(latest)) {
            throw new AdminAnalyticsRequestException("invalid_report_week_end");
        }
        return date;
    }

    static boolean force(String value) {
        if (value == null || value.equals("false")) return false;
        if (value.equals("true")) return true;
        throw new AdminAnalyticsRequestException("invalid_report_force");
    }

    private static LocalDate parse(String value, String code) {
        if (!ISO_DATE.matcher(value).matches()) throw new AdminAnalyticsRequestException(code);
        try {
            var date = LocalDate.parse(value);
            if (date.getYear() < 1) throw new AdminAnalyticsRequestException(code);
            return date;
        } catch (DateTimeParseException invalid) {
            throw new AdminAnalyticsRequestException(code);
        }
    }
}
