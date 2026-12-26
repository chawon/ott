package com.watchlog.api.service;

import com.watchlog.api.dto.AdminLaunchAnalyticsDto;
import com.watchlog.api.dto.AdminCalendarAnalyticsDto;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Breakdown;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Card;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Metric;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.watchlog.api.service.AnalyticsMetricsQuery.EXCLUDED_ADMIN_ACTOR;
import static com.watchlog.api.service.AnalyticsMetricsQuery.EXCLUDED_ADMIN_ID;
import static com.watchlog.api.service.AnalyticsMetricsQuery.RESOLVED_EVENTS_CTE;

final class AdminLaunchAnalyticsQuery {
    private static final LocalDate CALENDAR_FROM = LocalDate.of(2026, 12, 22);
    private static final LocalDate TICKET_FROM = LocalDate.of(2026, 12, 15);
    private static final LocalDate HOME_FROM = LocalDate.of(2026, 12, 17);
    private static final LocalDate BOOK_FROM = LocalDate.of(2026, 12, 19);
    private static final LocalDate STORE_FROM = LocalDate.of(2026, 12, 20);
    private static final LocalDate AI_RETURN_FROM = LocalDate.of(2026, 12, 12);
    private static final LocalDate RECAP_FROM = LocalDate.of(2026, 12, 2);
    private static final OffsetDateTime RECAP_PUBLISHED_AT = OffsetDateTime.parse("2026-12-06T12:16:00+09:00");
    private static final String[] CALENDAR_METRICS = {"entryActors", "openActors", "monthChangeActors",
            "daySelectActors", "eligibleActors", "ineligibleActors", "unknownActors", "recallImpressionActors",
            "recallDetailActors"};

    private static final String OBSERVED = RESOLVED_EVENTS_CTE + AnalyticsObservation.EXCLUSIONS + """
            , observed as (
                select e.*, nullif(btrim(e.session_id), '') as session_key,
            """ + AnalyticsPlatform.CASE + """
                    as resolved_platform
                from base e
                where
            """ + AnalyticsObservation.FILTER + """
            )
            """;

    private static final String CALENDAR_EVENTS = """
            , calendar_events as (
                select actor_key, event_name, occurred_at, properties->>'evaluationId' as evaluation_id,
                    properties->>'policyVersion' as policy_version, properties->>'eligibility' as eligibility,
                    properties->>'complete' as complete
                from observed
                where actor_key is not null and resolved_platform in ('web', 'pwa_web', 'android_twa')
                    and event_name in ('calendar_entry_impression', 'calendar_open', 'calendar_month_change',
                        'calendar_day_select', 'recall_eligibility', 'recall_impression', 'recall_detail_open')
            )
            """;

    private final JdbcTemplate jdbc;

    AdminLaunchAnalyticsQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    AdminLaunchAnalyticsDto summarize(AdminAnalyticsWindow window, String reviewPairingCode) {
        var cards = List.of(calendar(new AdminAnalyticsWindow(28, window.end()), reviewPairingCode),
                ticket(window, reviewPairingCode), home(window, reviewPairingCode),
                firstBook(window, reviewPairingCode), store(window, reviewPairingCode),
                ai(window, reviewPairingCode), recap(window, reviewPairingCode));
        return new AdminLaunchAnalyticsDto(window.days(), window.end(), window.from(), window.to(), cards);
    }

    static List<Breakdown> nativeCalendar() {
        var metrics = new LinkedHashMap<String, Metric>();
        for (String key : CALENDAR_METRICS) {
            metrics.put(key, unavailable("native_collection_unconfirmed"));
        }
        return AnalyticsPlatform.NATIVE.stream()
                .map(platform -> new Breakdown(platform, Map.of("platform", platform), metrics)).toList();
    }

    private Card calendar(AdminAnalyticsWindow window, String review) {
        var coverage = new Coverage(window, CALENDAR_FROM);
        var row = query(coverage, review, CALENDAR_EVENTS + AnalyticsMetricsQuery.CALENDAR_ROLLUP);
        var metrics = new LinkedHashMap<String, Metric>();
        String[] columns = {"entry_actors", "open_actors", "month_actors", "day_actors", "eligible_actors",
                "ineligible_actors", "unknown_actors", "impression_actors", "detail_actors"};
        for (int index = 0; index < columns.length; index++) {
            metrics.put(CALENDAR_METRICS[index], coverage.metric(number(row, columns[index])));
        }
        return coverage.card("calendar", metrics, Map.of("platform", nativeCalendar()));
    }

