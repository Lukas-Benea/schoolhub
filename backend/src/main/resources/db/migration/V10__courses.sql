-- Kurse im Moodle-Aufbau: Kurs → Abschnitte → Inhalte (Datei, Aufgabe, Text, Link) → Abgaben

create table course (
    id            bigserial primary key,
    school        varchar(80)   not null default '',
    school_year   integer       not null,                -- Startjahr, 2026 = Schuljahr 2026/27
    name          varchar(120)  not null,
    description   varchar(2000),
    subject_code  varchar(40),                            -- verbindet den Kurs mit Stundenplan und Fachfarbe
    color         varchar(9),
    owner_id      bigint        not null references app_user (id) on delete cascade,
    classroom_id  bigint        references classroom (id) on delete set null,
    created_at    timestamptz   not null default now()
);
create index ix_course_year on course (school_year);

-- Teilnehmende werden beim Anlegen aus der Klasse übernommen und bleiben über das Schuljahr hinaus erhalten
create table course_member (
    course_id  bigint      not null references course (id) on delete cascade,
    user_id    bigint      not null references app_user (id) on delete cascade,
    role       varchar(10) not null,                      -- TEACHER | STUDENT
    joined_at  timestamptz not null default now(),
    primary key (course_id, user_id)
);
create index ix_course_member_user on course_member (user_id);

create table course_section (
    id         bigserial primary key,
    course_id  bigint       not null references course (id) on delete cascade,
    title      varchar(160) not null,
    position   integer      not null default 0,
    visible    boolean      not null default true
);
create index ix_course_section on course_section (course_id, position);

create table course_item (
    id             bigserial primary key,
    course_id      bigint        not null references course (id) on delete cascade,
    section_id     bigint        not null references course_section (id) on delete cascade,
    kind           varchar(12)   not null,                -- FILE | ASSIGNMENT | TEXT | LINK
    title          varchar(200)  not null,
    description    varchar(8000),
    url            varchar(2000),
    position       integer       not null default 0,
    visible        boolean       not null default false,  -- false = Entwurf
    visible_from   timestamptz,                           -- freigegeben erst ab
    due_at         timestamptz,
    allowed_types  varchar(200),                          -- "pdf,zip" – leer = alle
    max_mb         integer,
    file_name      varchar(255),
    file_type      varchar(120),
    file_size      bigint,
    file_key       varchar(36),
    created_at     timestamptz   not null default now()
);
create index ix_course_item_section on course_item (section_id, position);
create index ix_course_item_due on course_item (course_id, due_at);

create table course_submission (
    id            bigserial primary key,
    item_id       bigint      not null references course_item (id) on delete cascade,
    student_id    bigint      not null references app_user (id) on delete cascade,
    submitted_at  timestamptz not null default now(),
    status        varchar(10) not null,                   -- SUBMITTED | LATE
    constraint uq_course_submission unique (item_id, student_id)
);

create table course_submission_file (
    id             bigserial primary key,
    submission_id  bigint       not null references course_submission (id) on delete cascade,
    original_name  varchar(255) not null,
    content_type   varchar(120) not null,
    size_bytes     bigint       not null,
    storage_key    varchar(36)  not null
);
