package com.watchlog.api.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Component
public class AnalyticsObservation {
    static final UUID EXCLUDED_ADMIN_ID = UUID.fromString("2777a431-5ccb-4761-9c8a-2b17a34ff566");
    private static final Pattern CODE_SEPARATOR = Pattern.compile("[,\\s]+", Pattern.UNICODE_CHARACTER_CLASS);

    static final String EXCLUDED_ACCOUNTS = """
            with excluded_accounts as (
                select cast(? as uuid) as id
                union select id from users where pairing_code = any(cast(? as text[]))
            )
            """;

    // All retained evidence participates. The event range belongs to the caller's query.
    static final String EVENT_EXCLUSIONS = EXCLUDED_ACCOUNTS + excludedEventLinks("analytics_events");

    static String excludedEventLinks(String evidenceRelation) {
        return """
                , excluded_links as (
                    select e.client_id, nullif(btrim(e.session_id), '') as session_id
                    from %1$s e join excluded_accounts account on account.id = e.user_id
                    union all
                    select e.client_id, nullif(btrim(e.session_id), '')
                    from %1$s e where e.excluded_origin_event
                ), excluded_clients as (
                    select distinct client_id from excluded_links where client_id is not null
                ), excluded_sessions as (
                    select distinct session_id from excluded_links where session_id is not null
                )
                """.formatted(evidenceRelation);
    }

    // An explicitly identified different account takes precedence over a shared client or session.
    static final String EVENT_FILTER = """
            not e.excluded_origin_event and e.properties->>'test' is distinct from 'true'
            and not exists (select 1 from excluded_accounts account where account.id = e.user_id)
            and (e.user_id is not null
                or (not exists (select 1 from excluded_clients client where client.client_id = e.client_id)
                    and not exists (select 1 from excluded_sessions session
                        where session.session_id = nullif(btrim(e.session_id), ''))))
            """;

    static final String ELIGIBLE_WATCH_LOGS = """
            , eligible_watch_logs as not materialized (
                select log.* from watch_logs log
                where not exists (select 1 from excluded_accounts account where account.id = log.user_id)
                    and not exists (select 1 from analytics_excluded_watch_logs origin where origin.watch_log_id = log.id)
            )
            """;

    private final JdbcTemplate jdbc;
    private final List<String> pairingCodes;

    public AnalyticsObservation(JdbcTemplate jdbc,
                                @Value("${analytics.excluded-pairing-codes:}") String configuredCodes,
                                @Value("${chatgpt.review-pairing-code:}") String reviewCode) {
        this.jdbc = jdbc;
        this.pairingCodes = Stream.concat(CODE_SEPARATOR.splitAsStream(configuredCodes), Stream.of(reviewCode))
                .map(String::strip).filter(code -> !code.isEmpty()).distinct().toList();
    }

    Object[] parameters(Object... queryParameters) {
        Object[] args = new Object[queryParameters.length + 2];
        args[0] = EXCLUDED_ADMIN_ID;
        args[1] = new SqlArrayValue("text", pairingCodes.toArray());
        System.arraycopy(queryParameters, 0, args, 2, queryParameters.length);
        return args;
    }

    long countCreatedLogs(OffsetDateTime from, OffsetDateTime to) {
        return jdbc.queryForObject(EXCLUDED_ACCOUNTS + ELIGIBLE_WATCH_LOGS + """
                select count(*) from eligible_watch_logs where created_at >= ? and created_at < ?
                """, Long.class, parameters(from, to));
    }

    MergeOrigin beginMerge(UUID source, UUID target) {
        // The ingest lookup takes a key-share lock on this row before saving a named event.
        jdbc.queryForList("select 1 from users where id = ? for update", Integer.class, source);
        Set<UUID> excluded = Set.copyOf(jdbc.query(EXCLUDED_ACCOUNTS + """
                select id from excluded_accounts where id in (?, ?)
                """, (row, index) -> row.getObject("id", UUID.class), parameters(source, target)));
        if (excluded.contains(target)) {
            return MergeOrigin.EXCLUDED_TARGET;
        }
        return excluded.contains(source) ? MergeOrigin.EXCLUDED_SOURCE : MergeOrigin.GENERAL;
    }

    void recordMerge(MergeOrigin origin, UUID source, UUID target, List<UUID> movedLogs) {
        if (origin == MergeOrigin.EXCLUDED_TARGET) {
            jdbc.update("update analytics_events set user_id = ? where user_id = ?", target, source);
        } else if (origin == MergeOrigin.EXCLUDED_SOURCE) {
            jdbc.update("update analytics_events set excluded_origin_event = true where user_id = ?", source);
            if (!movedLogs.isEmpty()) {
                jdbc.update("""
                        insert into analytics_excluded_watch_logs (watch_log_id)
                        select unnest(cast(? as uuid[]))
                        on conflict (watch_log_id) do nothing
                        """, new SqlArrayValue("uuid", movedLogs.toArray()));
            }
        }
    }

    enum MergeOrigin { GENERAL, EXCLUDED_TARGET, EXCLUDED_SOURCE }
}
