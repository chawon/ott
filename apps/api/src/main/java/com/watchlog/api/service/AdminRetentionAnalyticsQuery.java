package com.watchlog.api.service;

import com.watchlog.api.dto.AdminRetentionDto;
import com.watchlog.api.dto.AdminRetentionDto.BatchRetention;
import com.watchlog.api.dto.AdminRetentionDto.BatchTypeUsers;
import com.watchlog.api.dto.AdminRetentionDto.Cohort;
import com.watchlog.api.dto.AdminRetentionDto.CompletionFrom;
import com.watchlog.api.dto.AdminRetentionDto.CompletionPacing;
import com.watchlog.api.dto.AdminRetentionDto.ConnectionSnapshot;
import com.watchlog.api.dto.AdminRetentionDto.CurrentHoldings;
import com.watchlog.api.dto.AdminRetentionDto.EntryGenre;
import com.watchlog.api.dto.AdminRetentionDto.FirstDayBatch;
import com.watchlog.api.dto.AdminRetentionDto.GenreMix;
import com.watchlog.api.dto.AdminRetentionDto.MonthlyActivity;
import com.watchlog.api.dto.AdminRetentionDto.PeriodBatch;
import com.watchlog.api.dto.AdminRetentionDto.Ratio;
import com.watchlog.api.dto.AdminRetentionDto.RecordsByStatus;
import com.watchlog.api.dto.AdminRetentionDto.SteadySummary;
import com.watchlog.api.dto.AdminRetentionDto.UserBucket;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

final class AdminRetentionAnalyticsQuery {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final List<String> DEPTH_KEYS = List.of("1", "2_4", "5_9", "10_29", "30_plus");
    private static final List<String> TITLE_TYPES = List.of("movie", "series", "book");
    private static final List<MixKey> MIXES = List.of(new MixKey("movie_only", 1), new MixKey("series_only", 2),
            new MixKey("book_only", 4), new MixKey("video_both", 3), new MixKey("video_and_book", 7));
    private static final List<String> LIMITATIONS = List.of("retained_records_only", "server_sync_required",
            "historical_deletion_and_restore_limits", "merged_history_origin_unavailable", "current_device_registrations");

    private final JdbcTemplate jdbc;
    private final AnalyticsObservation observation;

    AdminRetentionAnalyticsQuery(JdbcTemplate jdbc, AnalyticsObservation observation) {
        this.jdbc = jdbc;
        this.observation = observation;
    }

    AdminRetentionDto summarize(AdminRetentionRequest request) {
        var months = request.months();
        String result = jdbc.queryForObject(AdminRetentionSql.REPORT, String.class, parameters(request));
        var report = JSON.readTree(result);
        var holdings = report.path("holdings");
        long users = number(holdings, "users");
        long records = number(holdings, "records");
        return new AdminRetentionDto("ko", request.generatedAt(), request.responseWindow(), months, request.scope(), "all",
                LIMITATIONS, users, records, number(holdings, "settled"), decimal(holdings, "median"),
                depthBuckets(report, users), recordsByStatus(report, records), connections(report, users, request),
                firstDayBatch(report), periodBatch(report), monthlySeries(report, request), steadySummary(report),
                cohorts(report, months.displayedCompletedMonths(), months.anchorCompletedMonth()), batches(report),
                completion(report), genreMix(report), entryGenres(report));
    }

    long consecutiveTwoMonths(AdminRetentionRequest request) {
        return jdbc.queryForObject(AdminRetentionSql.CONSECUTIVE_TWO_MONTHS, Long.class, parameters(request));
    }

    private Object[] parameters(AdminRetentionRequest request) {
        var window = request.window();
        var months = request.months();
        return observation.parameters(window.from(), window.to(), months.displayedCompletedMonths().getFirst().atDay(1),
                months.anchorCompletedMonth().atDay(1), window.end(), request.scope());
    }

