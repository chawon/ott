create table calendar_log_revisions (
    user_id uuid primary key references users(id) on delete cascade,
    revision bigint not null
);

create table calendar_title_revision (
    id integer primary key check (id = 1),
    revision bigint not null
);
insert into calendar_title_revision values (1, 0);

-- All record write paths take effect in the same transaction as the revision.
-- Ownership changes invalidate both accounts. Deleted and unowned rows are outside the read scope.
create function advance_calendar_log_revision() returns trigger language plpgsql as $$
declare
    previous_owner uuid;
    current_owner uuid;
begin
    if tg_op = 'UPDATE' and new is not distinct from old then return null; end if;
    if tg_op <> 'INSERT' then
        previous_owner := case when old.deleted_at is null then old.user_id end;
    end if;
    if tg_op <> 'DELETE' then
        current_owner := case when new.deleted_at is null then new.user_id end;
    end if;

    insert into calendar_log_revisions(user_id, revision)
    select id, 1 from users where id in (previous_owner, current_owner) order by id
    on conflict (user_id) do update set revision = calendar_log_revisions.revision + 1;
    return null;
end;
$$;

create trigger logs_calendar_revision after insert or update or delete on watch_logs
    for each row execute function advance_calendar_log_revision();

-- A catalog correction can change which media filter contains a record without editing the log.
create function advance_calendar_title_revision() returns trigger language plpgsql as $$
begin
    update calendar_title_revision set revision = revision + 1 where id = 1;
    return null;
end;
$$;

create trigger titles_calendar_revision after update of type on titles
    for each row when (old.type is distinct from new.type) execute function advance_calendar_title_revision();
