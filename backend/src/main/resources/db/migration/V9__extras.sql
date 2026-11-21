-- SchoolHub, Stufe 8: Hausübungen, Umfragen, iCal

create table homework (
    id            bigserial primary key,
    user_id       bigint       not null references app_user (id) on delete cascade,
    title         varchar(200) not null,
    subject_code  varchar(40),
    due_date      date,
    notes         varchar(1000),
    done_at       timestamptz,
    created_at    timestamptz  not null default now()
);
create index ix_homework_user on homework (user_id, done_at, due_date);

create table chat_poll (
    message_id  bigint       primary key references chat_message (id) on delete cascade,
    question    varchar(300) not null,
    multiple    boolean      not null default false,
    anonymous   boolean      not null default false,
    closed      boolean      not null default false
);

create table chat_poll_option (
    id          bigserial primary key,
    message_id  bigint       not null references chat_poll (message_id) on delete cascade,
    text        varchar(120) not null,
    position    integer      not null
);

create table chat_poll_vote (
    option_id  bigint not null references chat_poll_option (id) on delete cascade,
    user_id    bigint not null references app_user (id) on delete cascade,
    primary key (option_id, user_id)
);

-- Geheimer Link für das Kalender-Abo (iCal)
alter table user_settings add column ical_token varchar(64) unique;
