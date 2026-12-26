alter table analytics_events add column excluded_origin_event boolean not null default false;

create table analytics_excluded_watch_logs (
    watch_log_id uuid primary key references watch_logs(id) on delete cascade
);

create index idx_analytics_events_excluded_origin on analytics_events (event_id)
    include (client_id, session_id) where excluded_origin_event;
