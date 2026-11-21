-- SchoolHub, Stufe 6: Moodle-Anbindung

create table moodle_account (
    user_id         bigint       primary key references app_user (id) on delete cascade,
    base_url        varchar(300) not null,
    token_enc       text         not null,                -- AES-GCM-verschlüsselter Web-Service-Token
    moodle_user_id  bigint       not null,
    full_name       varchar(200),
    site_name       varchar(200),
    connected_at    timestamptz  not null default now()
);
