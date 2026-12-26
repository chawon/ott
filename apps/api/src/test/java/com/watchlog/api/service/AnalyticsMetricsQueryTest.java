package com.watchlog.api.service;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.OffsetDateTime;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class AnalyticsMetricsQueryTest {

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    private static JdbcTemplate jdbcTemplate;
    private static AnalyticsMetricsQuery metricsQuery;
    private static AcquisitionAnalyticsQuery acquisitionQuery;

    @BeforeAll
    static void setUpDatabase() {
        var dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(),
                POSTGRES.getPassword()
        );
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();
        jdbcTemplate = new JdbcTemplate(dataSource);
        metricsQuery = new AnalyticsMetricsQuery(jdbcTemplate);
        acquisitionQuery = new AcquisitionAnalyticsQuery(jdbcTemplate);
    }

    @BeforeEach
    void clearAnalyticsEvents() {
        jdbcTemplate.update("delete from analytics_events");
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
        UUID adminId = UUID.fromString(AnalyticsMetricsQuery.EXCLUDED_ADMIN_ID);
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
        UUID operator = UUID.fromString(AnalyticsMetricsQuery.EXCLUDED_ADMIN_ID);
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
        OffsetDateTime from = kstDayStart();
        UUID operator = UUID.fromString(AnalyticsMetricsQuery.EXCLUDED_ADMIN_ID);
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
        insertEvent("recall_eligibility", null, newlyLinkedClient, "web", from.plusHours(1), "web", eligible);
        insertEvent("recall_detail_open", null, newlyLinkedClient, "web", from.plusHours(2), "web", detail);
        var webBefore = metricsQuery.summarizeCalendar(from, from.plusDays(28));
        assertThat(webBefore.recallEligibleActors()).isEqualTo(1);
        assertThat(webBefore.recallDetailOpenActors()).isEqualTo(1);

        insertEvent("recall_eligibility", operator, newlyLinkedClient, "operator", from.plusHours(3), "android_native", eligible);
        insertEvent("app_open", operator, legacyOperatorClient, "operator", from.minusHours(1), "ios_native", "{}");
        insertEvent("recall_eligibility", null, newlyLinkedClient, "anonymous", from.plusHours(4), "macos_native", eligible);
        insertEvent("recall_detail_open", null, newlyLinkedClient, "anonymous", from.plusHours(5), "macos_native", detail);
        insertEvent("recall_eligibility", null, legacyOperatorClient, "anonymous", from.plusHours(4), "macos_native", eligible);
        insertEvent("recall_detail_open", null, legacyOperatorClient, "anonymous", from.plusHours(5), "macos_native", detail);
        insertEvent("recall_eligibility", other, legacyOperatorClient, "known", from.plusHours(6), "macos_native", eligible);
        insertEvent("recall_detail_open", other, legacyOperatorClient, "known", from.plusHours(7), "macos_native", detail);

        assertThat(metricsQuery.summarizeCalendar(from, from.plusDays(28))).isEqualTo(webBefore);
        assertThat(metricsQuery.summarizeCalendar(from, from.plusDays(28), "android_native").recallEligibleActors()).isZero();
        var mac = metricsQuery.summarizeCalendar(from, from.plusDays(28), "macos_native");
        assertThat(mac.recallEligibleActors()).isEqualTo(1);
        assertThat(mac.recallDetailOpenActors()).isEqualTo(1);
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
                ) values (?, ?, ?, ?, ?, ?, 'test', cast(? as jsonb), ?, ?)
                """,
                UUID.randomUUID(), userId, clientId, sessionId, eventName,
                platform, properties, occurredAt, occurredAt
        );
    }
}
