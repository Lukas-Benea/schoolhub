-- SchoolHub, Stufe 5: Abwesenheiten und Entschuldigungsfristen

-- Frist in Tagen ab Gesundmeldung (Standard 7)
alter table user_settings add column excuse_deadline_days integer not null default 7;

-- "Habe ich abgegeben": eigene Markierung, bis Untis die Entschuldigung verbucht
create table absence_handed_in (
    user_id       bigint      not null references app_user (id) on delete cascade,
    absence_id    bigint      not null,                   -- ID der Abwesenheit in Untis
    handed_in_at  timestamptz not null default now(),
    primary key (user_id, absence_id)
);
