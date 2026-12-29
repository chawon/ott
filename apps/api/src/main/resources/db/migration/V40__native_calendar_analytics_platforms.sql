-- The previous check already covers every stored row. Defer validation to a
-- separate migration so the exclusive DDL lock does not cover a table scan.
alter table analytics_events
    drop constraint analytics_events_platform_check,
    add constraint analytics_events_platform_check
        check (platform in ('web', 'pwa', 'twa', 'android_native', 'ios_native', 'macos_native', 'windows_native'))
        not valid;