    AdminCalendarAnalyticsDto calendarSummary(AdminAnalyticsWindow window, String review) {
        var row = query(new Coverage(window, window.start()), review, CALENDAR_EVENTS + AnalyticsMetricsQuery.CALENDAR_ROLLUP);
        return new AdminCalendarAnalyticsDto(window.from(), window.to(), number(row, "entry_actors"),
                number(row, "open_actors"), number(row, "month_actors"), number(row, "day_actors"),
                number(row, "eligible_actors"), number(row, "ineligible_actors"), number(row, "unknown_actors"),
                number(row, "impression_actors"), number(row, "detail_actors"));
    }

    private static final String TICKET_EVENTS = """
            , recipient_sessions as (
                select session_key, min(occurred_at) as opened_at
                from observed
                where event_name = 'story_ticket_open' and properties->>'viewerRole' = 'recipient'
                    and properties->>'landingPath' in ('/t/[ticket]', '/en/t/[ticket]') and session_key is not null
                group by session_key
            ), recipient_actions as (
                select event.* from observed event
                join recipient_sessions receipt using (session_key)
                where event.occurred_at >= receipt.opened_at and event.properties->>'viewerRole' = 'recipient'
                    and event.properties->>'landingPath' in ('/t/[ticket]', '/en/t/[ticket]')
                    and (event.event_name in ('story_ticket_watch_click', 'story_ticket_draft_open')
                        or (event.event_name in ('log_create', 'first_log_create')
                            and event.properties->>'entryPoint' = 'story_ticket'))
            )
            """;

    private Card ticket(AdminAnalyticsWindow window, String review) {
        var coverage = new Coverage(window, TICKET_FROM);
        var row = query(coverage, review, TICKET_EVENTS + """
                select
                    count(distinct actor_key) filter (where event_name = 'story_ticket_share_sheet_open') as shareSheetActors,
                    count(distinct session_key) filter (where event_name = 'story_ticket_share_sheet_open') as shareSheetSessions,
                    count(distinct actor_key) filter (where event_name = 'story_ticket_issue') as issueActors,
                    count(distinct actor_key) filter (where event_name = 'story_ticket_share') as shareActors,
                    count(distinct actor_key) filter (where event_name = 'story_ticket_copy') as copyActors,
                    (select count(*) from recipient_sessions) as recipientSessions,
                    (select count(distinct session_key) from recipient_actions
                        where event_name = 'story_ticket_watch_click') as watchSessions,
                    (select count(distinct session_key) from recipient_actions
                        where event_name = 'story_ticket_draft_open') as draftSessions,
                    (select count(distinct session_key) from recipient_actions where event_name = 'log_create') as saveSessions,
                    (select count(distinct session_key) from recipient_actions
                        where event_name = 'first_log_create') as firstSaveSessions,
                    (select count(distinct session_key) from recipient_actions
                        where event_name in ('story_ticket_watch_click', 'log_create')) as reachedSessions
                from observed where properties->>'viewerRole' = 'sender_self'
                """);
        var actions = breakdown(coverage, review, TICKET_EVENTS + """
                select properties->>'actionType' as "actionType", count(distinct session_key) as watchSessions
                from recipient_actions where event_name = 'story_ticket_watch_click'
                    and properties->>'actionType' in ('direct_detail', 'platform_search', 'info_fallback')
                group by properties->>'actionType'
                """, List.of("actionType"), "watchSessions");
        var metrics = counts(coverage, row, "shareSheetActors", "shareSheetSessions", "issueActors", "shareActors",
                "copyActors", "recipientSessions", "watchSessions", "draftSessions", "saveSessions",
                "firstSaveSessions", "reachedSessions");
        metrics.put("recipientReachRate", coverage.rate(number(row, "reachedSessions"), number(row, "recipientSessions")));
        return coverage.card("story_ticket", metrics, Map.of("actionType", actions));
    }

