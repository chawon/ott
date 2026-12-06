-- Only load into the isolated verification database.
insert into users (id, pairing_code)
values ('9348e2d0-18f1-4cd8-854e-4e41ec0c0003', 'RTQA24AB');

insert into titles (id, type, name)
values ('9348e2d0-18f1-4cd8-854e-4e41ec0c0002', 'movie', 'Synthetic unowned record');

insert into watch_logs (id, title_id, status, watched_at, updated_at)
values ('9348e2d0-18f1-4cd8-854e-4e41ec0c0001', '9348e2d0-18f1-4cd8-854e-4e41ec0c0002', 'DONE', now(), now());
