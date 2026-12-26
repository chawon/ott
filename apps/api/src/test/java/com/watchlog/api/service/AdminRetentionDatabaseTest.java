package com.watchlog.api.service;

import com.watchlog.api.dto.AdminRetentionDto;
import com.watchlog.api.dto.AdminRetentionDto.Cohort;
import com.watchlog.api.dto.AdminRetentionDto.MonthlyActivity;
import com.watchlog.api.dto.AdminRetentionDto.Ratio;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AdminRetentionDatabaseTest {

    private static final String SCHEMA = "retention_test_" + UUID.randomUUID().toString().replace("-", "");
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2027-01-01T00:01:00+09:00");
    private static PostgreSQLContainer container;
    private static JdbcTemplate admin;
    private static JdbcTemplate jdbc;
    private static AdminRetentionAnalyticsQuery query;

    @BeforeAll
    static void setUpDatabase() {
        String url = System.getenv("SYNC_TEST_JDBC_URL");
        String user = System.getenv().getOrDefault("SYNC_TEST_DB_USER", "watchlog");
        String password = "";
        if (url == null || url.isBlank()) {
            assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Requires Docker or disposable SYNC_TEST_JDBC_URL");
            container = new PostgreSQLContainer("postgres:16-alpine");
            container.start();
            url = container.getJdbcUrl();
            user = container.getUsername();
            password = container.getPassword();
        }
        admin = new JdbcTemplate(new DriverManagerDataSource(url, user, password));
        admin.execute("create schema " + SCHEMA);
        var dataSource = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA,
                user, password);
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").defaultSchema(SCHEMA).load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        query = new AdminRetentionAnalyticsQuery(jdbc, new AnalyticsObservation(jdbc, "SYNTH-OPERATOR", "SYNTH-REVIEW"));
    }

    @AfterAll
    static void closeDatabase() {
        if (admin != null) admin.execute("drop schema " + SCHEMA + " cascade");
        if (container != null) container.stop();
    }

    @BeforeEach
    void clearFixtures() {
        jdbc.execute("truncate users, titles, analytics_events, chatgpt_oauth_authorization_codes cascade");
    }

    @Test
    void cohortGenreUsesTheOriginalMonthEndAfterDifferentGenreAdditionsAndDeletions() {
        UUID first = account();
        UUID inactive = account();
        UUID mixed = account();
        started(first, "movie", "2026-11-10", "DONE");
        started(inactive, "movie", "2026-11-12", "DONE");
        started(first, "book", "2026-12-10", "DONE");

        var genreAddition = report("2027-01-01", "all");
        assertThat(mix(genreAddition, "movie_only").currentHoldings().users()).isEqualTo(1);
        assertThat(mix(genreAddition, "video_and_book").currentHoldings().users()).isEqualTo(1);
        assertRatio(mix(genreAddition, "movie_only").firstMonthToM1Retention(), 1L, 2, "50.0", "measured");
        assertRatio(mix(genreAddition, "video_and_book").firstMonthToM1Retention(), 0L, 0, null, "empty");

        started(mixed, "movie", "2026-11-14", "DONE");
        UUID deletedBook = started(mixed, "book", "2026-11-14", "DONE");
        started(mixed, "movie", "2026-12-13", "DONE");
        deleteLog(deletedBook, "2026-12-15");

        var november = report("2026-12-01", "all");
        assertThat(mix(november, "video_and_book").currentHoldings().users()).isEqualTo(1);
        assertRatio(cohort(november, "2026-11").m1(), null, 3, null, "not_reached");

        var december = report("2027-01-01", "all");
        assertThat(mix(december, "movie_only").currentHoldings().users()).isEqualTo(2);
        assertThat(mix(december, "video_and_book").currentHoldings().users()).isEqualTo(1);
        assertThat(mix(december, "movie_only").currentHoldings().medianRecordsPerUser()).isEqualByComparingTo("1.5");
        assertThat(mix(december, "video_and_book").currentHoldings().medianRecordsPerUser()).isEqualByComparingTo("2.0");
        var movies = mix(december, "movie_only");
        assertRatio(movies.firstMonthToM1Retention(), 1L, 2, "50.0", "measured");
        assertThat(movies.priorToLastMonthRetention()).isEqualTo(movies.firstMonthToM1Retention());
        var mixedCohort = mix(december, "video_and_book");
        assertRatio(mixedCohort.firstMonthToM1Retention(), 1L, 1, "100.0", "measured");
        assertThat(mixedCohort.priorToLastMonthRetention()).isEqualTo(mixedCohort.firstMonthToM1Retention());
        assertRatio(mix(december, "book_only").firstMonthToM1Retention(), 0L, 0, null, "empty");
        assertRatio(cohort(december, "2026-11").m1(), 2L, 3, "66.7", "measured");
        assertThat(december.batchRetentionComparison()).extracting(AdminRetentionDto.BatchRetention::m1)
                .containsExactly(movies.firstMonthToM1Retention(), mixedCohort.firstMonthToM1Retention(),
                        new Ratio(0L, 0, null, "empty"));

        var books = report("2027-01-01", "BOOK");
        assertThat(books.scope()).isEqualTo("book");
        assertThat(books.comparisonScope()).isEqualTo("all");
        assertThat(books.totalRecordedUsers()).isEqualTo(1);
        assertThat(books.monthlySeries()).isNotEqualTo(december.monthlySeries());
        assertThat(books.genreMixComparison()).isEqualTo(december.genreMixComparison());
        assertThat(books.completionPacing()).isEqualTo(december.completionPacing());
        assertThat(books.entryGenreBreakdown()).isEqualTo(december.entryGenreBreakdown());
    }

    @Test
    void aggregatesAllVideoAndBookCombinationsBeforeCalculatingDepth() {
        UUID seriesAndBook = account();
        UUID allTypes = account();
        for (String type : new String[] {"series", "book"}) {
            started(seriesAndBook, type, "2026-11-01", "DONE");
            started(allTypes, type, "2026-11-01", "DONE");
        }
        started(allTypes, "movie", "2026-11-02", "DONE");
        var december = report("2027-01-01", "movie");

        var mix = mix(december, "video_and_book");
        assertThat(mix.currentHoldings().users()).isEqualTo(2);
        assertRatio(mix.currentHoldings().share(), 2L, 2, "100.0", "measured");
        assertThat(mix.currentHoldings().medianRecordsPerUser()).isEqualByComparingTo("2.5");
        assertThat(mix.currentHoldings().averageRecordsPerUser()).isEqualByComparingTo("2.5");
        assertRatio(mix.firstMonthToM1Retention(), 0L, 2, "0.0", "measured");
        assertThat(december.entryGenreBreakdown().stream().mapToLong(AdminRetentionDto.EntryGenre::expandedToOtherGenreUsers).sum())
                .isEqualTo(2);
    }

    @Test
    void reconstructsFirstCompletionAndBlocksLateOrIneligibleSnapshots() {
        UUID reader = account();
        UUID series = started(reader, "series", "2026-11-10", "IN_PROGRESS");
        snapshot(series, "2026-11-24", "DONE");
        snapshot(series, "2026-12-05", "IN_PROGRESS");
        UUID nextDay = started(reader, "book", "2026-12-10", "IN_PROGRESS");
        snapshot(nextDay, "2026-12-26", "DONE");
        log(reader, "book", "2026-11-10", "2026-12-25", "DONE");
        UUID lateSync = log(reader, "book", "2026-11-10", "2026-12-25", "DONE");
        snapshot(lateSync, "2026-12-27", "DONE");
        UUID beforeCreation = log(reader, "movie", "2026-11-10", "2026-12-25", "DONE");
        snapshot(beforeCreation, "2026-11-09", "DONE");

        var report = report("2026-12-26", "all");
        assertThat(report.recordsByStatus()).isEqualTo(new AdminRetentionDto.RecordsByStatus(1, 2, 0, 2));
        var books = pacing(report, "book");
        assertThat(books.indeterminateInitialHistoryRecords()).isEqualTo(2);
        assertRatio(books.inProgress().reach(), 0L, 1, "0.0", "measured");
        assertThat(books.inProgress().medianDaysToDone()).isNull();
        assertRatio(books.wishlist().reach(), 0L, 0, null, "indeterminate");
        assertThat(pacing(report, "movie").indeterminateInitialHistoryRecords()).isEqualTo(1);
        var seriesPacing = pacing(report, "series");
        assertThat(seriesPacing.inProgress().medianDaysToDone()).isEqualByComparingTo("14.0");
        assertRatio(seriesPacing.inProgress().reach(), 1L, 1, "100.0", "measured");
        assertThat(month(report, "2026-11").completedTransitionUsers()).isEqualTo(1);
        assertThat(month(report, "2026-12").completedTransitionUsers()).isZero();
        assertThat(month(report, "2026-12").partial()).isTrue();
        assertThat(month(report, "2026-12").to()).isEqualTo(kst("2026-12-26"));
        assertThat(report.months().anchorCompletedMonth()).isEqualTo(YearMonth.parse("2026-11"));
        assertRatio(cohort(report, "2026-11").m1(), null, 1, null, "not_reached");
    }

    @Test
    void onlyMaterialProgressWithoutCreationContributesToProgressOnlyAndRetention() {
        UUID steady = account();
        UUID skippedMonth = account();
        UUID unchanged = account();
        UUID newUser = account();
        UUID steadyLog = started(steady, "series", "2026-09-01", "IN_PROGRESS");
        UUID skippedLog = started(skippedMonth, "series", "2026-09-01", "IN_PROGRESS");
        UUID unchangedLog = started(unchanged, "series", "2026-10-06", "IN_PROGRESS");
        snapshot(steadyLog, "2026-10-02", "IN_PROGRESS", null, null, null, "Synthetic change", "2020-01-01");
        snapshot(steadyLog, "2026-11-03", "IN_PROGRESS", 1, 2, null, "Synthetic change", "2020-01-01");
        snapshot(skippedLog, "2026-11-03", "IN_PROGRESS", null, null, new BigDecimal("4.5"), null, "2020-01-01");
        snapshot(unchangedLog, "2026-11-03", "IN_PROGRESS", null, null, null, null, "2020-01-01");
        snapshot(unchangedLog, "2026-12-03", "DONE");
        UUID newLog = started(newUser, "series", "2026-11-03", "IN_PROGRESS");
        snapshot(newLog, "2026-11-10", "DONE");
        snapshot(newLog, "2026-12-02", "IN_PROGRESS");

        var report = report("2026-12-26", "series");
        var october = month(report, "2026-10");
        assertThat(october.createUsers()).isEqualTo(1);
        assertThat(october.progressOnlyUsers()).isEqualTo(1);
        var november = month(report, "2026-11");
        assertThat(november.createUsers()).isEqualTo(1);
        assertThat(november.progressOnlyUsers()).isEqualTo(2);
        assertThat(november.activeRecorders()).isEqualTo(3);
        assertThat(november.firstMonthRecorders()).isEqualTo(1);
        assertThat(november.returningRecorders()).isEqualTo(2);
        assertThat(november.completedTransitionUsers()).isEqualTo(1);
        assertThat(report.steadySummary()).isEqualTo(new AdminRetentionDto.SteadySummary(1, 1, 2));
        var september = cohort(report, "2026-09");
        assertRatio(september.m1(), 1L, 2, "50.0", "measured");
        assertRatio(september.m2(), 2L, 2, "100.0", "measured");
        assertRatio(september.m3(), null, 2, null, "not_reached");
        assertRatio(cohort(report, "2026-10").m1(), 0L, 1, "0.0", "measured");
        assertThat(month(report, "2026-12").progressOnlyUsers()).isEqualTo(2);
        assertThat(month(report, "2026-12").completedTransitionUsers()).isEqualTo(1);
    }

    @Test
    void usesServerCreationDayAndIncludesDeletionExactlyAtTheMonthBoundary() {
        UUID batch = account();
        for (int i = 1; i <= 5; i++) {
            UUID log = started(batch, "movie", "2026-12-20", "DONE");
            jdbc.update("update watch_logs set watched_at = ? where id = ?", kst((2020 + i) + "-01-01"), log);
        }
        UUID boundary = account();
        UUID removedLog = started(boundary, "movie", "2026-11-30T23:58:00", "DONE");
        UUID removedTitle = started(boundary, "book", "2026-11-30T23:59:00", "WISHLIST");
        UUID removedEarly = started(account(), "series", "2026-11-30T23:58:00", "DONE");
        deleteLog(removedLog, "2026-12-01");
        jdbc.update("update titles set deleted_at = ? where id = (select title_id from watch_logs where id = ?)",
                kst("2026-12-01"), removedTitle);
        deleteLog(removedEarly, "2026-11-30T23:59:59");
        started(account(), "book", "2026-12-26", "WISHLIST");

        var atBoundary = report("2026-12-01", "all");
        assertThat(atBoundary.totalRecordedUsers()).isEqualTo(1);
        assertThat(atBoundary.totalActiveRecords()).isEqualTo(2);
        assertThat(atBoundary.months().partialMonth()).isNull();
        var after = report("2026-12-26", "all");
        assertThat(after.totalActiveRecords()).isEqualTo(5);
        assertThat(after.settled5PlusUsers()).isEqualTo(1);
        assertThat(after.firstDayBatch().cohortNewRecorders()).isEqualTo(2);
        assertThat(after.firstDayBatch().buckets()).extracting(AdminRetentionDto.UserBucket::users).containsExactly(0L, 1L, 1L);
        assertThat(after.firstDayBatch().batchTypeUsers()).isEqualTo(new AdminRetentionDto.BatchTypeUsers(2, 0, 0, 0));
        assertThat(after.periodBatch().periodCreatedRecords()).isEqualTo(7);
        assertRatio(after.periodBatch().day3PlusUsers(), 1L, 2, "50.0", "measured");
        assertRatio(after.periodBatch().day5PlusUsers(), 1L, 2, "50.0", "measured");
        assertRatio(after.periodBatch().recordsOn3PlusDays(), 5L, 7, "71.4", "measured");
        assertThat(month(after, "2026-11").activeRecorders()).isEqualTo(1);
        assertThat(month(after, "2026-12").activeRecorders()).isEqualTo(1);
    }

    @Test
    void respectsDurableAccountAndMergeExclusionWithoutEventsAndSeparatesConnections() {
        UUID first = account();
        UUID second = account();
        UUID unrecorded = account();
        started(first, "movie", "2026-10-10", "DONE");
        started(second, "book", "2026-10-11", "WISHLIST");
        started(account("SYNTH-OPERATOR"), "movie", "2026-10-10", "DONE");
        started(account("SYNTH-REVIEW"), "series", "2026-10-10", "IN_PROGRESS");
        UUID marked = started(second, "movie", "2026-11-10", "IN_PROGRESS");
        snapshot(marked, "2026-11-12", "DONE");
        jdbc.update("insert into analytics_excluded_watch_logs (watch_log_id) values (?)", marked);
        started(null, "movie", "2026-10-12", "DONE");
        device(first, "iOS");
        device(first, null);
        device(second, "Android");
        device(second, "AI");
        device(unrecorded, "AI");
        approval(first, "2026-11-29");
        approval(first, "2026-11-30");
        approval(second, "2026-12-01");
        approval(unrecorded, "2026-11-30");
        jdbc.update("""
                insert into analytics_events (event_id, user_id, session_id, event_name, platform, properties, occurred_at)
                values (?, ?, 'synthetic', 'log_create', 'web', '{"test":true}', ?)
                """, UUID.randomUUID(), first, kst("2026-10-10"));

        var beforeCleanup = report("2026-12-01", "all");
        jdbc.update("delete from analytics_events");
        var afterCleanup = report("2026-12-01", "all");
        assertThat(afterCleanup).isEqualTo(beforeCleanup);
        assertThat(afterCleanup.totalRecordedUsers()).isEqualTo(2);
        assertThat(afterCleanup.totalActiveRecords()).isEqualTo(2);
        assertThat(month(afterCleanup, "2026-11").activeRecorders()).isZero();
        var connections = afterCleanup.connectionSnapshot();
        assertThat(connections.registeredAt()).isEqualTo(NOW);
        assertThat(connections.approvalBefore()).isEqualTo(kst("2026-12-01"));
        assertRatio(connections.multiRegisteredDeviceUsers(), 1L, 2, "50.0", "measured");
        assertRatio(connections.currentAiRegisteredUsers(), 1L, 2, "50.0", "measured");
        assertRatio(connections.approvedAiOauthUsers(), 1L, 2, "50.0", "measured");
        assertRatio(report("2026-12-01", "movie").connectionSnapshot().currentAiRegisteredUsers(), 0L, 1, "0.0", "measured");
    }

    private static UUID account() {
        return account(UUID.randomUUID().toString().substring(0, 16));
    }

    private static UUID account(String code) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into users (id, pairing_code) values (?, ?)", id, code);
        return id;
    }

    private static UUID started(UUID user, String type, String at, String status) {
        UUID log = log(user, type, at, at, status);
        snapshot(log, at, status);
        return log;
    }

    private static UUID log(UUID user, String type, String created, String updated, String status) {
        UUID title = UUID.randomUUID();
        UUID log = UUID.randomUUID();
        jdbc.update("insert into titles (id, type, name) values (?, ?, 'Synthetic')", title, type);
        jdbc.update("""
                insert into watch_logs (id, title_id, user_id, status, created_at, updated_at, watched_at)
                values (?, ?, ?, ?, ?, ?, ?)
                """, log, title, user, status, kst(created), kst(updated), kst(created));
        return log;
    }

    private static void deleteLog(UUID log, String at) {
        jdbc.update("update watch_logs set deleted_at = ? where id = ?", kst(at), log);
    }

    private static void snapshot(UUID log, String at, String status) {
        snapshot(log, at, status, null, null, null, null, at);
    }

    private static void snapshot(UUID log, String at, String status, Integer season, Integer episode, BigDecimal rating,
                                 String note, String watched) {
        jdbc.update("""
                insert into watch_log_history
                    (id, log_id, recorded_at, status, spoiler, watched_at, season_number, episode_number, rating, note)
                values (?, ?, ?, ?, false, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), log, kst(at), status, kst(watched), season, episode, rating, note);
    }

    private static void device(UUID user, String os) {
        jdbc.update("insert into user_devices (id, user_id, os) values (?, ?, ?)", UUID.randomUUID(), user, os);
    }

    private static void approval(UUID user, String at) {
        jdbc.update("""
                insert into chatgpt_oauth_authorization_codes
                    (code, client_id, redirect_uri, code_challenge, scopes, user_id, device_id, created_at, expires_at)
                values (?, 'synthetic', 'https://example.test', 'synthetic', 'timeline.read', ?, ?, ?, ?)
                """, UUID.randomUUID().toString(), user, UUID.randomUUID(), kst(at), kst(at).plusMinutes(10));
    }

    private static AdminRetentionDto report(String end, String scope) {
        return query.summarize(AdminRetentionRequest.parse(null, end, scope, NOW));
    }

    private static Cohort cohort(AdminRetentionDto report, String month) {
        return report.cohortMatrix().stream().filter(row -> row.month().equals(YearMonth.parse(month))).findFirst().orElseThrow();
    }

    private static MonthlyActivity month(AdminRetentionDto report, String month) {
        return report.monthlySeries().stream().filter(row -> row.month().equals(YearMonth.parse(month))).findFirst().orElseThrow();
    }

    private static AdminRetentionDto.GenreMix mix(AdminRetentionDto report, String key) {
        return report.genreMixComparison().stream().filter(row -> row.key().equals(key)).findFirst().orElseThrow();
    }

    private static AdminRetentionDto.CompletionPacing pacing(AdminRetentionDto report, String type) {
        return report.completionPacing().stream().filter(row -> row.titleType().equals(type)).findFirst().orElseThrow();
    }

    private static OffsetDateTime kst(String value) {
        return OffsetDateTime.parse((value.length() == 10 ? value + "T00:00:00" : value) + "+09:00");
    }

    private static void assertRatio(Ratio actual, Long numerator, long denominator, String rate, String availability) {
        assertThat(actual).isEqualTo(new Ratio(numerator, denominator, rate == null ? null : new BigDecimal(rate), availability));
    }
}
