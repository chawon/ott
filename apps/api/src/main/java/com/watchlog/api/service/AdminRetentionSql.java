package com.watchlog.api.service;

final class AdminRetentionSql {
    private AdminRetentionSql() {}

    private static final String POPULATION = """
            , args as not materialized (
                select cast(? as timestamptz) as from_at, cast(? as timestamptz) as to_at,
                    cast(? as date) as first_month, cast(? as date) as anchor_month,
                    cast(? as date) as end_date, cast(? as text) as scope
            ), scopes as (
                select 'all' as scope union select scope from args
            ), months as (
                select m.start::date as month, least(p.to_at, (m.start + interval '1 month') at time zone 'Asia/Seoul') as cutoff
                from args p cross join generate_series(0, 6) n(month_index)
                cross join lateral (select p.first_month + make_interval(months => n.month_index) as start) m
                where m.start < p.end_date
            ), retained as materialized (
                select l.id, l.user_id, t.type as title_type, l.created_at, l.updated_at, l.status,
                    least(l.deleted_at, t.deleted_at) as removed_at,
                    (l.created_at at time zone 'Asia/Seoul')::date as create_day,
                    dates.local_month::date as create_month,
                    least(p.to_at, (dates.local_month + interval '1 month') at time zone 'Asia/Seoul') as create_cutoff
                from eligible_watch_logs l
                join users u on u.id = l.user_id
                join titles t on t.id = l.title_id
                cross join args p
                cross join lateral (select date_trunc('month', l.created_at at time zone 'Asia/Seoul') as local_month) dates
                where l.created_at < p.to_at and t.type in ('movie', 'series', 'book')
            ), alive_at_end as materialized (
                select r.* from retained r cross join args p where r.removed_at is null or r.removed_at >= p.to_at
            )
            """;

    private static final String HISTORY = """
            , ordered_history as materialized (
                select h.log_id, r.user_id, r.title_type, r.removed_at, h.recorded_at, h.status,
                    row_number() over snapshots as number,
                    lead(h.recorded_at) over snapshots is null as latest,
                    (h.status, h.season_number, h.episode_number, h.rating, h.note) is distinct from
                    (lag(h.status) over snapshots, lag(h.season_number) over snapshots,
                        lag(h.episode_number) over snapshots, lag(h.rating) over snapshots,
                        lag(h.note) over snapshots) as changed
                from retained r join watch_log_history h on h.log_id = r.id
                cross join args p
                where h.recorded_at >= r.created_at and h.recorded_at < p.to_at
                    and (r.removed_at is null or r.removed_at >= least(p.from_at,
                            p.first_month::timestamp at time zone 'Asia/Seoul'))
                window snapshots as (partition by h.log_id order by h.recorded_at, h.id)
            ), history_facts as materialized (
                select log_id, max(status) filter (where number = 1) as initial_status,
                    max(recorded_at) filter (where number = 1) as first_snapshot_at,
                    max(status) filter (where latest) as last_status,
                    min(recorded_at) filter (where number > 1 and status = 'DONE') as first_done_at
                from ordered_history group by log_id
            )
            """;

