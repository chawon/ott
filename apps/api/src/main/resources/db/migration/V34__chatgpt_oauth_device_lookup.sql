create index idx_chatgpt_oauth_codes_device_user
    on chatgpt_oauth_authorization_codes (device_id, user_id);
