alter table feedback_threads
    add column closed_at timestamptz,
    add column client_thread_id uuid,
    add column client_platform varchar(32),
    add column app_version varchar(64),
    add column os_family varchar(32),
    add column locale varchar(16);

alter table feedback_messages add column client_message_id uuid;

create unique index idx_feedback_threads_client_key
    on feedback_threads (user_id, client_thread_id) where client_thread_id is not null;
create unique index idx_feedback_messages_client_key
    on feedback_messages (thread_id, client_message_id) where client_message_id is not null;
create index idx_feedback_threads_updated_id on feedback_threads (updated_at desc, id desc);
