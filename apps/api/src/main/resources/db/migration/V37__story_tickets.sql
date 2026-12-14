create table story_tickets (
    code varchar(43) primary key,
    owner_user_id uuid not null references users(id) on delete cascade,
    request_key uuid not null,
    source_log_id uuid not null,
    source_updated_at timestamptz not null,
    disclosure_flags smallint not null check (disclosure_flags between 0 and 31),
    issued_at timestamptz not null,
    closed_at timestamptz,
    snapshot jsonb,
    unique (owner_user_id, request_key),
    check ((closed_at is null) = (snapshot is not null))
);

create index idx_story_tickets_owner_issued
    on story_tickets (owner_user_id, issued_at desc, code desc);