    private static final String HOLDINGS_AND_BATCHES = """
            , scoped_holdings as (
                select r.* from alive_at_end r cross join args p where p.scope = 'all' or r.title_type = p.scope
            ), holder_counts as materialized (
                select user_id, count(*) as records from scoped_holdings group by user_id
            ), holding_summary as (
                select count(*) as users, coalesce(sum(records), 0) as records,
                    count(*) filter (where records >= 5) as settled,
                    percentile_cont(0.5) within group (order by records) as median
                from holder_counts
            ), depth_rows as (
                select case when records = 1 then '1' when records <= 4 then '2_4' when records <= 9 then '5_9'
                    when records <= 29 then '10_29' else '30_plus' end as key, count(*) as users
                from holder_counts group by 1
            ), state_rows as (
                -- A late snapshot prevents the legacy current-state fallback, even if updated_at precedes the cutoff.
                select case when h.log_id is not null then h.last_status
                    when r.updated_at < p.to_at and not exists (
                        select 1 from watch_log_history any_history where any_history.log_id = r.id
                    ) then r.status end as status, count(*) as records
                from scoped_holdings r cross join args p left join history_facts h on h.log_id = r.id
                group by 1
            ), registrations as (
                select d.user_id, count(*) filter (where d.os is distinct from 'AI') as ordinary,
                    bool_or(d.os = 'AI') as ai
                from user_devices d join holder_counts u on u.user_id = d.user_id group by d.user_id
            ), approvals as (
                select distinct c.user_id from chatgpt_oauth_authorization_codes c
                join holder_counts u on u.user_id = c.user_id cross join args p
                where c.created_at < p.to_at
            ), connection_summary as (
                select count(*) filter (where d.ordinary >= 2) as multi_device,
                    count(*) filter (where d.ai) as current_ai, count(c.user_id) as approved_ai
                from holder_counts u left join registrations d using (user_id) left join approvals c using (user_id)
            ), creation_days as materialized (
                select s.scope, r.user_id, r.create_day, count(*) as records,
                    case
                        when bool_or(h.initial_status = 'DONE' and h.first_snapshot_at < r.create_cutoff) then 'done'
                        when count(*) filter (where h.first_snapshot_at < r.create_cutoff) <> count(*) then 'unknown'
                        when bool_and(h.initial_status = 'WISHLIST') then 'wishlist'
                        when bool_or(h.initial_status = 'IN_PROGRESS') then 'progress'
                        else 'unknown'
                    end as batch_type
                from retained r join scopes s on s.scope = 'all' or s.scope = r.title_type
                left join history_facts h on h.log_id = r.id
                where r.removed_at is null or r.removed_at >= r.create_cutoff
                group by s.scope, r.user_id, r.create_day
            ), first_days as materialized (
                select distinct on (scope, user_id) scope, user_id, create_day as first_day,
                    date_trunc('month', create_day::timestamp)::date as first_month, records, batch_type
                from creation_days order by scope, user_id, create_day
            ), first_day_summary as (
                select count(*) as users, count(*) filter (where records = 1) as single,
                    count(*) filter (where records between 2 and 4) as batch_2_4,
                    count(*) filter (where records >= 5) as batch_5_plus,
                    count(*) filter (where records >= 2 and batch_type = 'done') as done,
                    count(*) filter (where records >= 2 and batch_type = 'wishlist') as wishlist,
                    count(*) filter (where records >= 2 and batch_type = 'progress') as progress,
                    count(*) filter (where records >= 2 and batch_type = 'unknown') as unknown
                from first_days f join args p on p.scope = f.scope
                where f.first_day >= (p.from_at at time zone 'Asia/Seoul')::date
            ), period_summary as (
                select count(distinct user_id) as users, coalesce(sum(records), 0) as records,
                    count(distinct user_id) filter (where records >= 3) as users_3_plus,
                    count(distinct user_id) filter (where records >= 5) as users_5_plus,
                    coalesce(sum(records) filter (where records >= 3), 0) as records_3_plus
                from creation_days r join args p on p.scope = r.scope
                where r.create_day >= (p.from_at at time zone 'Asia/Seoul')::date
            )
            """;

