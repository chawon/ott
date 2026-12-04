alter table chatgpt_oauth_authorization_codes
    add column context_allowed boolean not null default false;
