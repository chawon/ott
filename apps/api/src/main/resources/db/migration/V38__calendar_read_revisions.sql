create sequence calendar_revision_stamp;

create table calendar_log_revisions (
    user_id uuid not null references users(id) on delete cascade,
    log_id uuid not null,
    change_xid xid8 not null,
    stamp bigint not null,
    primary key (user_id, log_id)
);
create index idx_calendar_log_revisions_recent on calendar_log_revisions(user_id, change_xid) include (stamp);

create table calendar_title_revisions (
    title_id uuid primary key,
    change_xid xid8 not null,
    stamp bigint not null
);
create index idx_calendar_title_revisions_recent on calendar_title_revisions(change_xid) include (stamp);

-- All record write paths take effect in the same transaction as the revision.
-- Ownership changes invalidate both accounts. Deleted and unowned rows are outside the read scope.
create function advance_calendar_log_revision() returns trigger language plpgsql as $$
declare
    previous_owner uuid;
    current_owner uuid;
    record_id uuid;
begin
    if tg_op = 'UPDATE' and new is not distinct from old then return null; end if;
    if tg_op <> 'INSERT' then
        previous_owner := case when old.deleted_at is null then old.user_id end;
    end if;
    if tg_op <> 'DELETE' then
        current_owner := case when new.deleted_at is null then new.user_id end;
        record_id := new.id;
    else
        record_id := old.id;
    end if;

    -- Different records of the same account can commit independently. Retain the stamp
    -- on removal so a page opened before a move or deletion is still invalidated.
    insert into calendar_log_revisions(user_id, log_id, change_xid, stamp)
    select id, record_id, pg_current_xact_id(), nextval('calendar_revision_stamp')
    from users where id in (previous_owner, current_owner)
    on conflict (user_id, log_id) do update set change_xid = excluded.change_xid, stamp = excluded.stamp;
    return null;
end;
$$;

create trigger logs_calendar_revision after insert or update or delete on watch_logs
    for each row execute function advance_calendar_log_revision();

-- A catalog correction can change which media filter contains a record without editing the log.
create function advance_calendar_title_revision() returns trigger language plpgsql as $$
begin
    insert into calendar_title_revisions(title_id, change_xid, stamp)
    values (new.id, pg_current_xact_id(), nextval('calendar_revision_stamp'))
    on conflict (title_id) do update set change_xid = excluded.change_xid, stamp = excluded.stamp;
    return null;
end;
$$;

create trigger titles_calendar_revision after update of type on titles
    for each row when (old.type is distinct from new.type) execute function advance_calendar_title_revision();