    private static final String ACTIVITY_AND_COHORTS = """
            , activity_rows as (
                select r.user_id, r.title_type, m.month, 'create' as action
                from retained r join months m on m.month = r.create_month
                where r.removed_at is null or r.removed_at >= m.cutoff
                union all
                select h.user_id, h.title_type, m.month, 'progress'
                from ordered_history h
                join months m on m.month = date_trunc('month', h.recorded_at at time zone 'Asia/Seoul')::date
                where h.number > 1 and h.changed and (h.removed_at is null or h.removed_at >= m.cutoff)
                union all
                select r.user_id, r.title_type, m.month, 'completion'
                from history_facts h join retained r on r.id = h.log_id
                join months m on m.month = date_trunc('month', h.first_done_at at time zone 'Asia/Seoul')::date
                where h.initial_status in ('IN_PROGRESS', 'WISHLIST')
                    and (r.removed_at is null or r.removed_at >= m.cutoff)
            ), monthly_users as materialized (
                select s.scope, a.month, a.user_id, bool_or(a.action = 'create') as created,
                    bool_or(a.action = 'progress') as progressed, bool_or(a.action = 'completion') as completed
                from activity_rows a join scopes s on s.scope = 'all' or s.scope = a.title_type
                group by s.scope, a.month, a.user_id
            ), active_months_by_account as (
                select scope, user_id, array_agg(month) as months from monthly_users group by scope, user_id
            ), account_months as materialized (
                select f.*, coalesce(a.months, array[]::date[]) as active_months
                from first_days f left join active_months_by_account a using (scope, user_id)
            ), monthly_counts as (
                select m.month, count(*) filter (where m.created) as create_users,
                    count(*) filter (where not m.created and m.progressed) as progress_only_users,
                    count(*) filter (where m.completed) as completion_users
                from monthly_users m join args p on p.scope = m.scope group by m.month
            ), first_month_counts as (
                select f.first_month as month, count(*) as first_users
                from first_days f join args p on p.scope = f.scope group by f.first_month
            ), monthly_totals as (
                select m.*, coalesce(f.first_users, 0) as first_users,
                    m.create_users + m.progress_only_users - coalesce(f.first_users, 0) as returning_users
                from monthly_counts m left join first_month_counts f using (month)
            ), steady_accounts as (
                select m.user_id, count(*) as months, bool_or(m.month = p.anchor_month) as last_month,
                    bool_or(m.month = p.anchor_month - interval '1 month') as previous_month
                from monthly_users m join args p on p.scope = m.scope
                where m.month between p.anchor_month - interval '2 months' and p.anchor_month
                group by m.user_id
            ), steady_summary as (
                select count(*) filter (where last_month and previous_month) as consecutive_2,
                    count(*) filter (where months = 3) as consecutive_3,
                    count(*) filter (where months >= 2) as two_of_three
                from steady_accounts
            ), selected_cohorts as (
                select a.first_month as month, count(*) as m0,
                    count(*) filter (where (a.first_month + interval '1 month')::date = any(a.active_months)) as m1,
                    count(*) filter (where (a.first_month + interval '2 months')::date = any(a.active_months)) as m2,
                    count(*) filter (where (a.first_month + interval '3 months')::date = any(a.active_months)) as m3
                from account_months a join args p on p.scope = a.scope
                where a.first_month between p.first_month and p.anchor_month
                group by a.first_month
            ), bundles_m1 as (
                select case when a.records = 1 then 'single' when a.records < 5 then 'batch_2_4'
                    else 'batch_5_plus' end as key,
                    count(*) as denominator,
                    count(*) filter (where (a.first_month + interval '1 month')::date = any(a.active_months)) as numerator
                from account_months a join args p on p.scope = a.scope
                where a.first_month >= p.first_month and a.first_month < p.anchor_month
                group by 1
            )
            """;

