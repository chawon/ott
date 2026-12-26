package com.watchlog.api.service;

final class AnalyticsObservation {
    private AnalyticsObservation() {}

    static final String EXCLUSIONS = """
            , excluded_accounts as (
                select cast(? as uuid) as id
                union select id from users where pairing_code = nullif(?, '')
            ), excluded_links as (
                select event.client_id, nullif(btrim(event.session_id), '') as session_id
                from analytics_events event join excluded_accounts account on account.id = event.user_id
                where event.occurred_at < ?
            ), excluded_clients as (
                select distinct client_id from excluded_links where client_id is not null
            ), excluded_sessions as (
                select distinct session_id from excluded_links where session_id is not null
            )
            """;

    // Never infer that a different explicit account belongs to an operator using the same browser.
    static final String FILTER = """
            e.properties->>'test' is distinct from 'true'
            and not exists (select 1 from excluded_accounts account where e.actor_key = 'u:' || account.id::text)
            and (e.user_id is not null
                or (not exists (select 1 from excluded_clients client where client.client_id = e.client_id)
                    and not exists (select 1 from excluded_sessions session
                        where session.session_id = nullif(btrim(e.session_id), ''))))
            """;
}
