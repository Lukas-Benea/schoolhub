-- SchoolHub, Stufe 4: Prüfungskalender, private Termine, Erinnerungen

create table calendar_event (
    id            bigserial primary key,
    scope         varchar(8)   not null,                -- CLASS | PRIVATE
    classroom_id  bigint       references classroom (id) on delete cascade,
    owner_id      bigint       not null references app_user (id) on delete cascade,
    kind          varchar(12)  not null,                -- SCHULARBEIT | TEST | ABGABE | TERMIN
    title         varchar(120) not null,
    subject_code  varchar(40),
    description   text,
    event_date    date         not null,
    start_time    time,
    end_time      time,
    created_at    timestamptz  not null default now(),
    updated_at    timestamptz  not null default now(),
    constraint ck_event_scope check (
        (scope = 'CLASS' and classroom_id is not null) or (scope = 'PRIVATE' and classroom_id is null)),
    constraint ck_event_times check (end_time is null or start_time is null or end_time > start_time)
);
create index ix_event_class_date on calendar_event (classroom_id, event_date);
create index ix_event_owner_date on calendar_event (owner_id, event_date);

-- Eigene Erinnerungen je Termin (überschreibt die Standard-Erinnerungen aus den Einstellungen)
create table event_reminder (
    event_id     bigint      not null references calendar_event (id) on delete cascade,
    user_id      bigint      not null references app_user (id) on delete cascade,
    days_before  varchar(40) not null,                  -- z. B. "7,3,1"; leer = keine Erinnerung
    primary key (event_id, user_id)
);

alter table user_settings add column reminder_days varchar(40) not null default '7,3,1';
