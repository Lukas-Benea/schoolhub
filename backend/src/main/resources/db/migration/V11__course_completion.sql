create table course_completion (
    student_id bigint not null references app_user(id) on delete cascade,
    item_id bigint not null references course_item(id) on delete cascade,
    primary key (student_id, item_id)
);
