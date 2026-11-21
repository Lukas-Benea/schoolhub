-- SchoolHub, Stufe 8: Notenbuch für Lehrkräfte

create table gradebook (
    id              bigserial primary key,
    classroom_id    bigint       not null references classroom (id) on delete cascade,
    owner_id        bigint       not null references app_user (id) on delete cascade,
    subject_code    varchar(40)  not null,
    title           varchar(120) not null,
    -- Notenschlüssel für Punkte: Mindestprozent für 1, 2, 3, 4 (darunter 5)
    grade_key       varchar(40)  not null default '89,76,63,50',
    show_average    boolean      not null default false,  -- Schüler:innen sehen ihren aktuellen Schnitt
    created_at      timestamptz  not null default now(),
    constraint uq_gradebook unique (classroom_id, subject_code, owner_id)
);

-- Bereiche mit Gewicht, z. B. Schularbeiten 50, Mitarbeit 20
create table grade_category (
    id            bigserial primary key,
    gradebook_id  bigint      not null references gradebook (id) on delete cascade,
    name          varchar(80) not null,
    weight        integer     not null check (weight between 0 and 100),
    position      integer     not null default 0
);

-- Einzelne Leistungen (Spalten)
create table grade_column (
    id                  bigserial primary key,
    gradebook_id        bigint        not null references gradebook (id) on delete cascade,
    category_id         bigint        not null references grade_category (id) on delete cascade,
    name                varchar(120)  not null,
    kind                varchar(16)   not null,              -- SCHULARBEIT | TEST | ABGABE | MITARBEIT | HAUSUEBUNG | SONSTIGES
    scale               varchar(8)    not null,              -- GRADE (1–5) | POINTS
    max_points          numeric(6, 1),
    weight              numeric(4, 1) not null default 1 check (weight > 0),
    column_date         date,
    calendar_event_id   bigint        references calendar_event (id) on delete set null,
    visible_to_students boolean       not null default false,
    position            integer       not null default 0,
    created_at          timestamptz   not null default now()
);

create table grade_entry (
    column_id   bigint        not null references grade_column (id) on delete cascade,
    student_id  bigint        not null references app_user (id) on delete cascade,
    grade       numeric(2, 1) check (grade between 1 and 5),
    points      numeric(6, 1) check (points >= 0),
    absent      boolean       not null default false,         -- "fehlt" – zählt nicht in den Schnitt
    comment     varchar(500),
    updated_at  timestamptz   not null default now(),
    primary key (column_id, student_id)
);

-- Von der Lehrkraft festgelegte Gesamtnote (überschreibt den Vorschlag)
create table grade_final (
    gradebook_id  bigint       not null references gradebook (id) on delete cascade,
    student_id    bigint       not null references app_user (id) on delete cascade,
    grade         integer      check (grade between 1 and 5),
    comment       varchar(500),
    primary key (gradebook_id, student_id)
);