    private static final String COMPARISONS = """
            , completion_rows as (
                select r.title_type, coalesce(h.initial_status, 'unknown') as start_status,
                    count(*) as records, count(h.first_done_at) as completed,
                    percentile_cont(0.5) within group (
                        order by greatest(0, (h.first_done_at at time zone 'Asia/Seoul')::date - r.create_day)
                    ) filter (where h.first_done_at is not null) as median
                from alive_at_end r left join history_facts h on h.log_id = r.id
                where h.initial_status is null or h.initial_status in ('IN_PROGRESS', 'WISHLIST')
                group by 1, 2
            ), alive_mix as materialized (
                select r.user_id, count(*) as records, bit_or(
                    case r.title_type when 'movie' then 1 when 'series' then 2 when 'book' then 4 end
                ) as genres
                from alive_at_end r group by r.user_id
            ), current_mix as (
                select case when genres >= 5 then 7 else genres end as genres, count(*) as users,
                    percentile_cont(0.5) within group (order by records) as median,
                    avg(records) as average
                from alive_mix group by 1
            ), comparison_accounts as (
                -- Each account's genre group is evaluated at the earlier cutoff, before its return is measured.
                select 'prior' as comparison, a.user_id, (p.anchor_month::timestamp at time zone 'Asia/Seoul') as cutoff,
                    p.anchor_month = any(a.active_months) as stayed
                from account_months a cross join args p
                where a.scope = 'all' and (p.anchor_month - interval '1 month')::date = any(a.active_months)
                union all
                select 'm1', a.user_id, ((a.first_month + interval '1 month') at time zone 'Asia/Seoul'),
                    (a.first_month + interval '1 month')::date = any(a.active_months)
                from account_months a cross join args p
                where a.scope = 'all' and a.first_month >= p.first_month and a.first_month < p.anchor_month
            ), cohort_mix as (
                select c.comparison, c.user_id, c.stayed, bit_or(
                    case r.title_type when 'movie' then 1 when 'series' then 2 when 'book' then 4 end
                ) as genres
                from comparison_accounts c
                join retained r on r.user_id = c.user_id and r.created_at < c.cutoff
                    and (r.removed_at is null or r.removed_at >= c.cutoff)
                group by c.comparison, c.user_id, c.stayed
            ), retention_mix as (
                select comparison, case when genres >= 5 then 7 else genres end as genres,
                    count(*) as denominator, count(*) filter (where stayed) as numerator
                from cohort_mix group by 1, 2
            ), earliest_current_title as (
                select distinct on (r.user_id) r.user_id, r.title_type
                from alive_at_end r order by r.user_id, r.created_at, r.id
            ), entry_rows as (
                select e.title_type, count(*) as users, count(*) filter (where a.genres not in (1, 2, 4)) as expanded
                from earliest_current_title e join alive_mix a using (user_id) group by e.title_type
            )
            """;

    private static final String RESULT = """
            select jsonb_build_object(
                'holdings', (select to_jsonb(r) from holding_summary r),
                'depth', (select jsonb_agg(r) from depth_rows r),
                'states', (select jsonb_agg(r) from state_rows r),
                'connection', (select to_jsonb(r) from connection_summary r),
                'firstDay', (select to_jsonb(r) from first_day_summary r),
                'period', (select to_jsonb(r) from period_summary r),
                'months', (select jsonb_agg(r) from monthly_totals r),
                'steady', (select to_jsonb(r) from steady_summary r),
                'cohorts', (select jsonb_agg(r) from selected_cohorts r),
                'bundlesM1', (select jsonb_agg(r) from bundles_m1 r),
                'completion', (select jsonb_agg(r) from completion_rows r),
                'currentMix', (select jsonb_agg(r) from current_mix r),
                'retentionMix', (select jsonb_agg(r) from retention_mix r),
                'entry', (select jsonb_agg(r) from entry_rows r)
            )::text
            """;

    private static final String ACTIVITY = AnalyticsObservation.EXCLUDED_ACCOUNTS + AnalyticsObservation.ELIGIBLE_WATCH_LOGS
            + POPULATION + HISTORY + HOLDINGS_AND_BATCHES + ACTIVITY_AND_COHORTS;

    static final String REPORT = ACTIVITY + COMPARISONS + RESULT;
    static final String CONSECUTIVE_TWO_MONTHS = ACTIVITY + "select consecutive_2 from steady_summary";
}
