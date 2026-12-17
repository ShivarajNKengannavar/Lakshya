-- Persisted automatic-discovery throttle (may already exist if created by ddl-auto=update).
create table if not exists discovery_state (
    last_imported integer not null,
    id bigint not null,
    last_success timestamp(6) with time zone,
    last_query varchar(250),
    last_error varchar(300),
    primary key (id)
);
