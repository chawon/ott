package com.watchlog.api.service;

import com.watchlog.api.dto.AdminLaunchAnalyticsDto;
import com.watchlog.api.dto.AdminMigrationStatusDto;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.OffsetDateTime;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AnalyticsMetricsQueryTest {

    private static final String SCHEMA = "analytics_test_" + UUID.randomUUID().toString().replace("-", "");
    private static PostgreSQLContainer container;
    private static JdbcTemplate admin;
    private static JdbcTemplate jdbcTemplate;
    private static AnalyticsMetricsQuery metricsQuery;
    private static AcquisitionAnalyticsQuery acquisitionQuery;
    private static AnalyticsObservation observation;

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
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .defaultSchema(SCHEMA)
                .load()
                .migrate();
        jdbcTemplate = new JdbcTemplate(dataSource);
        observation = new AnalyticsObservation(jdbcTemplate, "", "");
        metricsQuery = new AnalyticsMetricsQuery(jdbcTemplate, observation);
        acquisitionQuery = new AcquisitionAnalyticsQuery(jdbcTemplate, observation);
    }

    @AfterAll
    static void closeDatabase() {
        if (admin != null) admin.execute("drop schema " + SCHEMA + " cascade");
        if (container != null) container.stop();
    }

    @BeforeEach
    void clearAnalyticsEvents() {
        jdbcTemplate.update("delete from analytics_events");
        jdbcTemplate.update("delete from watch_logs");
    }

    @Test
    void repeatedAppOpenInOneSessionCountsAsOneSessionAndOneClient() {
        OffsetDateTime from = kstDayStart();
        OffsetDateTime to = from.plusDays(1);
        UUID clientId = UUID.randomUUID();

        insertEvent("app_open", null, clientId, "session-1", from.plusHours(1), "web", "{}");
        insertEvent("app_open", null, clientId, "session-1", from.plusHours(2), "web", "{}");

        var summary = metricsQuery.summarize(from, to);

        assertThat(summary.activity().rawAppOpenEvents()).isEqualTo(2);
        assertThat(summary.activity().appOpenSessions()).isEqualTo(1);
        assertThat(summary.activity().activeClients()).isEqualTo(1);
        assertThat(summary.activity().qualifiedActors()).isZero();
    }

    @Test
    void oneClientAcrossTwoSessionsCountsAsTwoSessionsAndOneClient() {
        OffsetDateTime from = kstDayStart();
        UUID clientId = UUID.randomUUID();
        insertEvent("app_open", null, clientId, "session-1", from.plusHours(1), "web", "{}");
        insertEvent("app_open", null, clientId, "session-2", from.plusHours(2), "web", "{}");

        var activity = metricsQuery.summarize(from, from.plusDays(1)).activity();

        assertThat(activity.appOpenSessions()).isEqualTo(2);
        assertThat(activity.activeClients()).isEqualTo(1);
    }

    @Test
    void oneSessionSurvivesClientChurn() {
        OffsetDateTime from = kstDayStart();
        insertEvent("app_open", null, UUID.randomUUID(), "shared-session", from.plusHours(1), "web", "{}");
        insertEvent("app_open", null, UUID.randomUUID(), "shared-session", from.plusHours(2), "web", "{}");

        var activity = metricsQuery.summarize(from, from.plusDays(1)).activity();

        assertThat(activity.rawAppOpenEvents()).isEqualTo(2);
        assertThat(activity.appOpenSessions()).isEqualTo(1);
        assertThat(activity.activeClients()).isEqualTo(2);
    }

    @Test
    void anonymousSearchAndAuthenticatedLogOnOneClientResolveToOneActor() {
        OffsetDateTime from = kstDayStart();
        UUID clientId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        insertEvent("title_search", null, clientId, "session-1", from.plusHours(1), "ios_native", "{}");
        insertEvent("log_create", userId, clientId, "session-1", from.plusHours(2), "ios_native", "{}");

        var summary = metricsQuery.summarize(from, from.plusDays(1));

        assertThat(summary.activity().qualifiedActors()).isEqualTo(1);
        assertThat(summary.reach().titleSearchActors()).isEqualTo(1);
        assertThat(summary.reach().logCreateActors()).isEqualTo(1);
    }

    @Test
    void oneUserAcrossMultipleClientsCountsAsOneQualifiedActor() {
        OffsetDateTime from = kstDayStart();
        UUID userId = UUID.randomUUID();
        insertEvent("title_search", userId, UUID.randomUUID(), "session-1", from.plusHours(1), "web", "{}");
        insertEvent("title_select", userId, UUID.randomUUID(), "session-2", from.plusHours(2), "ios_native", "{}");

        var summary = metricsQuery.summarize(from, from.plusDays(1));

        assertThat(summary.activity().qualifiedActors()).isEqualTo(1);
        assertThat(summary.reach().titleSearchActors()).isEqualTo(1);
        assertThat(summary.reach().titleSelectActors()).isEqualTo(1);
    }

    @Test
    void clientMappedToMultipleUsersDoesNotAttachAnonymousBehaviorToEitherUser() {
        OffsetDateTime from = kstDayStart();
        UUID clientId = UUID.randomUUID();
        UUID firstUser = UUID.randomUUID();
        UUID secondUser = UUID.randomUUID();
        insertEvent("identity_link", firstUser, clientId, "identity-1", from.minusHours(2), "web", "{}");
        insertEvent("identity_link", secondUser, clientId, "identity-2", from.minusHours(1), "web", "{}");
        insertEvent("title_search", null, clientId, "session-1", from.plusHours(1), "web", "{}");
        insertEvent("title_select", firstUser, clientId, "session-1", from.plusHours(2), "web", "{}");

        var summary = metricsQuery.summarize(from, from.plusDays(1));

        assertThat(summary.activity().qualifiedActors()).isEqualTo(2);
    }

    @Test
    void appOpenAndImpressionAloneDoNotQualifyAnActor() {
        OffsetDateTime from = kstDayStart();
        UUID clientId = UUID.randomUUID();
        insertEvent("app_open", null, clientId, "session-1", from.plusHours(1), "web", "{}");
        insertEvent("activation_impression", null, clientId, "session-1", from.plusHours(2), "web", "{}");

        var summary = metricsQuery.summarize(from, from.plusDays(1));

        assertThat(summary.activity().qualifiedActors()).isZero();
        assertThat(summary.reach()).isEqualTo(new com.watchlog.api.dto.AdminReachSummaryDto(0, 0, 0, 0, 0));
    }

    @Test
    void curatorEventsDoNotChangeTheDefaultProductEventSummary() {
        OffsetDateTime from = kstDayStart();
        UUID clientId = UUID.randomUUID();
        insertEvent("app_open", null, clientId, "session-1", from.plusHours(1), "web", "{}");
        insertEvent("curated_impression", null, clientId, "session-1", from.plusHours(2), "web", "{}");
        insertEvent("curated_open", null, clientId, "session-1", from.plusHours(3), "web", "{}");

        var summary = metricsQuery.summarize(from, from.plusDays(1));

        assertThat(summary.events()).isEqualTo(1);
        assertThat(summary.activity().rawAppOpenEvents()).isEqualTo(1);
        assertThat(metricsQuery.summarizeEventBreakdown(from, from.plusDays(1)))
                .extracting(AnalyticsMetricsQuery.EventBreakdownSummary::eventName)
                .containsExactly("app_open");
    }

    @Test
    void titleSelectionWithoutSearchIsIndependentReach() {
        OffsetDateTime from = kstDayStart();
        insertEvent("title_select", null, UUID.randomUUID(), "session-1", from.plusHours(1), "web", "{}");

        var summary = metricsQuery.summarize(from, from.plusDays(1));

        assertThat(summary.reach().titleSearchActors()).isZero();
        assertThat(summary.reach().titleSelectActors()).isEqualTo(1);
        assertThat(summary.activity().qualifiedActors()).isEqualTo(1);
    }

    @Test
    void clientlessLegacyEventsUseSessionAsActorAndSessionKey() {
        OffsetDateTime from = kstDayStart();
        insertEvent("app_open", null, null, "legacy-session", from.plusHours(1), "web", "{}");
        insertEvent("title_select", null, null, "legacy-session", from.plusHours(2), "web", "{}");

        var summary = metricsQuery.summarize(from, from.plusDays(1));

        assertThat(summary.activity().appOpenSessions()).isEqualTo(1);
        assertThat(summary.activity().activeClients()).isZero();
        assertThat(summary.activity().qualifiedActors()).isEqualTo(1);
    }

    @Test
    void blankLegacySessionsFallbackToResolvedActor() {
        OffsetDateTime from = kstDayStart();
        UUID clientId = UUID.randomUUID();
        insertEvent("app_open", null, clientId, " ", from.plusHours(1), "web", "{}");
        insertEvent("app_open", null, clientId, "", from.plusHours(2), "web", "{}");

        var activity = metricsQuery.summarize(from, from.plusDays(1)).activity();

        assertThat(activity.rawAppOpenEvents()).isEqualTo(2);
        assertThat(activity.appOpenSessions()).isEqualTo(1);
    }

    @Test
    void timeRangeIsClosedOpenAndExcludesFutureEvents() {
        OffsetDateTime from = kstDayStart();
        OffsetDateTime to = from.plusDays(1);
        UUID clientId = UUID.randomUUID();
        insertEvent("app_open", null, clientId, "before", from.minusSeconds(1), "web", "{}");
        insertEvent("app_open", null, clientId, "at-from", from, "web", "{}");
        insertEvent("app_open", null, clientId, "before-to", to.minusSeconds(1), "web", "{}");
        insertEvent("app_open", null, clientId, "at-to", to, "web", "{}");
        insertEvent("app_open", null, clientId, "future", to.plusDays(10), "web", "{}");

        var activity = metricsQuery.summarize(from, to).activity();

        assertThat(activity.rawAppOpenEvents()).isEqualTo(2);
        assertThat(activity.appOpenSessions()).isEqualTo(2);
    }

    @Test
    void dailySummaryUsesKstMidnightBoundary() {
        OffsetDateTime from = OffsetDateTime.of(2026, 7, 13, 0, 0, 0, 0, ZoneOffset.ofHours(9));
        OffsetDateTime to = from.plusDays(2);
        insertEvent("app_open", null, UUID.randomUUID(), "before-midnight",
                OffsetDateTime.parse("2026-07-13T14:59:59Z"), "web", "{}");
        insertEvent("app_open", null, UUID.randomUUID(), "after-midnight",
                OffsetDateTime.parse("2026-07-13T15:00:00Z"), "web", "{}");

        List<AnalyticsMetricsQuery.DailySummary> daily = metricsQuery.summarizeDaily(from, to);

        assertThat(daily).extracting(AnalyticsMetricsQuery.DailySummary::day)
                .containsExactly(LocalDate.of(2026, 7, 14), LocalDate.of(2026, 7, 13));
        assertThat(daily).allSatisfy(row -> assertThat(row.activity().appOpenSessions()).isEqualTo(1));
    }

    @Test
    void uniquelyMappedAdminClientIsExcludedAfterActorResolution() {
        OffsetDateTime from = kstDayStart();
        UUID adminId = AnalyticsObservation.EXCLUDED_ADMIN_ID;
        UUID clientId = UUID.randomUUID();
        insertEvent("identity_link", adminId, clientId, "identity", from.minusHours(1), "web", "{}");
        insertEvent("app_open", null, clientId, "session-1", from.plusHours(1), "web", "{}");
        insertEvent("title_search", null, clientId, "session-1", from.plusHours(2), "web", "{}");
        insertEvent("log_create", adminId, clientId, "session-1", from.plusHours(3), "web", "{}");

        var summary = metricsQuery.summarize(from, from.plusDays(1));

        assertThat(summary.activity()).isEqualTo(new com.watchlog.api.dto.AdminActivityWindowDto(0, 0, 0, 0));
        assertThat(summary.reach()).isEqualTo(new com.watchlog.api.dto.AdminReachSummaryDto(0, 0, 0, 0, 0));
    }

    @Test
    void calendarExcludesOperatorLinkedAnonymousEventsOnSharedClientsAndKeepsTheOtherKnownAccount() {
        OffsetDateTime from = kstDayStart();
        UUID operator = AnalyticsObservation.EXCLUDED_ADMIN_ID;
        UUID other = UUID.randomUUID();
        UUID client = UUID.randomUUID();
        String evaluationId = UUID.randomUUID().toString();
        String evaluated = """
                {"eligibility":"eligible","complete":true,"source":"server","policyVersion":"v1","evaluationId":"%s"}
                """.formatted(evaluationId);
        String action = """
                {"policyVersion":"v1","evaluationId":"%s"}
                """.formatted(evaluationId);
        insertEvent("login_success", operator, client, "operator", from.minusHours(2), "web", "{}");
        insertEvent("login_success", other, client, "known", from.minusHours(1), "web", "{}");
        insertEvent("recall_eligibility", operator, client, "operator", from.plusHours(1), "web", evaluated);
        insertEvent("recall_eligibility", null, client, "anonymous", from.plusHours(2), "web", evaluated);
        insertEvent("recall_detail_open", null, client, "anonymous", from.plusHours(3), "web", action);
        insertEvent("recall_eligibility", other, client, "known", from.plusHours(4), "web", evaluated);
        insertEvent("recall_detail_open", other, client, "known", from.plusHours(5), "web", action);

        var metrics = metricsQuery.summarizeCalendar(from, from.plusDays(28));
        assertThat(metrics.recallEligibleActors()).isEqualTo(1);
        assertThat(metrics.recallDetailOpenActors()).isEqualTo(1);
    }

    @Test
    void nativeCalendarUsesOperatorEvidenceAcrossPlatformsWithoutChangingWebIdentity() {
        var window = new AdminAnalyticsWindow(28, LocalDate.of(2026, 12, 29));
        var at = window.to().minusDays(2);
        var launch = new AdminLaunchAnalyticsQuery(jdbcTemplate, observation);
        UUID operator = AnalyticsObservation.EXCLUDED_ADMIN_ID;
        UUID other = UUID.randomUUID();
        UUID newlyLinkedClient = UUID.randomUUID();
        UUID legacyOperatorClient = UUID.randomUUID();
        UUID evaluationId = UUID.randomUUID();
        String eligible = """
                {"eligibility":"eligible","complete":true,"source":"server","policyVersion":"v1","evaluationId":"%s"}
                """.formatted(evaluationId);
        String detail = """
                {"policyVersion":"v1","evaluationId":"%s"}
                """.formatted(evaluationId);
        insertEvent("recall_eligibility", null, newlyLinkedClient, "web", at.plusHours(1), "web", eligible);
        insertEvent("recall_detail_open", null, newlyLinkedClient, "web", at.plusHours(2), "web", detail);
        var webBefore = metricsQuery.summarizeCalendar(window.from(), window.to());
        var datedBefore = launch.calendarSummary(window);
        var launchBefore = card(launch.summarize(window), "calendar");
        assertThat(webBefore.recallEligibleActors()).isEqualTo(1);
        assertThat(webBefore.recallDetailOpenActors()).isEqualTo(1);
        assertThat(datedBefore).isEqualTo(webBefore);
        assertThat(launchBefore.metrics().get("recallDetailActors").value()).isEqualTo(1L);

        insertEvent("recall_eligibility", operator, newlyLinkedClient, "operator", at.plusHours(3), "android_native", eligible);
        insertEvent("app_open", operator, legacyOperatorClient, "operator", at.minusHours(1), "ios_native", "{}");
        insertEvent("recall_eligibility", null, newlyLinkedClient, "anonymous", at.plusHours(4), "macos_native", eligible);
        insertEvent("recall_detail_open", null, newlyLinkedClient, "anonymous", at.plusHours(5), "macos_native", detail);
        insertEvent("recall_eligibility", null, legacyOperatorClient, "anonymous", at.plusHours(4), "macos_native", eligible);
        insertEvent("recall_detail_open", null, legacyOperatorClient, "anonymous", at.plusHours(5), "macos_native", detail);
        insertEvent("recall_eligibility", other, legacyOperatorClient, "known", at.plusHours(6), "macos_native", eligible);
        insertEvent("recall_detail_open", other, legacyOperatorClient, "known", at.plusHours(7), "macos_native", detail);

        assertThat(metricsQuery.summarizeCalendar(window.from(), window.to())).isEqualTo(webBefore);
        assertThat(launch.calendarSummary(window)).isEqualTo(datedBefore);
        assertThat(card(launch.summarize(window), "calendar")).isEqualTo(launchBefore);
        assertThat(metricsQuery.summarizeCalendar(window.from(), window.to(), "android_native").recallEligibleActors()).isZero();
        var mac = metricsQuery.summarizeCalendar(window.from(), window.to(), "macos_native");
        assertThat(mac.recallEligibleActors()).isEqualTo(1);
        assertThat(mac.recallDetailOpenActors()).isEqualTo(1);
    }

    @Test
    void nativeCalendarHonorsConfiguredAccountsAndDurableMergeLinksAfterTheWindow() {
        var from = kstDayStart();
        var to = from.plusDays(28);
        var operator = UUID.randomUUID();
        var reviewer = UUID.randomUUID();
        var regular = UUID.randomUUID();
        var operatorClient = UUID.randomUUID();
        var mergeClient = UUID.randomUUID();
        var observation = new AnalyticsObservation(jdbcTemplate, createAccount(operator), createAccount(reviewer));
        var scoped = new AnalyticsMetricsQuery(jdbcTemplate, observation);
        var at = from.plusHours(1);

        insertEvent("calendar_open", operator, operatorClient, "late-operator", to.plusHours(1), "android_native", "{}");
        insertEvent("calendar_open", null, mergeClient, "server-merge-origin", to, "ios_native", "{}");
        jdbcTemplate.update("update analytics_events set excluded_origin_event = true where session_id = 'server-merge-origin'");

        insertEvent("calendar_open", null, operatorClient, "anonymous-client", at, "windows_native", "{}");
        insertEvent("calendar_open", null, null, "late-operator", at, "windows_native", "{}");
        insertEvent("calendar_open", null, mergeClient, "from-merge-client", at, "windows_native", "{}");
        insertEvent("calendar_open", null, null, "server-merge-origin", at, "windows_native", "{}");
        insertEvent("calendar_open", reviewer, null, "reviewer", at, "windows_native", "{}");
        insertEvent("calendar_open", null, null, "qa", at, "windows_native", "{\"test\":true}");
        insertEvent("calendar_open", null, null, "on-end-boundary", to, "windows_native", "{}");
        insertEvent("calendar_open", regular, mergeClient, "server-merge-origin", at, "windows_native",
                "{\"excluded_origin_event\":true}");

        assertThat(scoped.summarizeCalendar(from, to, "windows_native").calendarOpenActors()).isOne();
        assertThat(scoped.summarizeCalendar(from, to, "android_native").calendarOpenActors()).isZero();
        assertThat(scoped.summarizeCalendar(from, to, "ios_native").calendarOpenActors()).isZero();
    }

    @Test
    void osFamilyDimensionMergesHistoricalAndNormalizedIosKeys() {
        OffsetDateTime from = kstDayStart();
        insertEvent("app_open", null, UUID.randomUUID(), "session-1", from.plusHours(1), "ios_native", "{\"osFamily\":\"iOS\"}");
        insertEvent("app_open", null, UUID.randomUUID(), "session-2", from.plusHours(2), "ios_native", "{\"osFamily\":\"ios\"}");

        var dimensions = metricsQuery.summarizeAppOpenDimension("osFamily", from, from.plusDays(1));

        assertThat(dimensions).singleElement().satisfies(dimension -> {
            assertThat(dimension.key()).isEqualTo("ios");
            assertThat(dimension.events()).isEqualTo(2);
            assertThat(dimension.appOpenSessions()).isEqualTo(2);
            assertThat(dimension.activeClients()).isEqualTo(2);
        });
    }

    @Test
    void eventBreakdownUsesResolvedActors() {
        OffsetDateTime from = kstDayStart();
        UUID clientId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        insertEvent("title_search", null, clientId, "session-1", from.plusHours(1), "ios_native", "{}");
        insertEvent("title_search", userId, clientId, "session-1", from.plusHours(2), "ios_native", "{}");

        var breakdown = metricsQuery.summarizeEventBreakdown(from, from.plusDays(1));

        assertThat(breakdown).singleElement().satisfies(row -> {
            assertThat(row.eventName()).isEqualTo("title_search");
            assertThat(row.events()).isEqualTo(2);
            assertThat(row.actors()).isEqualTo(1);
        });
    }

    @Test
    void acquisitionSummarizesWebSessionsAndSameSessionBehavior() {
        OffsetDateTime from = kstDayStart();
        OffsetDateTime to = from.plusDays(1);
        UUID paidClient = UUID.randomUUID();
        UUID aiClient = UUID.randomUUID();

        insertEvent("app_open", null, paidClient, "paid-session", from.plusHours(1), "web", """
                {"utmSource":"Google","utmMedium":"cpc","utmCampaign":"Launch",
                 "landingPath":"/en/guide","locale":"en"}
                """);
        insertEvent("title_search", null, paidClient, "paid-session", from.plusHours(2), "web", "{}");
        insertEvent("app_open", null, aiClient, "ai-session", from.plusHours(3), "pwa", """
                {"referrer":"https://chatgpt.com","landingPath":"/guide","locale":"ko-KR"}
                """);
        insertEvent("first_log_create", null, aiClient, "ai-session", from.plusHours(4), "pwa", "{}");
        insertEvent("log_create", null, aiClient, "ai-session", from.plusHours(5), "pwa", "{}");

        insertEvent("app_open", null, UUID.randomUUID(), "native-session", from.plusHours(6), "ios_native", "{}");
        insertEvent("title_select", null, UUID.randomUUID(), "orphan-session", from.plusHours(7), "web", "{}");

        var result = acquisitionQuery.summarize(from, to);

        assertThat(result.summary()).isEqualTo(new AcquisitionAnalyticsQuery.Metrics(2, 2, 1, 1));
        assertThat(result.orphanConversionSessions()).isEqualTo(1);
        assertThat(result.byChannel()).extracting(
                AcquisitionAnalyticsQuery.DimensionMetrics::key,
                row -> row.metrics().sessions()
        ).containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("paid_search", 1L),
                org.assertj.core.groups.Tuple.tuple("ai_referral", 1L)
        );
        assertThat(result.byLandingPath()).extracting(AcquisitionAnalyticsQuery.DimensionMetrics::key)
                .containsExactlyInAnyOrder("/en/guide", "/guide");
        assertThat(result.byLocale()).extracting(AcquisitionAnalyticsQuery.DimensionMetrics::key)
                .containsExactlyInAnyOrder("en", "ko");
        assertThat(result.byCampaign()).extracting(AcquisitionAnalyticsQuery.DimensionMetrics::key)
                .containsExactlyInAnyOrder("launch", "none");
    }

    @Test
    void acquisitionUsesTheFirstAppOpenForSessionAttribution() {
        OffsetDateTime from = kstDayStart();
        UUID clientId = UUID.randomUUID();
        insertEvent("app_open", null, clientId, "session-1", from.plusHours(1), "web", """
                {"referrer":"direct","landingPath":"/"}
                """);
        insertEvent("app_open", null, clientId, "session-1", from.plusHours(2), "web", """
                {"utmSource":"google","utmMedium":"cpc","landingPath":"/campaign"}
                """);
        insertEvent("title_select", null, clientId, "session-1", from.plusHours(3), "web", "{}");

        var result = acquisitionQuery.summarize(from, from.plusDays(1));

        assertThat(result.summary()).isEqualTo(new AcquisitionAnalyticsQuery.Metrics(1, 1, 0, 0));
        assertThat(result.byChannel()).singleElement().satisfies(row -> {
            assertThat(row.key()).isEqualTo("direct");
            assertThat(row.metrics().sessions()).isEqualTo(1);
        });
        assertThat(result.byLandingPath()).singleElement()
                .extracting(AcquisitionAnalyticsQuery.DimensionMetrics::key)
                .isEqualTo("/");
    }

    @Test
    void calendarWindowsUseTodayAndPreviousKstCalendarDays() {
        OffsetDateTime utcNow = OffsetDateTime.parse("2026-07-14T16:30:00Z");

        var windows = metricsQuery.calendarWindows(7, utcNow);

        assertThat(windows.days()).isEqualTo(7);
        assertThat(windows.to()).isEqualTo(OffsetDateTime.parse("2026-07-15T01:30:00+09:00"));
        assertThat(windows.todayFrom()).isEqualTo(OffsetDateTime.parse("2026-07-15T00:00:00+09:00"));
        assertThat(windows.periodFrom()).isEqualTo(OffsetDateTime.parse("2026-07-09T00:00:00+09:00"));
        assertThat(windows.last7DaysFrom()).isEqualTo(windows.periodFrom());
        assertThat(windows.last30DaysFrom()).isEqualTo(OffsetDateTime.parse("2026-06-16T00:00:00+09:00"));
    }

    @Test
    void retentionDeletesOnlyEventsStrictlyOlderThanOneHundredEightyDays() {
        OffsetDateTime now = OffsetDateTime.parse("2026-07-19T03:30:00Z");
        UUID clientId = UUID.randomUUID();
        insertEvent("app_open", null, clientId, "expired", now.minusDays(181), "web", "{}");
        insertEvent("app_open", null, clientId, "boundary", now.minusDays(180), "web", "{}");
        insertEvent("app_open", null, clientId, "recent", now.minusDays(179), "web", "{}");

        int deleted = new AnalyticsRetentionService(jdbcTemplate).purgeExpiredEvents(now);

        assertThat(deleted).isEqualTo(1);
        assertThat(jdbcTemplate.queryForList(
                "select session_id from analytics_events order by session_id",
                String.class
        )).containsExactly("boundary", "recent");
    }

    @Test
    void resolvedPlatformsCountAllTwelveRowsButOnlyTwoAppStartsAndResolveDuplicateStartsOnce() {
        var from = kstDayStart();
        for (String name : List.of("app_open", "together_open", "home_wishlist_click", "ai_prompt_copy",
                "calendar_open", "story_ticket_open")) {
            insertEvent(name, null, null, "web-session", from, "web", "web", "{}");
            insertEvent(name, null, null, "installed-session", from, "pwa", "web", "{}");
        }
        var first = metricsQuery.summarizeResolvedPlatforms(from, from.plusDays(1));
        assertThat(first.stream().mapToLong(AnalyticsMetricsQuery.PlatformSummary::events).sum()).isEqualTo(12);
        assertThat(first.stream().mapToLong(AnalyticsMetricsQuery.PlatformSummary::appOpenSessions).sum()).isEqualTo(2);
        for (String platform : List.of("web", "pwa_web")) {
            assertThat(first).filteredOn(row -> row.platform().equals(platform)).singleElement().satisfies(row -> {
                assertThat(row.events()).isEqualTo(6);
                assertThat(row.appOpenSessions()).isOne();
            });
        }
        insertEvent("app_open", null, null, "installed-session", from, "pwa", "{}");
        insertEvent("app_open", null, null, "installed-session", from.plusHours(1), "pwa",
                "{\"windowsRuntime\":\"native\",\"installState\":\"ms_store_native\"}");
        insertEvent("story_ticket_open", null, null, "ticket-standalone", from.plusHours(1), "web",
                "{\"viewerRole\":\"recipient\",\"landingPath\":\"/t/[ticket]\"}");
        var later = metricsQuery.summarizeResolvedPlatforms(from, from.plusDays(1));
        assertThat(later.stream().mapToLong(AnalyticsMetricsQuery.PlatformSummary::events).sum()).isEqualTo(15);
        assertThat(later.stream().mapToLong(AnalyticsMetricsQuery.PlatformSummary::appOpenSessions).sum()).isEqualTo(2);
        assertThat(later).filteredOn(row -> row.platform().equals("pwa_web")).singleElement()
                .satisfies(row -> assertThat(row.appOpenSessions()).isOne());
        assertThat(later).filteredOn(row -> row.platform().equals("windows_native")).singleElement().satisfies(row -> {
            assertThat(row.events()).isOne();
            assertThat(row.appOpenSessions()).isZero();
        });
    }

    @Test
    void completedScopeDropsTestAndOwnerLinkedAnonymousRowsButKeepsOtherExplicitAccounts() {
        var from = kstDayStart();
        var owner = AnalyticsObservation.EXCLUDED_ADMIN_ID;
        var client = UUID.randomUUID();
        var explicit = UUID.randomUUID();
        insertEvent("app_open", owner, client, "operator", from.minusDays(1), "web", "{}");
        insertEvent("app_open", null, client, "ambiguous", from, "web", "{}");
        insertEvent("app_open", null, null, "test", from, "web", "{\"test\":true}");
        insertEvent("app_open", explicit, client, "explicit", from, "web", "{}");
        insertEvent("app_open", null, null, "on-boundary", from.plusDays(1), "web", "{}");
        assertThat(acquisitionQuery.summarize(from, from.plusDays(1)).summary().sessions()).isOne();
        assertThat(metricsQuery.summarize(from, from.plusDays(1)).activity().appOpenSessions()).isOne();
        assertThat(metricsQuery.summarizeDaily(from, from.plusDays(1))).singleElement()
                .satisfies(day -> assertThat(day.events()).isOne());
    }

    @Test
    void curatedUsesRetainedEvidenceAfterEndAndPreservesTheDifferentExplicitAccount() {
        var from = kstDayStart();
        var end = from.plusDays(1);
        var operator = UUID.randomUUID();
        var review = UUID.randomUUID();
        var other = UUID.randomUUID();
        var client = UUID.randomUUID();
        String operatorCode = createAccount(operator);
        String reviewCode = createAccount(review);
        var scope = new AnalyticsObservation(jdbcTemplate,
                " \n" + operatorCode + ", " + operatorCode + "  missing-fixture\t", reviewCode);
        var curated = new CuratedAnalyticsQuery(jdbcTemplate, scope);
        insertEvent("curated_open", operator, null, "excluded-explicit", from, "web", "{}");
        insertEvent("curated_open", review, null, "excluded-review", from, "web", "{}");
        insertEvent("app_open", operator, client, "later-evidence", end.plusHours(1), "web", "{}");
        insertEvent("curated_impression", null, client, "earlier-anonymous-client", from, "web", "{}");
        insertEvent("curated_impression", null, null, "later-evidence", from, "web", "{}");
        insertEvent("curated_impression", null, null, "independent-anonymous", from, "web", "{}");
        insertEvent("curated_human_action", other, client, "later-evidence", from, "web",
                "{\"excluded_origin_event\":true}");
        insertEvent("curated_human_action", other, null, "synthetic-qa", from, "web", "{\"test\":true}");
        insertEvent("curated_open", other, null, "end-boundary", end, "web", "{}");
        assertThat(curated.summarize(from, end)).isEqualTo(new CuratedAnalyticsQuery.Summary(1, 0, 1, 1));
    }

    @Test
    void retentionOnlyDropsHistoricalLinkExclusionsWhenTheirLastEvidenceExpires() {
        var from = kstDayStart();
        var end = from.plusDays(1);
        var now = end.plusDays(7);
        var client = UUID.randomUUID();
        insertEvent("app_open", null, client, "old-origin", end.plusHours(1), "web", "{}");
        jdbcTemplate.update("""
                update analytics_events set excluded_origin_event = true, created_at = ?
                where session_id = 'old-origin'
                """, now.minusDays(181));
        insertEvent("app_open", null, client, "earlier-visit", from, "web", "{}");
        assertThat(metricsQuery.summarize(from, end).activity().appOpenSessions()).isZero();
        assertThat(new AnalyticsRetentionService(jdbcTemplate).purgeExpiredEvents(now)).isOne();
        assertThat(metricsQuery.summarize(from, end).activity().appOpenSessions()).isOne();
    }

    @Test
    void dailyCountFirstSaveAndMigrationUseTheSameEligibleWatchLogs() {
        var at = OffsetDateTime.parse("2026-12-16T14:59:59Z");
        var nextDay = at.plusSeconds(1);
        var reader = UUID.randomUUID();
        var administrator = UUID.randomUUID();
        createAccount(reader);
        String code = createAccount(administrator);
        var scope = new AnalyticsObservation(jdbcTemplate, code, "");
        var launch = new AdminLaunchAnalyticsQuery(jdbcTemplate, scope);
        // This is the resulting domain state after an excluded record moved into a general account.
        UUID moved = insertLog(reader, at);
        jdbcTemplate.update("insert into analytics_excluded_watch_logs (watch_log_id) values (?)", moved);
        insertLog(administrator, at);
        insertLog(reader, nextDay);
        assertThat(scope.countCreatedLogs(at.minusHours(1), nextDay)).isZero();
        assertThat(scope.countCreatedLogs(nextDay, nextDay.plusDays(1))).isOne();
        var window = new AdminAnalyticsWindow(14, LocalDate.of(2026, 12, 31));
        var acquired = launch.summarize(window);
        assertThat(card(acquired, "home").metrics().get("firstSaveDbAccounts").value()).isEqualTo(1L);
        var movedOnly = UUID.randomUUID();
        createAccount(movedOnly);
        jdbcTemplate.update("insert into analytics_excluded_watch_logs (watch_log_id) values (?)",
                insertLog(movedOnly, nextDay));
        assertThat(card(launch.summarize(window), "home").metrics().get("firstSaveDbAccounts").value()).isEqualTo(1L);
        var service = migrationService(scope);
        assertThat(service.adminMigrationStatus("synthetic-admin").totalActiveUsers()).isZero();
    }

    @Test
    void migrationCountsDistinctEligibleAccountsAndKeepsKstDailyCompletionsSeparate() {
        var beforeMidnight = OffsetDateTime.parse("2026-12-25T14:59:59Z");
        var afterMidnight = beforeMidnight.plusSeconds(1);
        var eligible = UUID.randomUUID();
        var belowThreshold = UUID.randomUUID();
        var excluded = UUID.randomUUID();
        createAccount(eligible);
        createAccount(belowThreshold);
        String code = createAccount(excluded);
        var scope = new AnalyticsObservation(jdbcTemplate, code, "");
        var service = migrationService(scope);
        assertThat(service.adminMigrationStatus("synthetic-admin").totalActiveUsers()).isZero();
        insertLog(eligible, beforeMidnight.minusDays(1));
        insertLog(eligible, beforeMidnight.minusDays(1));
        insertLog(belowThreshold, beforeMidnight.minusDays(1));
        insertLog(excluded, beforeMidnight.minusDays(1));
        insertLog(excluded, beforeMidnight.minusDays(1));
        var incomplete = service.adminMigrationStatus("synthetic-admin");
        assertThat(incomplete.totalActiveUsers()).isOne();
        assertThat(incomplete.migratedUsers()).isZero();
        assertThat(incomplete.notMigratedUsers()).isOne();
        assertThat(incomplete.migrationRate()).isZero();
        insertEvent("migration_complete", eligible, null, "eligible-first", beforeMidnight, "web", "{}");
        insertEvent("migration_complete", eligible, null, "eligible-repeat", afterMidnight, "web", "{}");
        insertEvent("migration_complete", belowThreshold, null, "one-log", afterMidnight, "web", "{}");
        insertEvent("migration_complete", excluded, null, "excluded", afterMidnight, "web", "{}");
        insertEvent("migration_complete", eligible, null, "marked-qa", afterMidnight, "web", "{\"test\":true}");
        insertEvent("migration_complete", eligible, null, "out-of-range", afterMidnight.minusDays(14), "web", "{}");
        var complete = service.adminMigrationStatus("synthetic-admin");
        assertThat(complete.totalActiveUsers()).isOne();
        assertThat(complete.migratedUsers()).isOne();
        assertThat(complete.notMigratedUsers()).isZero();
        assertThat(complete.migrationRate()).isEqualTo(100.0);
        assertThat(complete.recentMigrations()).containsExactly(
                new AdminMigrationStatusDto.DailyCount(LocalDate.of(2026, 12, 26), 2),
                new AdminMigrationStatusDto.DailyCount(LocalDate.of(2026, 12, 25), 1));
    }

    private AnalyticsService migrationService(AnalyticsObservation scope) {
        return new AnalyticsService(jdbcTemplate, metricsQuery, acquisitionQuery, null, null, scope,
                "synthetic-admin", OffsetDateTime.parse("2026-12-01T00:00:00+09:00"),
                Clock.fixed(OffsetDateTime.parse("2026-12-26T10:00:00+09:00").toInstant(), ZoneOffset.UTC));
    }

    private String createAccount(UUID account) {
        String code = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbcTemplate.update("insert into users (id, pairing_code) values (?, ?)", account, code);
        return code;
    }

    private UUID insertLog(UUID account, OffsetDateTime createdAt) {
        var title = UUID.randomUUID();
        var log = UUID.randomUUID();
        jdbcTemplate.update("insert into titles (id, type, name) values (?, 'movie', 'Fixture')", title);
        jdbcTemplate.update("insert into watch_logs (id, title_id, user_id, status, created_at) values (?, ?, ?, 'DONE', ?)",
                log, title, account, createdAt);
        return log;
    }

    @Test
    void runtimeSignalsDistinguishAllTenPlatformsAndNativeWinsOverInstallHints() {
        var from = kstDayStart();
        insertEvent("app_open", null, null, "web", from, "web", "{\"installState\":\"pwa_installed\"}");
        insertEvent("app_open", null, null, "pwa", from, "pwa", "{\"installState\":\"pwa_installed\"}");
        insertEvent("app_open", null, null, "unknown-pwa", from, "pwa", "{}");
        insertEvent("app_open", null, null, "windows", from, "pwa",
                "{\"windowsRuntime\":\"native\",\"installState\":\"pwa_installed\"}");
        insertEvent("app_open", null, null, "twa", from, "twa", "{\"androidTwaSignal\":\"referrer\"}");
        insertEvent("app_open", null, null, "android", from, "twa",
                "{\"androidRuntime\":\"native\",\"installState\":\"twa\"}");
        insertEvent("app_open", null, null, "unknown-twa", from, "twa", "{}");
        insertEvent("app_open", null, null, "ipados", from, "ios_native", "{\"osFamily\":\"iPadOS\"}");
        insertEvent("app_open", null, null, "mac", from, "ios_native", "{\"osFamily\":\"macOS\"}");
        insertEvent("app_open", null, null, "unknown-apple", from, "ios_native", "{\"deviceType\":\"desktop\"}");
        var platforms = metricsQuery.summarizeResolvedPlatforms(from, from.plusDays(1));
        assertThat(platforms).extracting(AnalyticsMetricsQuery.PlatformSummary::platform).containsExactlyInAnyOrder(
                "web", "pwa_web", "pwa_unclassified", "windows_native", "android_twa", "android_native",
                "twa_unclassified", "ios_ipados_native", "macos_native", "apple_unclassified");
        assertThat(platforms).allSatisfy(platform -> {
            assertThat(platform.events()).isOne();
            assertThat(platform.appOpenSessions()).isOne();
        });
    }

    @Test
    void launchWindowsUseThirteenThenFourteenHomeDaysAndFixedTwentyEightCalendarDays() {
        var query = new AdminLaunchAnalyticsQuery(jdbcTemplate, observation);
        var end30 = LocalDate.of(2026, 12, 30);
        var now = OffsetDateTime.parse("2026-12-30T16:00:00Z");
        var end31 = end30.plusDays(1);
        var partial = query.summarize(AdminAnalyticsWindow.completed(14, end30, now));
        var full = query.summarize(AdminAnalyticsWindow.completed(14, end31, now));
        assertThat(partial.from().toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 16));
        assertThat(partial.cards()).hasSize(7);
        var homePartial = card(partial, "home");
        assertThat(homePartial.from().toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(java.time.temporal.ChronoUnit.DAYS.between(homePartial.from(), homePartial.to())).isEqualTo(13);
        assertThat(homePartial.availability()).isEqualTo("partial_window");
        var homeFull = card(full, "home");
        assertThat(homeFull.availability()).isEqualTo("measured");
        assertThat(homeFull.metrics().get("togetherEvents").value()).isEqualTo(0L);
        assertThat(homeFull.metrics().get("togetherRate").availability()).isEqualTo("not_estimable");
        assertThat(homeFull.metrics().get("togetherRate").value()).isNull();
        assertThat(card(partial, "calendar").days()).isEqualTo(28);
        assertThat(query.calendarSummary(new AdminAnalyticsWindow(28, end30)).from().toLocalDate())
                .isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(card(partial, "calendar").breakdowns().get("platform")).hasSize(4).allSatisfy(row -> {
            assertThat(row.metrics().get("openActors").value()).isNull();
            assertThat(row.metrics().get("openActors").availability()).isEqualTo("not_collected");
        });
        assertThatThrownBy(() -> AdminAnalyticsWindow.completed(14, end31.plusDays(1), now))
                .isInstanceOf(AdminAnalyticsRequestException.class).hasMessage("invalid_analytics_end");
    }

    @Test
    void launchCardsAttributeOnlyEligibleSubsequentActionsBySessionAndRecallEvaluation() {
        var at = OffsetDateTime.parse("2026-12-24T12:00:00+09:00");
        String ticket = "\"viewerRole\":\"recipient\",\"landingPath\":\"/t/[ticket]\"";
        web("story_ticket_open", "recipient", at, "{" + ticket + "}");
        web("story_ticket_watch_click", "recipient", at.plusSeconds(1),
                "{" + ticket + ",\"actionType\":\"direct_detail\"}");
        web("log_create", "recipient", at.plusSeconds(2), "{" + ticket + ",\"entryPoint\":\"story_ticket\"}");
        web("first_log_create", "recipient", at.plusSeconds(2), "{" + ticket + ",\"entryPoint\":\"story_ticket\"}");
        web("log_create", "recipient", at.plusSeconds(3),
                "{\"viewerRole\":\"sender_self\",\"landingPath\":\"/t/[ticket]\",\"entryPoint\":\"story_ticket\"}");
        web("story_ticket_open", "cancelled", at, "{" + ticket + "}");
        web("story_ticket_draft_open", "cancelled", at.plusSeconds(1), "{" + ticket + "}");
        web("recall_eligibility", "recall", at,
                "{\"evaluationId\":\"eval\",\"policyVersion\":\"v1\",\"eligibility\":\"eligible\",\"complete\":true}");
        web("recall_impression", "recall", at.plusSeconds(1), "{\"evaluationId\":\"eval\",\"policyVersion\":\"v1\"}");
        web("recall_detail_open", "recall", at.plusSeconds(2), "{\"evaluationId\":\"other\",\"policyVersion\":\"v1\"}");
        web("activation_content_type_select", "book", at, "{\"contentType\":\"book\"}");
        web("title_select", "book", at.plusSeconds(1),
                "{\"titleType\":\"book\",\"source\":\"activation_popular_book\"}");
        web("first_log_create", "book", at.plusSeconds(2),
                "{\"titleType\":\"book\",\"source\":\"activation_popular_book\"}");
        web("first_log_create", "book", at.plusSeconds(3),
                "{\"titleType\":\"book\",\"source\":\"activation_popular_book\"}");
        web("android_play_cta_impression", "store", at,
                "{\"installState\":\"browser\",\"osFamily\":\"android\",\"placement\":\"about_platform_card\"}");
        web("android_play_cta_click", "store", at.plusSeconds(1),
                "{\"installState\":\"browser\",\"osFamily\":\"android\",\"placement\":\"about_platform_card\"}");
        web("android_play_cta_click", "unmatched", at.plusSeconds(1),
                "{\"installState\":\"browser\",\"osFamily\":\"windows\",\"placement\":\"about_platform_card\"}");
        web("app_open", "return", at, "{\"utmSource\":\"mcp_widget\",\"utmMedium\":\"ai_connector\",\"utmCampaign\":\"ai_first_record\"}");
        web("ai_prompt_copy", "no-app-open", at, "{\"success\":true,\"includeContext\":false}");
        web("year_end_recap_card_download", "recap", at, "{\"recapKey\":\"2026-YEAR\"}");
        web("app_open", "recap", at, "{\"utmCampaign\":\"recap_2026_threads\"}");
        web("year_end_recap_first_record", "recap", at.plusSeconds(1), "{\"recapKey\":\"2026-YEAR\"}");
        web("app_open", "before-publication", OffsetDateTime.parse("2026-12-06T11:00:00+09:00"),
                "{\"utmCampaign\":\"recap_2026_card_share\"}");
        var result = new AdminLaunchAnalyticsQuery(jdbcTemplate, observation)
                .summarize(new AdminAnalyticsWindow(28, LocalDate.of(2026, 12, 26)));
        var tickets = card(result, "story_ticket").metrics();
        assertThat(tickets.get("recipientSessions").value()).isEqualTo(2L);
        assertThat(tickets.get("reachedSessions").value()).isEqualTo(1L);
        assertThat(tickets.get("recipientReachRate").value()).isEqualTo(0.5);
        assertThat(tickets.get("draftSessions").value()).isEqualTo(1L);
        assertThat(tickets.get("firstSaveSessions").value()).isEqualTo(1L);
        assertThat(card(result, "calendar").metrics().get("recallImpressionActors").value()).isEqualTo(1L);
        assertThat(card(result, "calendar").metrics().get("recallDetailActors").value()).isEqualTo(0L);
        assertThat(card(result, "first_book").metrics().get("firstBookSaveSessions").value()).isEqualTo(1L);
        assertThat(card(result, "store").metrics().get("clickSessions").value()).isEqualTo(1L);
        assertThat(card(result, "ai").metrics().get("returnSessions").value()).isEqualTo(1L);
        assertThat(card(result, "ai").metrics().get("promptCopies").value()).isEqualTo(1L);
        assertThat(card(result, "year_end_recap").metrics().get("campaignSessions").value()).isEqualTo(1L);
        assertThat(card(result, "year_end_recap").metrics().get("campaignFirstSaveSessions").value()).isEqualTo(1L);
        assertThat(card(result, "year_end_recap").breakdowns().get("publicationPhase")).hasSize(2);
    }

    @Test
    void ticketRedactionRetainsOnlyTheQaMarkerNeededForLaunchFiltering() {
        assertThat(StoryTicketAnalytics.redactedProperties(Map.of(
                "viewerRole", "recipient", "landingPath", "/t/synthetic",
                "test", true, "title", "private test title", "ticketCode", "synthetic")))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "viewerRole", "recipient", "landingPath", "/t/[ticket]", "test", true));
    }

    @Test
    void aiApprovalsCountFirstStoredApprovalAcrossConnectorsAndKeepUnobservedReadingSeparate() {
        var at = OffsetDateTime.parse("2026-12-24T12:00:00+09:00");
        var first = UUID.randomUUID();
        var reconnect = UUID.randomUUID();
        var test = UUID.randomUUID();
        var demo = UUID.randomUUID();
        var owner = AnalyticsObservation.EXCLUDED_ADMIN_ID;
        for (UUID account : List.of(first, reconnect, demo, owner, test)) {
            insertEvent("app_open", account, null, "session-" + account, at, "web",
                    account.equals(test) ? "{\"test\":true}" : "{}");
        }
        String demoCode = "review367";
        jdbcTemplate.update("update users set pairing_code = ? where id = ?", demoCode, demo);
        approval(first, at, "public", false);
        approval(first, at.plusHours(2), "chatgpt", true);
        approval(reconnect, at.minusDays(20), "public", true);
        approval(reconnect, at.plusHours(2), "chatgpt", true);
        approval(test, at, "public", true);
        approval(demo, at, "chatgpt", true);
        approval(owner, at, "chatgpt", true);
        approval(UUID.randomUUID(), at, "public", true);
        var result = new AdminLaunchAnalyticsQuery(jdbcTemplate, new AnalyticsObservation(jdbcTemplate, "", demoCode))
                .summarize(new AdminAnalyticsWindow(14, LocalDate.of(2026, 12, 26)));
        var ai = card(result, "ai").metrics();
        assertThat(ai.get("oauthAccounts").value()).isEqualTo(1L);
        assertThat(ai.get("oauthNewEmptyAccounts").value()).isNull();
        assertThat(ai.get("mcpReadAccounts").availability()).isEqualTo("not_collected");
        assertThat(ai.get("wishlistSavedAccounts").value()).isNull();
    }

    private void approval(UUID user, OffsetDateTime at, String connector, boolean exchanged) {
        jdbcTemplate.update("""
                insert into chatgpt_oauth_authorization_codes
                    (code, client_id, redirect_uri, code_challenge, scopes, user_id, device_id, created_at, expires_at, used_at)
                values (?, ?, 'https://example.invalid', 'synthetic-challenge', 'timeline.read', ?, ?, ?, ?, ?)
                """, UUID.randomUUID().toString(), connector, user, UUID.randomUUID(), at, at.plusHours(1),
                exchanged ? at.plusSeconds(1) : null);
    }

    private AdminLaunchAnalyticsDto.Card card(AdminLaunchAnalyticsDto result, String key) {
        return result.cards().stream().filter(card -> card.key().equals(key)).findFirst().orElseThrow();
    }

    private void web(String name, String session, OffsetDateTime at, String properties) {
        insertEvent(name, null, null, session, at, "web", "web", properties);
    }

    private OffsetDateTime kstDayStart() {
        return OffsetDateTime.of(2026, 7, 14, 0, 0, 0, 0, ZoneOffset.ofHours(9));
    }

    private void insertEvent(
            String eventName,
            UUID userId,
            UUID clientId,
            String sessionId,
            OffsetDateTime occurredAt,
            String platform,
            String properties
    ) {
        insertEvent(eventName, userId, clientId, sessionId, occurredAt, platform, "test", properties);
    }

    private void insertEvent(String eventName, UUID userId, UUID clientId, String sessionId, OffsetDateTime occurredAt,
                             String platform, String clientVersion, String properties) {
        if (userId != null) {
            jdbcTemplate.update("""
                    insert into users (id, pairing_code, created_at)
                    values (?, ?, ?)
                    on conflict (id) do nothing
                    """, userId, userId.toString().replace("-", "").substring(0, 16), occurredAt.minusDays(1));
        }
        jdbcTemplate.update("""
                insert into analytics_events (
                    event_id, user_id, client_id, session_id, event_name,
                    platform, client_version, properties, occurred_at, created_at
                ) values (?, ?, ?, ?, ?, ?, ?, cast(? as jsonb), ?, ?)
                """,
                UUID.randomUUID(), userId, clientId, sessionId, eventName,
                platform, clientVersion, properties, occurredAt, occurredAt
        );
    }
}
