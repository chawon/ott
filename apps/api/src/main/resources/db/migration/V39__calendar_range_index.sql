create index idx_watch_logs_calendar_live
    on watch_logs (user_id, watched_at desc, id desc) where deleted_at is null;