    private static final String HOME_EVENTS = """
            , start_ranks as (
                select event_id, row_number() over (partition by app_open_session_key
                """ + AnalyticsPlatform.SESSION_ORDER + """
                    ) as start_rank
                from observed where event_name = 'app_open' and app_open_session_key is not null
            ), home_events as (
                select observed.*, start_ranks.start_rank
                from observed left join start_ranks using (event_id)
                where resolved_platform in ('web', 'pwa_web', 'android_twa', 'android_native')
                    and event_name in ('app_open', 'activation_impression', 'first_log_create',
                        'together_open', 'home_wishlist_click')
            )
            """;
    private static final String HOME_COUNTS = """
            count(*) filter (where start_rank = 1) as appOpenSessions,
            count(distinct client_id) filter (where event_name = 'app_open') as activeClients,
            count(*) filter (where event_name = 'activation_impression') as activationImpressions,
            count(*) filter (where event_name = 'first_log_create') as firstSaveEvents,
            count(distinct actor_key) filter (where event_name = 'first_log_create') as firstSaveActors,
            count(*) filter (where event_name = 'together_open') as togetherEvents,
            count(*) filter (where event_name = 'home_wishlist_click') as wishlistClickEvents
            """;

    private Card home(AdminAnalyticsWindow window, String review) {
        var coverage = new Coverage(window, HOME_FROM);
        String[] keys = {"appOpenSessions", "activeClients", "activationImpressions", "firstSaveEvents",
                "firstSaveActors", "togetherEvents", "wishlistClickEvents"};
        var metrics = counts(coverage, query(coverage, review,
                HOME_EVENTS + "select " + HOME_COUNTS + " from home_events"), keys);
        if (coverage.hasDays()) {
            var start = coverage.from();
            var previous = start.minusDays(coverage.daysObserved());
            metrics.put("firstSaveDbAccounts", coverage.metric(firstSavedAccounts(start, window.to(), review)));
            metrics.put("previousFirstSaveDbAccounts", coverage.metric(firstSavedAccounts(previous, start, review)));
        } else {
            metrics.putAll(counts(coverage, Map.of(), "firstSaveDbAccounts", "previousFirstSaveDbAccounts"));
        }
        metrics.put("togetherRate", noDenominator());
        metrics.put("wishlistClickRate", noDenominator());
        var platform = breakdown(coverage, review,
                HOME_EVENTS + "select resolved_platform as platform, " + HOME_COUNTS
                        + " from home_events group by resolved_platform", List.of("platform"), keys);
        var together = breakdown(coverage, review, HOME_EVENTS + """
                select properties->>'source' as "source", properties->>'recordState' as "recordState",
                    count(*) as togetherEvents, count(distinct actor_key) as togetherActors
                from home_events where event_name = 'together_open'
                    and properties->>'source' in ('tab', 'home_preview', 'home_view_all')
                    and properties->>'recordState' in ('empty', 'has_records')
                group by 1, 2
                """, List.of("source", "recordState"), "togetherEvents", "togetherActors");
        var wishlist = breakdown(coverage, review, HOME_EVENTS + """
                select properties->>'titleType' as "titleType",
                    count(*) as wishlistClickEvents, count(distinct actor_key) as wishlistClickActors
                from home_events where event_name = 'home_wishlist_click'
                    and properties->>'titleType' in ('movie', 'series', 'book', 'tv')
                group by 1
                """, List.of("titleType"), "wishlistClickEvents", "wishlistClickActors");
        var groups = Map.of("platform", platform, "sourceRecordState", together, "titleType", wishlist);
        return coverage.card("home", metrics, groups);
    }

    private long firstSavedAccounts(OffsetDateTime from, OffsetDateTime to, String review) {
        return jdbc.queryForObject("""
                select count(distinct log.user_id)
                from watch_logs log
                join users account on account.id = log.user_id
                where log.created_at >= ? and log.created_at < ?
                    and account.id <> cast(? as uuid) and account.pairing_code is distinct from nullif(?, '')
                    and not exists (select 1 from analytics_events event
                        where event.user_id = log.user_id and event.occurred_at >= ? and event.occurred_at < ?
                            and event.event_name = 'first_log_create' and event.properties->>'test' = 'true')
                    and not exists (select 1 from watch_logs earlier
                        where earlier.user_id = log.user_id and earlier.created_at < ?)
                """, Long.class, from, to, EXCLUDED_ADMIN_ID, review, from, to, from);
    }

