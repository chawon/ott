alter table feedback_threads add column open_wait_since timestamptz;

-- Preserve the start of the current OPEN interval for both existing and new API binaries.
create function set_feedback_open_wait_since() returns trigger language plpgsql as $$
begin
    if new.status <> 'OPEN' then
        new.open_wait_since := null;
    elsif tg_op = 'INSERT' then
        new.open_wait_since := new.created_at;
    elsif old.status <> 'OPEN' then
        new.open_wait_since := new.updated_at;
    else
        new.open_wait_since := old.open_wait_since;
    end if;
    return new;
end;
$$;

create trigger feedback_open_wait_since
    before insert or update of status on feedback_threads
    for each row execute function set_feedback_open_wait_since();
