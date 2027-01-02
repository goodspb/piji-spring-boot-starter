-- For H2 and PostgreSQL. In MySQL, text holds only 64 KB: use longtext there, and a case-sensitive session_id.
create table if not exists chat_entry (
    session_id varchar(255) not null,
    position   integer not null,
    body       text not null,
    primary key (session_id, position)
);
