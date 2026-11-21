-- SchoolHub · Stufe 1: Benutzer, Untis-Zugang, Cache, Stundenplan-Anpassungen

create table app_user (
    id                bigserial primary key,
    auth_source       varchar(16)  not null,              -- LOCAL | UNTIS | DEMO
    school            varchar(120) not null default '',
    username          varchar(120) not null,
    display_name      varchar(200) not null,
    role              varchar(16)  not null,              -- SCHUELER | LEHRER | ADMIN
    password_hash     varchar(100),
    untis_person_id   integer,
    untis_person_type integer,
    klasse            varchar(40),
    created_at        timestamptz  not null default now(),
    last_login_at     timestamptz,
    constraint uq_app_user unique (auth_source, school, username)
);

create table untis_credential (
    user_id     bigint primary key references app_user (id) on delete cascade,
    server      varchar(200) not null,
    school      varchar(120) not null,
    login_type  varchar(16)  not null,                    -- PASSWORD | SECRET
    username    varchar(120) not null,
    secret_enc  text         not null,                    -- AES-GCM: base64(iv || ciphertext)
    updated_at  timestamptz  not null default now()
);

create table untis_cache (
    id          bigserial primary key,
    user_id     bigint       not null references app_user (id) on delete cascade,
    cache_key   varchar(120) not null,
    payload     jsonb        not null,
    fetched_at  timestamptz  not null,
    constraint uq_untis_cache unique (user_id, cache_key)
);

create table subject_style (
    id            bigserial primary key,
    user_id       bigint      not null references app_user (id) on delete cascade,
    subject_code  varchar(40) not null,
    color         varchar(16) not null,
    constraint uq_subject_style unique (user_id, subject_code)
);

create table lesson_note (
    id          bigserial primary key,
    user_id     bigint      not null references app_user (id) on delete cascade,
    lesson_key  varchar(80) not null,
    text        text        not null,
    updated_at  timestamptz not null default now(),
    constraint uq_lesson_note unique (user_id, lesson_key)
);

create table user_settings (
    user_id       bigint primary key references app_user (id) on delete cascade,
    theme         varchar(10) not null default 'system',  -- system | light | dark
    default_view  varchar(8)  not null default 'WEEK',    -- WEEK | DAY
    show_weekend  boolean     not null default false,
    updated_at    timestamptz not null default now()
);
