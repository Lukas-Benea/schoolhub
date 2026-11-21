-- SchoolHub, Stufe 2: Klassenräume, Ankündigungen, Dateien

create table classroom (
    id               bigserial primary key,
    school           varchar(120) not null,
    name             varchar(40)  not null,              -- z. B. 4BHITM
    long_name        varchar(200),
    untis_klasse_id  integer,
    created_at       timestamptz  not null default now(),
    constraint uq_classroom unique (school, name)
);

create table classroom_member (
    classroom_id  bigint      not null references classroom (id) on delete cascade,
    user_id       bigint      not null references app_user (id) on delete cascade,
    role          varchar(16) not null,                  -- TEACHER | CLASS_REP | STUDENT
    is_head       boolean     not null default false,    -- Klassenvorstand
    joined_at     timestamptz not null default now(),
    last_seen_at  timestamptz,
    primary key (classroom_id, user_id)
);
create index ix_member_user on classroom_member (user_id);

create table announcement (
    id            bigserial primary key,
    classroom_id  bigint      not null references classroom (id) on delete cascade,
    author_id     bigint      not null references app_user (id),
    body          text        not null,
    pinned        boolean     not null default false,
    created_at    timestamptz not null default now(),
    edited_at     timestamptz
);
create index ix_announcement_classroom on announcement (classroom_id, created_at desc);

create table announcement_comment (
    id               bigserial primary key,
    announcement_id  bigint      not null references announcement (id) on delete cascade,
    author_id        bigint      not null references app_user (id),
    body             text        not null,
    created_at       timestamptz not null default now()
);
create index ix_comment_announcement on announcement_comment (announcement_id, created_at);

create table file_folder (
    id            bigserial primary key,
    classroom_id  bigint       not null references classroom (id) on delete cascade,
    parent_id     bigint       references file_folder (id) on delete cascade,
    name          varchar(120) not null,
    created_by    bigint       not null references app_user (id),
    created_at    timestamptz  not null default now()
);
create unique index uq_folder_name on file_folder (classroom_id, coalesce(parent_id, 0), lower(name));

create table stored_file (
    id               bigserial primary key,
    classroom_id     bigint       not null references classroom (id) on delete cascade,
    folder_id        bigint       references file_folder (id) on delete cascade,
    announcement_id  bigint       references announcement (id) on delete cascade,
    uploader_id      bigint       not null references app_user (id),
    original_name    varchar(255) not null,
    content_type     varchar(120) not null,
    size_bytes       bigint       not null,
    storage_key      varchar(80)  not null unique,        -- Dateiname auf der Platte (UUID)
    created_at       timestamptz  not null default now()
);
create index ix_file_classroom on stored_file (classroom_id, folder_id);
