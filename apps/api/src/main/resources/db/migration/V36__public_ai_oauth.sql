create table public_ai_refresh_tokens (
    token_hash varchar(64) primary key,
    user_id uuid not null references users(id) on delete cascade,
    device_id uuid not null references user_devices(id) on delete cascade,
    client_id text not null,
    scope text not null,
    context_allowed boolean not null,
    expires_at timestamptz not null
);

create index idx_public_ai_refresh_tokens_device on public_ai_refresh_tokens (device_id);

create table public_ai_onboardings (
    key_hash varchar(64) primary key,
    request_hash varchar(64) not null,
    user_id uuid not null references users(id) on delete cascade,
    device_id uuid not null
);
