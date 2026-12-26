package com.watchlog.api.service;

import com.watchlog.api.dto.DailyReportDto;
import com.watchlog.api.dto.ReportDeliveryDto;
import com.watchlog.api.dto.ReportDeliveryDto.State;
import com.watchlog.api.dto.ReportDeliveryDto.Type;
import com.watchlog.api.notify.TelegramAdminLinks;
import com.watchlog.api.notify.TelegramDelivery;
import com.watchlog.api.notify.TelegramDelivery.Outcome;
import com.watchlog.api.service.BriefingDeliveryRecords.Attempt;
import com.watchlog.api.service.BriefingDeliveryRecords.Existing;
import com.watchlog.api.service.BriefingDeliveryRecords.Key;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BriefingWorkflowDatabaseTest {
    private static final String SCHEMA = "briefing_test_" + UUID.randomUUID().toString().replace("-", "");
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-30T10:00:00+09:00");
    private static final LocalDate DAY = LocalDate.parse("2026-12-27");
    private static final LocalDate END = DAY.plusDays(1);
    private static PostgreSQLContainer container;
    private static JdbcTemplate admin;
    private static JdbcTemplate jdbc;
    private static AnnotationConfigApplicationContext context;
    private static BriefingDeliveryRecords records;
    private static AdminBriefingAnalytics analytics;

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
        var migrations = Flyway.configure().dataSource(dataSource).defaultSchema(SCHEMA).locations("classpath:db/migration");
        migrations.target("39.2").load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        UUID legacy = account("SYNTH-LEGACY");
        log(legacy, "2026-10-01");
        migrations.target(MigrationVersion.LATEST).load().migrate();
        assertThat(jdbc.queryForObject("select count(*) from watch_logs where user_id = ?", Long.class, legacy)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select version from flyway_schema_history where version = '39.3' and success", String.class))
                .isEqualTo("39.3");
        assertThat(jdbc.queryForObject("select version from flyway_schema_history where version = '39.4' and success", String.class))
                .isEqualTo("39.4");

        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> dataSource);
        context.registerBean(JdbcTemplate.class, () -> jdbc);
        context.registerBean(AnalyticsObservation.class, () -> new AnalyticsObservation(jdbc, "SYNTH-OPERATOR", "SYNTH-REVIEW"));
        context.register(TxConfig.class, AnalyticsMetricsQuery.class, AdminBriefingAnalytics.class, BriefingDeliveryRecords.class);
        context.refresh();
        records = context.getBean(BriefingDeliveryRecords.class);
        analytics = context.getBean(AdminBriefingAnalytics.class);
    }

    @AfterAll
    static void closeDatabase() {
        if (context != null) context.close();
        if (admin != null) admin.execute("drop schema " + SCHEMA + " cascade");
        if (container != null) container.stop();
    }

    @BeforeEach
    void cleanFixtures() {
        jdbc.execute("truncate admin_briefing_deliveries, analytics_events, feedback_threads, watch_logs restart identity cascade");
    }

    @Test
    void separatesChosenDayFromCurrentFeedbackAndAppliesTheDurableExclusions() {
        UUID general = account();
        UUID operator = account("SYNTH-OPERATOR");
        UUID reviewer = account("SYNTH-REVIEW");
        var day = DAY.toString();
        log(general, day);
        log(operator, day);
        log(reviewer, day);
        log(general, END.toString());
        jdbc.update("insert into analytics_excluded_watch_logs(watch_log_id) values (?)", log(general, day));
        event(general, "2026-12-20", "app_open");
        event(general, "2026-12-26", "app_open");
        event(general, day, "app_open");
        event(general, END.toString(), "app_open");
        event(operator, day, "app_open");
        event(reviewer, day, "app_open");
        feedback(general, day, "OPEN");
        feedback(general, day, "CLOSED");
        feedback(general, "2026-12-30T09:00:00", "OPEN");

        var actual = analytics.daily(DAY, NOW, true);
        assertThat(actual.internal().activity().appOpenSessions()).isEqualTo(1);
        assertThat(actual.internal().dbLogCreateCount()).isEqualTo(1);
        assertThat(actual.previous7Days().from()).isEqualTo(kst("2026-12-20"));
        assertThat(actual.previous7Days().to()).isEqualTo(kst(day));
        assertThat(actual.previous7Days().average().appOpenSessions()).isEqualByComparingTo("0.3");
        assertThat(actual.feedback()).isEqualTo(new AdminBriefingAnalytics.FeedbackCounts(2, 2, 1));
        assertThat(actual.platforms()).hasSize(10).anySatisfy(row -> {
            assertThat(row.platform()).isEqualTo("web");
            assertThat(row.appOpenSessions()).isEqualTo(1);
        });
        assertThat(actual.ai().get("mcpReadAccounts").availability()).isEqualTo("not_collected");
        assertThat(actual.ai().get("mcpReadAccounts").value()).isNull();
    }

    @Test
    void usesFixedWeeklyWindowsAndTheSamePreviousCompletedMonthCohort() {
        UUID general = account();
        UUID withProgress = account();
        UUID operator = account("SYNTH-OPERATOR");
        log(general, "2026-10-31");
        log(general, "2026-11-01");
        UUID edited = log(withProgress, "2026-10-29");
        snapshot(edited, "2026-11-22", 4.5);
        log(operator, "2026-10-20");
        log(operator, "2026-11-20");
        log(general, "2026-12-20");
        log(general, "2026-12-21");
        log(general, "2026-12-28");

        var week = analytics.weekly(END, NOW);
        assertThat(week.window().from()).isEqualTo(kst("2026-12-21"));
        assertThat(week.latest().dbLogCreateCount()).isEqualTo(1);
        assertThat(week.previous().dbLogCreateCount()).isEqualTo(1);
        assertThat(week.last28().dbLogCreateCount()).isEqualTo(2);
        assertThat(week.anchorMonth()).isEqualTo(YearMonth.parse("2026-11"));
        assertThat(week.consecutiveTwoMonthRecorders()).isEqualTo(2);
        assertThat(week.last14Signals()).hasSize(7);
        assertThat(week.last28Signals()).hasSize(7);
        var calendar = week.last14Signals().getFirst();
        assertThat(calendar.days()).isEqualTo(28);
        assertThat(calendar.from()).isEqualTo(kst("2026-12-22"));
        assertThat(calendar.availability()).isEqualTo("partial_window");
        assertThat(BriefingMessage.weekly(week)).contains("2026-11-30 ~ 2026-12-27",
                "2개월 연속 기록자 2명 (2026-10 · 2026-11 완료월)");
    }

    @Test
    void feedbackWaitStartsWithTheCurrentOpenIntervalAndContinuesThroughFollowUps() {
        UUID user = account();
        UUID answered = feedback(user, "2026-12-27", "ANSWERED");
        message(answered, "USER", "2026-12-27");
        message(answered, "ADMIN", "2026-12-28");
        transition(answered, "OPEN", "2026-12-30T07:00:00");
        message(answered, "USER", "2026-12-30T07:00:00");

        UUID reopened = feedback(user, "2026-12-27", "CLOSED");
        message(reopened, "USER", "2026-12-27");
        transition(reopened, "OPEN", "2026-12-30T08:00:00");
        message(reopened, "USER", "2026-12-30T09:00:00");
        transition(reopened, "OPEN", "2026-12-30T09:00:00");

        UUID stillWaiting = feedback(user, "2026-12-27", "OPEN");
        message(stillWaiting, "USER", "2026-12-30T09:00:00");
        transition(stillWaiting, "OPEN", "2026-12-30T09:00:00");

        UUID legacy = feedback(user, "2026-12-27", "OPEN");
        message(legacy, "USER", "2026-12-27");
        message(legacy, "ADMIN", "2026-12-28");
        message(legacy, "USER", "2026-12-30T09:00:00");
        jdbc.update("update feedback_threads set open_wait_since=null, updated_at=? where id=?", kst("2026-12-30T09:00:00"), legacy);

        var snapshot = analytics.daily(DAY, NOW, false).feedback();
        assertThat(snapshot).isEqualTo(new AdminBriefingAnalytics.FeedbackCounts(4, 4, 1));
        assertThat(analytics.daily(DAY, NOW.plusHours(24), false).feedback().overdue()).isEqualTo(4);
    }

    @Test
    void concurrentManualAndScheduledRequestsShareOneCommittedReservation() throws Exception {
        Key key = new Key(Type.DAILY, DAY);
        Attempt attempt = (Attempt) records.reserve(key, false, false);
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var sending = executor.submit(() -> records.complete(attempt, () -> {
                started.countDown();
                try {
                    if (!finish.await(8, TimeUnit.SECONDS)) throw new AssertionError("Missing fixture release");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(interrupted);
                }
                return State.SENT;
            }));
            try {
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(records.snapshot(key).state()).isEqualTo(State.PENDING);
                assertThat(existing(key, true, true)).isEqualTo("pending");
                assertThat(existing(key, false, false)).isEqualTo("pending");
            } finally {
                finish.countDown();
            }
            assertThat(sending.get(5, TimeUnit.SECONDS).status()).isEqualTo("sent");
        }
        assertThat(existing(key, true, false)).isEqualTo("already_sent");
        var confirmed = (Attempt) records.reserve(key, true, true);
        assertThat(confirmed.number()).isEqualTo(2);
        assertThat(records.complete(confirmed, () -> State.SENT).status()).isEqualTo("sent");
    }

    @Test
    void competingFirstRequestsCanOnlyCreateOneAttempt() throws Exception {
        var key = new Key(Type.WEEKLY, END);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var manual = executor.submit(() -> {
                if (!start.await(5, TimeUnit.SECONDS)) throw new AssertionError("Missing fixture release");
                return records.reserve(key, true, false);
            });
            var scheduled = executor.submit(() -> {
                if (!start.await(5, TimeUnit.SECONDS)) throw new AssertionError("Missing fixture release");
                return records.reserve(key, false, false);
            });
            start.countDown();
            assertThat(List.of(manual.get(5, TimeUnit.SECONDS), scheduled.get(5, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(new Attempt(key, 1), new Existing(new ReportDeliveryDto(
                            Type.WEEKLY, END, State.PENDING, "pending", records.snapshot(key).updatedAt())));
        }
    }

    @Test
    void anExpiredReservationIsAmbiguousAndCannotSendAfterAConfirmedReplacement() {
        Key key = new Key(Type.DAILY, DAY);
        var original = (Attempt) records.reserve(key, true, false);
        jdbc.update("update admin_briefing_deliveries set updated_at = clock_timestamp() - interval '3 minutes'");
        assertThat(records.snapshot(key).state()).isEqualTo(State.DELIVERY_UNKNOWN);
        assertThat(existing(key, false, false)).isEqualTo("delivery_unknown_check_channel");
        assertThat(existing(key, true, false)).isEqualTo("delivery_unknown_check_channel");
        var replacement = (Attempt) records.reserve(key, true, true);
        assertThat(records.complete(original, () -> { throw new AssertionError("Old reservation tried to send"); }).status())
                .isEqualTo("pending");
        assertThat(records.complete(replacement, () -> State.SENT).status()).isEqualTo("sent");
    }

    @Test
    void schedulesStayOffByDefaultAndAnUnconfirmedResultNeverResendsAutomatically() {
        var transport = mock(TelegramDelivery.class);
        var disabled = service(transport, false);
        disabled.scheduledWeeklySend();
        verifyNoInteractions(transport);
        assertThat(records.snapshot(new Key(Type.WEEKLY, END)).state()).isEqualTo(State.NOT_ATTEMPTED);

        when(transport.isConfigured()).thenReturn(true);
        when(transport.send(anyString(), anyMap())).thenReturn(Outcome.TIMEOUT, Outcome.CONNECTION_FAILED, Outcome.SENT);
        disabled.scheduledSend();
        disabled.scheduledSend();
        assertThat(disabled.sendDaily(null, null).status()).isEqualTo("delivery_unknown_check_channel");
        assertThat(disabled.sendDaily(DAY.toString(), null).status()).isEqualTo("failed_before_send");
        assertThat(existing(new Key(Type.DAILY, DAY), false, false)).isEqualTo("failed_before_send");
        assertThat(disabled.sendDaily(DAY.toString(), null).status()).isEqualTo("sent");
        verify(transport, times(3)).send(anyString(), anyMap());
        var enabled = service(transport, true);
        enabled.scheduledWeeklySend();
        enabled.scheduledWeeklySend();
        assertThat(records.snapshot(new Key(Type.WEEKLY, END)).state()).isEqualTo(State.SENT);
        verify(transport, times(4)).send(anyString(), anyMap());
    }

    private static DailyReportService service(TelegramDelivery transport, boolean weeklyEnabled) {
        var cloudflare = mock(CloudflareAnalyticsService.class);
        when(cloudflare.fetchDay(any())).thenReturn(new DailyReportDto.CloudflareStatsDto(0, 0, 0, null));
        var ga4 = mock(GoogleAnalyticsService.class);
        when(ga4.fetchDay(any())).thenReturn(new DailyReportDto.Ga4StatsDto(0, 0, 0, 0, null));
        var k8s = mock(KubernetesStatusService.class);
        when(k8s.fetchStatus()).thenReturn(new DailyReportDto.K8sStatusDto(List.of(), "Synthetic unavailable"));
        return new DailyReportService(analytics, cloudflare, ga4, k8s, records, transport,
                new TelegramAdminLinks(false, ""), "synthetic", "dev", weeklyEnabled, Clock.fixed(NOW.toInstant(), AdminAnalyticsWindow.KST));
    }

    private static String existing(Key key, boolean manual, boolean force) {
        return ((Existing) records.reserve(key, manual, force)).result().status();
    }

    private static UUID account() {
        return account(UUID.randomUUID().toString().substring(0, 16));
    }

    private static UUID account(String code) {
        UUID uuid = UUID.randomUUID();
        jdbc.update("insert into users(id,pairing_code) values (?,?) on conflict(pairing_code) do nothing", uuid, code);
        return jdbc.queryForObject("select id from users where pairing_code=?", UUID.class, code);
    }

    private static UUID log(UUID user, String at) {
        UUID title = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        jdbc.update("insert into titles(id,type,name) values (?, 'movie', 'Synthetic')", title);
        jdbc.update("insert into watch_logs(id,title_id,user_id,status,created_at,updated_at) values (?,?,?,'DONE',?,?)",
                id, title, user, kst(at), kst(at));
        snapshot(id, at, null);
        return id;
    }

    private static void snapshot(UUID log, String at, Double rating) {
        jdbc.update("""
                insert into watch_log_history(id,log_id,recorded_at,status,spoiler,watched_at,rating)
                values (?,?,?,'DONE',false,?,?)
                """, UUID.randomUUID(), log, kst(at), kst(at), rating);
    }

    private static void event(UUID user, String at, String type) {
        UUID session = UUID.randomUUID();
        jdbc.update("insert into analytics_events(event_id,user_id,session_id,event_name,platform,occurred_at) values (?,?,?,?,'web',?)",
                UUID.randomUUID(), user, session.toString(), type, kst(at));
    }

    private static UUID feedback(UUID user, String at, String state) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into feedback_threads(id,user_id,category,status,created_at) values (?,?,'QUESTION',?,?)",
                id, user, state, kst(at));
        return id;
    }

    private static void message(UUID thread, String role, String at) {
        jdbc.update("insert into feedback_messages(id,thread_id,author_role,body,created_at) values (?,?,?,'Synthetic',?)",
                UUID.randomUUID(), thread, role, kst(at));
    }

    private static void transition(UUID thread, String state, String at) {
        jdbc.update("update feedback_threads set status=?, updated_at=? where id=?", state, kst(at), thread);
    }

    private static OffsetDateTime kst(String date) {
        return OffsetDateTime.parse((date.length() == 10 ? date + "T00:00:00" : date) + "+09:00");
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TxConfig {
        @Bean
        JdbcTransactionManager transactionManager(DataSource dataSource) {
            return new JdbcTransactionManager(dataSource);
        }
    }
}
