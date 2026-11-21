-- SchoolHub, Stufe 3: Chats (Klassen-Gruppenchat und Einzelchats)

create table chat (
    id               bigserial primary key,
    type             varchar(8)  not null,                 -- GROUP | DIRECT
    classroom_id     bigint      unique references classroom (id) on delete cascade,  -- nur GROUP
    direct_key       varchar(41) unique,                   -- nur DIRECT: "<kleinere id>:<größere id>"
    created_at       timestamptz not null default now(),
    last_message_at  timestamptz,
    constraint ck_chat_type check (
        (type = 'GROUP' and classroom_id is not null and direct_key is null) or
        (type = 'DIRECT' and classroom_id is null and direct_key is not null))
);

-- Teilnehmende von Einzelchats. Gruppenchats leiten ihre Mitglieder aus dem Klassenraum ab.
create table chat_participant (
    chat_id  bigint not null references chat (id) on delete cascade,
    user_id  bigint not null references app_user (id) on delete cascade,
    primary key (chat_id, user_id)
);
create index ix_participant_user on chat_participant (user_id);

-- Bis zu welcher Nachricht jemand gelesen hat
create table chat_read (
    chat_id       bigint      not null references chat (id) on delete cascade,
    user_id       bigint      not null references app_user (id) on delete cascade,
    last_read_id  bigint      not null default 0,
    updated_at    timestamptz not null default now(),
    primary key (chat_id, user_id)
);

create table chat_message (
    id          bigserial primary key,
    chat_id     bigint      not null references chat (id) on delete cascade,
    sender_id   bigint      not null references app_user (id),
    body        text,
    created_at  timestamptz not null default now(),
    deleted_at  timestamptz
);
create index ix_message_chat on chat_message (chat_id, id desc);

create table chat_attachment (
    id             bigserial primary key,
    message_id     bigint       not null references chat_message (id) on delete cascade,
    chat_id        bigint       not null references chat (id) on delete cascade,
    original_name  varchar(255) not null,
    content_type   varchar(120) not null,
    size_bytes     bigint       not null,
    storage_key    varchar(80)  not null unique,
    created_at     timestamptz  not null default now()
);
create index ix_chat_attachment_message on chat_attachment (message_id);