    private static final String BOOK_EVENTS = """
            , tabs as (
                select session_key, min(occurred_at) as opened_at from observed
                where resolved_platform in ('web', 'pwa_web') and session_key is not null
                    and ((event_name = 'activation_content_type_select' and properties->>'contentType' = 'book')
                        or (event_name = 'activation_impression' and properties->>'defaultContentType' = 'book'))
                group by session_key
            ), entry_points as (
                select event.session_key, event.properties->>'source' as source, min(event.occurred_at) as entered_at
                from observed event join tabs using (session_key)
                where event.occurred_at >= tabs.opened_at and event.resolved_platform in ('web', 'pwa_web')
                    and ((event.event_name = 'title_select' and event.properties->>'titleType' = 'book'
                        and event.properties->>'source' in ('activation_recent_book_discussion', 'activation_popular_book'))
                      or (event.event_name = 'activation_search_open' and event.properties->>'contentType' = 'book'
                        and event.properties->>'source' = 'search_result'))
                group by 1, 2
            ), saves as (
                select distinct on (event.session_key) event.session_key, entry_points.source
                from observed event join entry_points on event.session_key = entry_points.session_key
                    and event.properties->>'source' = entry_points.source
                where event.event_name = 'first_log_create' and event.properties->>'titleType' = 'book'
                    and event.resolved_platform in ('web', 'pwa_web')
                    and event.occurred_at >= entry_points.entered_at
                order by event.session_key, event.occurred_at, event.created_at, event.event_id
            )
            """;

    private Card firstBook(AdminAnalyticsWindow window, String review) {
        var coverage = new Coverage(window, BOOK_FROM);
        var row = query(coverage, review, BOOK_EVENTS + """
                select (select count(*) from tabs) as bookTabSessions,
                    count(*) filter (where source = 'activation_recent_book_discussion') as togetherRailSessions,
                    count(*) filter (where source = 'activation_popular_book') as popularRailSessions,
                    count(*) filter (where source = 'search_result') as searchSessions,
                    (select count(*) from saves) as firstBookSaveSessions
                from entry_points
                """);
        var entryPoints = breakdown(coverage, review, BOOK_EVENTS + """
                select entry_points.source as "entryPoint", count(*) as entrySessions,
                    count(saves.session_key) as firstBookSaveSessions
                from entry_points left join saves using (source, session_key)
                group by entry_points.source
                """, List.of("entryPoint"), "entrySessions", "firstBookSaveSessions");
        return coverage.card("first_book", counts(coverage, row, "bookTabSessions", "togetherRailSessions",
                "popularRailSessions", "searchSessions", "firstBookSaveSessions"), Map.of("entryPoint", entryPoints));
    }

    private static final String STORE_EVENTS = """
            , store_events as (
                select split_part(event_name, '_cta_', 1) as store, split_part(event_name, '_cta_', 2) as action,
                    session_key, properties->>'placement' as placement, lower(properties->>'osFamily') as os,
                    coalesce(properties->>'targetDevice', lower(properties->>'osFamily')) as device
                from observed
                where resolved_platform = 'web' and properties->>'installState' = 'browser'
                    and session_key is not null and properties->>'placement' in
                        ('about_platform_card', 'quicklog_saved', 'global_install_banner')
            ), matching_stores as (
                select * from store_events where action in ('impression', 'click') and
                    ((store = 'android_play' and os = 'android') or (store = 'windows_store' and os = 'windows')
                    or (store = 'ios_appstore' and os in ('ios', 'ipados'))
                    or (store = 'macos_appstore' and os = 'macos'))
            )
            """;
    private static final String STORE_COUNTS = """
            count(distinct (store, session_key)) filter (where action = 'impression') as impressionSessions,
            count(distinct (store, session_key)) filter (where action = 'click') as clickSessions
            """;

    private Card store(AdminAnalyticsWindow window, String review) {
        var coverage = new Coverage(window, STORE_FROM);
        String[] keys = {"impressionSessions", "clickSessions"};
        var row = query(coverage, review, STORE_EVENTS + "select " + STORE_COUNTS + " from matching_stores");
        var placement = breakdown(coverage, review, STORE_EVENTS + "select store, placement, " + STORE_COUNTS
                + " from matching_stores group by store, placement", List.of("store", "placement"), keys);
        var devices = breakdown(coverage, review, STORE_EVENTS + """
                select store, case when device in ('android', 'windows', 'ios', 'ipados', 'iphone', 'ipad', 'macos', 'mac')
                    then device else 'unknown' end as "targetDevice",
                """ + STORE_COUNTS + " from matching_stores group by 1, 2", List.of("store", "targetDevice"), keys);
        return coverage.card("store", counts(coverage, row, keys),
                Map.of("storePlacement", placement, "storeTargetDevice", devices));
    }