    private static List<UserBucket> depthBuckets(JsonNode report, long total) {
        return DEPTH_KEYS.stream().map(key -> {
            long users = number(row(report.path("depth"), "key", key), "users");
            return new UserBucket(key, users, rate(users, total));
        }).toList();
    }

    private static RecordsByStatus recordsByStatus(JsonNode report, long totalRecords) {
        var states = report.path("states");
        long done = number(row(states, "status", "DONE"), "records");
        long progress = number(row(states, "status", "IN_PROGRESS"), "records");
        long wishlist = number(row(states, "status", "WISHLIST"), "records");
        return new RecordsByStatus(done, progress, wishlist, totalRecords - done - progress - wishlist);
    }

    private static ConnectionSnapshot connections(JsonNode report, long users, AdminRetentionRequest request) {
        var connection = report.path("connection");
        return new ConnectionSnapshot(request.generatedAt(), request.window().to(),
                rate(number(connection, "multi_device"), users), rate(number(connection, "current_ai"), users),
                rate(number(connection, "approved_ai"), users));
    }

    private static FirstDayBatch firstDayBatch(JsonNode report) {
        var first = report.path("firstDay");
        long total = number(first, "users");
        var buckets = List.of("single", "batch_2_4", "batch_5_plus").stream().map(key -> {
            long users = number(first, key);
            return new UserBucket(key, users, rate(users, total));
        }).toList();
        return new FirstDayBatch(total, buckets, new BatchTypeUsers(number(first, "done"), number(first, "wishlist"),
                number(first, "progress"), number(first, "unknown")));
    }

    private static PeriodBatch periodBatch(JsonNode report) {
        var period = report.path("period");
        long users = number(period, "users");
        long records = number(period, "records");
        return new PeriodBatch(users, records, rate(number(period, "users_3_plus"), users),
                rate(number(period, "users_5_plus"), users), rate(number(period, "records_3_plus"), records));
    }

    private static List<MonthlyActivity> monthlySeries(JsonNode report, AdminRetentionRequest request) {
        var months = new ArrayList<>(request.months().displayedCompletedMonths());
        if (request.months().partialMonth() != null) {
            months.add(request.months().partialMonth().month());
        }
        return months.stream().map(month -> {
            boolean partial = month.isAfter(request.months().anchorCompletedMonth());
            var from = AdminAnalyticsWindow.midnight(month.atDay(1));
            var to = partial ? request.window().to() : AdminAnalyticsWindow.midnight(month.plusMonths(1).atDay(1));
            var monthRow = row(report.path("months"), "month", month.atDay(1).toString());
            long created = number(monthRow, "create_users");
            long revised = number(monthRow, "progress_only_users");
            return new MonthlyActivity(month, from, to, partial, created, revised, created + revised,
                    number(monthRow, "first_users"), number(monthRow, "returning_users"), number(monthRow, "completion_users"));
        }).toList();
    }

    private static SteadySummary steadySummary(JsonNode report) {
        var steady = report.path("steady");
        return new SteadySummary(number(steady, "consecutive_2"), number(steady, "consecutive_3"), number(steady, "two_of_three"));
    }

    private static List<Cohort> cohorts(JsonNode report, List<YearMonth> months, YearMonth anchor) {
        return months.stream().map(month -> {
            var cohort = row(report.path("cohorts"), "month", month.atDay(1).toString());
            long m0 = number(cohort, "m0");
            return new Cohort(month, m0, reached(month, anchor, 1, number(cohort, "m1"), m0),
                    reached(month, anchor, 2, number(cohort, "m2"), m0),
                    reached(month, anchor, 3, number(cohort, "m3"), m0));
        }).toList();
    }

    private static Ratio reached(YearMonth month, YearMonth anchor, int offset, long numerator, long denominator) {
        return month.plusMonths(offset).isAfter(anchor) ? new Ratio(null, denominator, null, "not_reached")
                : rate(numerator, denominator);
    }

