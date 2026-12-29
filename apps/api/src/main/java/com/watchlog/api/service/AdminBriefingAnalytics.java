package com.watchlog.api.service;

import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Card;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Metric;
import com.watchlog.api.dto.AdminPlatformSummaryDto;
import com.watchlog.api.dto.DailyReportDto.Average;
import com.watchlog.api.dto.DailyReportDto.InternalStatsDto;
import com.watchlog.api.dto.DailyReportDto.Previous7Days;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

@Service
class AdminBriefingAnalytics {
    private final JdbcTemplate jdbc;
    private final AnalyticsMetricsQuery metrics;
    private final AnalyticsObservation observation;
    private final AdminLaunchAnalyticsQuery launches;
    private final AdminRetentionAnalyticsQuery retention;

    AdminBriefingAnalytics(JdbcTemplate jdbc, AnalyticsMetricsQuery metrics, AnalyticsObservation observation) {
        this.jdbc = jdbc;
        this.metrics = metrics;
        this.observation = observation;
        this.launches = new AdminLaunchAnalyticsQuery(jdbc, observation);
        this.retention = new AdminRetentionAnalyticsQuery(jdbc, observation);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Day daily(LocalDate date, OffsetDateTime asOf, boolean includeLaunchSignals) {
        var window = new AdminAnalyticsWindow(1, date.plusDays(1));
        var previous = new AdminAnalyticsWindow(7, date);
        List<Card> signals = includeLaunchSignals ? launches.summarize(new AdminAnalyticsWindow(14, window.end())).cards() : List.of();
        return new Day(internal(window), dailyAverage(previous), platforms(window), launches.ai(window).metrics(),
                feedback(window, asOf), signals);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Week weekly(LocalDate end, OffsetDateTime asOf) {
        var latest = new AdminAnalyticsWindow(7, end);
        var previous = new AdminAnalyticsWindow(7, end.minusDays(7));
        var last28 = new AdminAnalyticsWindow(28, end);
        var last14 = new AdminAnalyticsWindow(14, end);
        var retentionRequest = AdminRetentionRequest.parse(null, end.toString(), "all", asOf);
        return new Week(latest, internal(latest), internal(previous), internal(last28), platforms(latest), launches.ai(latest).metrics(),
                launches.summarize(last14).cards(), launches.summarize(last28).cards(),
                retentionRequest.months().anchorCompletedMonth(), retention.consecutiveTwoMonths(retentionRequest));
    }

    private InternalStatsDto internal(AdminAnalyticsWindow window) {
        var period = metrics.summarize(window.from(), window.to());
        var reach = period.reach();
        return new InternalStatsDto(period.appOpenActors(), reach.titleSearchActors(), reach.titleSelectActors(),
                reach.loginActors(), reach.firstLogCreateActors(), reach.logCreateActors(),
                observation.countCreatedLogs(window.from(), window.to()), period.activity(), reach);
    }

    private Previous7Days dailyAverage(AdminAnalyticsWindow window) {
        var days = metrics.summarizeDaily(window.from(), window.to());
        long qualified = 0, sessions = 0, firstLogs = 0, loggers = 0, logins = 0;
        for (var day : days) {
            qualified += day.activity().qualifiedActors();
            sessions += day.activity().appOpenSessions();
            firstLogs += day.reach().firstLogCreateActors();
            loggers += day.reach().logCreateActors();
            logins += day.reach().loginActors();
        }
        long created = observation.countCreatedLogs(window.from(), window.to());
        return new Previous7Days(window.from(), window.to(), new Average(average(qualified), average(sessions),
                average(firstLogs), average(loggers), average(created), average(logins)));
    }

    private static BigDecimal average(long total) {
        return BigDecimal.valueOf(total).divide(BigDecimal.valueOf(7), 1, RoundingMode.HALF_UP);
    }

    private List<AdminPlatformSummaryDto> platforms(AdminAnalyticsWindow window) {
        return metrics.summarizeResolvedPlatforms(window.from(), window.to()).stream()
                .map(row -> new AdminPlatformSummaryDto(row.platform(), row.events(), row.activeUsers(),
                        row.rawAppOpenEvents(), row.appOpenSessions(), row.activeClients(), row.qualifiedActors()))
                .toList();
    }

    private FeedbackCounts feedback(AdminAnalyticsWindow window, OffsetDateTime asOf) {
        // Existing threads may only retain message times and the timestamp of their last state change.
        return jdbc.queryForObject("""
                with waiting as (
                    select coalesce(thread.open_wait_since,
                        case when thread.updated_at > history.last_message then thread.updated_at end,
                        history.first_unanswered_message, thread.updated_at) as since
                    from feedback_threads thread
                    left join lateral (
                        select max(created_at) as last_message,
                            min(created_at) filter (where author_role = 'USER'
                                and (last_answer is null or created_at > last_answer)) as first_unanswered_message
                        from (
                            select created_at, author_role,
                                max(created_at) filter (where author_role = 'ADMIN') over () as last_answer
                            from feedback_messages
                            where thread_id = thread.id and thread.open_wait_since is null
                        ) messages
                    ) history on true
                    where thread.status = 'OPEN' and thread.created_at <= ?
                )
                select (select count(*) from feedback_threads where created_at >= ? and created_at < ?) as created,
                    count(*) as open, count(*) filter (where since <= ?) as overdue
                from waiting
                """, (row, index) -> new FeedbackCounts(row.getLong("created"), row.getLong("open"), row.getLong("overdue")),
                asOf, window.from(), window.to(), asOf.minusHours(24));
    }

    record Day(InternalStatsDto internal, Previous7Days previous7Days, List<AdminPlatformSummaryDto> platforms,
               Map<String, Metric> ai, FeedbackCounts feedback, List<Card> signals) {}

    record FeedbackCounts(long created, long open, long overdue) {}

    record Week(AdminAnalyticsWindow window, InternalStatsDto latest, InternalStatsDto previous, InternalStatsDto last28,
                List<AdminPlatformSummaryDto> platforms, Map<String, Metric> ai, List<Card> last14Signals, List<Card> last28Signals,
                YearMonth anchorMonth, long consecutiveTwoMonthRecorders) {}
}