    private Card ai(AdminAnalyticsWindow window, String review) {
        var coverage = new Coverage(window, AI_RETURN_FROM);
        var prompt = new Coverage(window, AI_RETURN_FROM);
        var returns = query(coverage, review, """
                select count(distinct session_key) as returnSessions from observed
                where event_name = 'app_open' and properties->>'utmSource' = 'mcp_widget'
                    and properties->>'utmMedium' = 'ai_connector' and properties->>'utmCampaign' = 'ai_first_record'
                """);
        var copies = query(prompt, review, """
                select count(*) as promptCopies from observed where event_name = 'ai_prompt_copy'
                """);
        var metrics = counts(coverage, returns, "returnSessions");
        metrics.put("promptCopies", prompt.metric(number(copies, "promptCopies")));
        metrics.put("promptCopyRate", noDenominator());
        metrics.put("oauthAccounts", coverage.metric(firstOAuthApprovals(coverage, review)));
        for (String key : List.of("oauthExistingRecordAccounts", "oauthNewEmptyAccounts",
                "matureNewEmptyAccounts", "newEmptyFirstSaveWithin7DaysAccounts", "newEmptyFirstSaveWithin7DaysRate")) {
            metrics.put(key, unavailable("oauth_approval_cohort_not_collected"));
        }
        metrics.put("mcpReadAccounts", unavailable("mcp_read_activity_not_collected"));
        metrics.put("mcpReturnAfter7DaysAccounts", unavailable("mcp_read_activity_not_collected"));
        metrics.put("wishlistSavedAccounts", unavailable("ai_wishlist_write_not_enabled"));
        metrics.put("wishlistReturnSessions", unavailable("ai_wishlist_write_not_enabled"));
        var copyDetails = breakdown(prompt, review, """
                select properties->>'success' as success, properties->>'includeContext' as "includeContext",
                    count(*) as promptCopies from observed where event_name = 'ai_prompt_copy'
                    and properties->>'success' in ('true', 'false') and properties->>'includeContext' in ('true', 'false')
                group by 1, 2
                """, List.of("success", "includeContext"), "promptCopies");
        return coverage.card("ai", metrics, Map.of("promptContext", copyDetails));
    }

    private long firstOAuthApprovals(Coverage coverage, String review) {
        if (!coverage.hasDays()) return 0;
        // Persisted code issuance follows an approval. Device revocation removes refresh grants but keeps this row.
        return jdbc.queryForObject("""
                select count(*) from (
                    select approval.user_id
                    from chatgpt_oauth_authorization_codes approval join users account on account.id = approval.user_id
                    where approval.created_at < ?
                        and account.id <> cast(? as uuid) and account.pairing_code is distinct from nullif(?, '')
                        and not exists (select 1 from analytics_events event
                            where event.user_id = account.id and event.occurred_at < ?
                              and event.properties->>'test' = 'true')
                    group by approval.user_id
                    having min(approval.created_at) >= ?
                ) newly_approved
                """, Long.class, coverage.window().to(), EXCLUDED_ADMIN_ID, review, coverage.window().to(), coverage.from());
    }

    private Card recap(AdminAnalyticsWindow window, String review) {
        var coverage = new Coverage(window, RECAP_FROM);
        var row = query(coverage, review, """
                select count(distinct actor_key) filter (where event_name in
                        ('year_end_recap_impression', 'year_end_recap_notice_impression')) as impressionActors,
                    count(distinct actor_key) filter (where event_name = 'year_end_recap_card_generate') as generateActors,
                    count(distinct actor_key) filter (where event_name = 'year_end_recap_card_download') as downloadActors,
                    count(distinct actor_key) filter (where event_name = 'year_end_recap_card_web_share') as shareActors
                from observed where properties->>'recapKey' = '2026-YEAR'
                """);
        var campaign = new Coverage(window, RECAP_PUBLISHED_AT.toLocalDate());
        var phases = queryMany(coverage, review, """
                , ranked as (
                    select session_key, occurred_at, properties->>'utmCampaign' as campaign,
                        row_number() over (partition by session_key order by occurred_at, created_at, event_id) as position
                    from observed where event_name = 'app_open' and session_key is not null
                ), openings as (
                    select session_key, occurred_at, case when occurred_at >= cast(? as timestamptz)
                        then 'after_publication' else 'before_publication' end as "publicationPhase"
                    from ranked where position = 1 and left(lower(campaign), 11) = 'recap_2026_'
                )
                select "publicationPhase", count(*) as campaignSessions,
                    count(*) filter (where exists (select 1 from observed saved
                        where saved.session_key = openings.session_key and saved.occurred_at >= openings.occurred_at
                            and saved.event_name in ('first_log_create', 'year_end_recap_first_record')
                            and saved.properties->>'viewerRole' is distinct from 'sender_self')) as campaignFirstSaveSessions
                from openings group by 1
                """, RECAP_PUBLISHED_AT);
        var after = phases.stream().filter(phase -> "after_publication".equals(phase.get("publicationPhase")))
                .findFirst().orElse(Map.of());
        String[] campaignKeys = {"campaignSessions", "campaignFirstSaveSessions"};
        var metrics = counts(coverage, row, "impressionActors", "generateActors", "downloadActors", "shareActors");
        metrics.putAll(counts(campaign, after, campaignKeys));
        return coverage.card("year_end_recap", metrics, Map.of("publicationPhase", phases.stream()
                .map(phase -> breakdownRow(phase, coverage, List.of("publicationPhase"), campaignKeys)).toList()));
    }

