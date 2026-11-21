-- SchoolHub, Stufe 7: Web-Push

create table push_subscription (
    id               bigserial primary key,
    user_id          bigint       not null references app_user (id) on delete cascade,
    endpoint         text         not null unique,
    p256dh           varchar(120) not null,
    auth             varchar(40)  not null,
    user_agent       varchar(200),
    created_at       timestamptz  not null default now(),
    last_success_at  timestamptz,
    failure_count    integer      not null default 0
);
create index ix_push_user on push_subscription (user_id);

-- Welche Erinnerung wurde schon geschickt (verhindert doppelte Nachrichten)
create table push_log (
    user_id     bigint       not null references app_user (id) on delete cascade,
    dedupe_key  varchar(200) not null,
    sent_at     timestamptz  not null default now(),
    primary key (user_id, dedupe_key)
);

alter table user_settings
    add column push_exams     boolean not null default true,
    add column push_excuses   boolean not null default true,
    add column push_moodle    boolean not null default true,
    add column push_timetable boolean not null default true,
    add column push_chat      boolean not null default true,
    add column push_hour      integer not null default 17;