    private static List<BatchRetention> batches(JsonNode report) {
        var grouped = report.path("bundlesM1");
        var single = row(grouped, "key", "single");
        var small = row(grouped, "key", "batch_2_4");
        var large = row(grouped, "key", "batch_5_plus");
        long largeDone = number(large, "numerator");
        long largeStart = number(large, "denominator");
        return List.of(new BatchRetention("single", rate(number(single, "numerator"), number(single, "denominator"))),
                new BatchRetention("batch_2_plus", rate(number(small, "numerator") + largeDone,
                        number(small, "denominator") + largeStart)),
                new BatchRetention("batch_5_plus", rate(largeDone, largeStart)));
    }

    private static List<CompletionPacing> completion(JsonNode report) {
        var completion = report.path("completion");
        return TITLE_TYPES.stream().map(type -> {
            var unknown = find(completion, "title_type", type, "start_status", "unknown");
            long indeterminate = number(unknown, "records");
            return new CompletionPacing(type, indeterminate,
                    started(find(completion, "title_type", type, "start_status", "IN_PROGRESS"), indeterminate),
                    started(find(completion, "title_type", type, "start_status", "WISHLIST"), indeterminate));
        }).toList();
    }

    private static CompletionFrom started(JsonNode row, long indeterminate) {
        long started = number(row, "records");
        long completed = number(row, "completed");
        Ratio reach = started == 0 && indeterminate > 0 ? new Ratio(0L, 0, null, "indeterminate") : rate(completed, started);
        return new CompletionFrom(started, completed, decimal(row, "median"), reach);
    }

    private static List<GenreMix> genreMix(JsonNode report) {
        var current = report.path("currentMix");
        var retention = report.path("retentionMix");
        long total = sumUsers(current);
        return MIXES.stream().map(mix -> {
            String bits = Integer.toString(mix.bits());
            var holding = row(current, "genres", bits);
            long users = number(holding, "users");
            return new GenreMix(mix.key(), new CurrentHoldings(users, rate(users, total), decimal(holding, "median"),
                    decimal(holding, "average")), retentionRate(retention, bits, "prior"), retentionRate(retention, bits, "m1"));
        }).toList();
    }

    private static Ratio retentionRate(JsonNode retention, String bits, String comparison) {
        var cohort = find(retention, "genres", bits, "comparison", comparison);
        return rate(number(cohort, "numerator"), number(cohort, "denominator"));
    }

    private static List<EntryGenre> entryGenres(JsonNode report) {
        var entries = report.path("entry");
        long total = sumUsers(entries);
        return TITLE_TYPES.stream().map(type -> {
            var entry = row(entries, "title_type", type);
            long users = number(entry, "users");
            return new EntryGenre(type, users, rate(users, total), number(entry, "expanded"));
        }).toList();
    }

    private static Ratio rate(long numerator, long denominator) {
        if (denominator == 0) {
            return new Ratio(0L, 0, null, "empty");
        }
        var percent = BigDecimal.valueOf(numerator).movePointRight(2).divide(BigDecimal.valueOf(denominator), 1, RoundingMode.HALF_UP);
        return new Ratio(numerator, denominator, percent, "measured");
    }

    private static long sumUsers(JsonNode rows) {
        long users = 0;
        for (var row : rows) {
            users += number(row, "users");
        }
        return users;
    }

    private static long number(JsonNode row, String key) {
        return row == null ? 0L : row.path(key).asLong(0);
    }

    private static BigDecimal decimal(JsonNode row, String key) {
        if (row == null || !row.path(key).isNumber()) {
            return null;
        }
        return row.get(key).decimalValue().setScale(1, RoundingMode.HALF_UP);
    }

    private static JsonNode row(JsonNode rows, String field, String value) {
        for (var row : rows) {
            if (value.equals(row.path(field).asText())) {
                return row;
            }
        }
        return null;
    }

    private static JsonNode find(JsonNode rows, String field, String value, String secondField, String secondValue) {
        for (var row : rows) {
            if (value.equals(row.path(field).asText()) && secondValue.equals(row.path(secondField).asText())) {
                return row;
            }
        }
        return null;
    }

    private record MixKey(String key, int bits) {}
}