    private Map<String, Object> query(Coverage coverage, String review, String sql) {
        var rows = queryMany(coverage, review, sql);
        return rows.isEmpty() ? Map.of() : rows.getFirst();
    }

    private List<Map<String, Object>> queryMany(Coverage coverage, String review, String sql, Object... extra) {
        if (!coverage.hasDays()) {
            return List.of();
        }
        var to = coverage.window().to();
        var parameters = new ArrayList<Object>(List.of(to, coverage.from(), to, EXCLUDED_ADMIN_ACTOR,
                EXCLUDED_ADMIN_ID, review, to));
        Collections.addAll(parameters, extra);
        return jdbc.queryForList(OBSERVED + sql, parameters.toArray());
    }

    private List<Breakdown> breakdown(Coverage coverage, String review, String sql,
                                      List<String> dimensions, String... names) {
        return queryMany(coverage, review, sql).stream()
                .map(row -> breakdownRow(row, coverage, dimensions, names))
                .sorted(Comparator.comparing(Breakdown::key)).toList();
    }

    private static Breakdown breakdownRow(Map<String, Object> row, Coverage coverage, List<String> dimensions,
                                          String... metrics) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String dimension : dimensions) {
            values.put(dimension, (String) row.get(dimension));
        }
        return new Breakdown(String.join("/", values.values()), values, counts(coverage, row, metrics));
    }

    private static Map<String, Metric> counts(Coverage coverage, Map<String, Object> row, String... keys) {
        Map<String, Metric> metrics = new LinkedHashMap<>();
        for (String key : keys) {
            metrics.put(key, coverage.metric(number(row, key)));
        }
        return metrics;
    }

    private static long number(Map<String, Object> row, String key) {
        return ((Number) row.getOrDefault(key, 0L)).longValue();
    }

    private static Metric unavailable(String reason) {
        return new Metric(null, "not_collected", null, reason, null, null);
    }

    private static Metric noDenominator() {
        return new Metric(null, "not_estimable", null, "missing_independent_denominator", null, null);
    }

    private record Coverage(AdminAnalyticsWindow window, LocalDate collectedFrom) {
        boolean hasDays() {
            return window.end().isAfter(collectedFrom);
        }

        OffsetDateTime from() {
            return hasDays() ? AdminAnalyticsWindow.midnight(window.start().isAfter(collectedFrom)
                    ? window.start() : collectedFrom) : null;
        }

        long daysObserved() {
            return java.time.temporal.ChronoUnit.DAYS.between(from().toLocalDate(), window.end());
        }

        String availability() {
            if (!hasDays()) return "not_collected";
            return window.start().isBefore(collectedFrom) ? "partial_window" : "measured";
        }

        String reasonCode() {
            return window.start().isBefore(collectedFrom) ? "before_collection_start" : null;
        }

        Metric metric(long value) {
            return new Metric(hasDays() ? value : null, availability(), collectedFrom, reasonCode(), null, null);
        }

        Metric rate(long numerator, long denominator) {
            if (!hasDays()) return metric(0);
            if (denominator == 0) {
                return new Metric(null, "not_estimable", collectedFrom, "empty_observed_denominator", numerator, denominator);
            }
            return new Metric((double) numerator / denominator, availability(), collectedFrom, reasonCode(),
                    numerator, denominator);
        }

        Card card(String key, Map<String, Metric> metrics, Map<String, List<Breakdown>> breakdowns) {
            return new Card(key, window.days(), from(), window.to(), availability(), collectedFrom, reasonCode(),
                    metrics, breakdowns);
        }
    }
}
