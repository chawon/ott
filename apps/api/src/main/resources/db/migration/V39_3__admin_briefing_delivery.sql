create table admin_briefing_deliveries (
    report_type varchar(8) not null check (report_type in ('DAILY', 'WEEKLY')),
    report_date date not null,
    state varchar(24) not null check (state in ('PENDING', 'SENT', 'FAILED_BEFORE_SEND', 'DELIVERY_UNKNOWN')),
    attempt integer not null check (attempt > 0),
    updated_at timestamptz not null default clock_timestamp(),
    primary key (report_type, report_date)
);
