-- Auto-apply: per-application progress, the owner's auto-apply mode, and the original resume file.
alter table application_record add column if not exists apply_state varchar(20);
alter table application_record add column if not exists apply_attempts integer not null default 0;
alter table application_record add column if not exists apply_note varchar(1000);
alter table application_record add column if not exists lease_until timestamp(6) with time zone;
alter table candidate_profile add column if not exists auto_apply_mode varchar(12) default 'PRACTICE';
update candidate_profile set auto_apply_mode = 'PRACTICE' where auto_apply_mode is null;

-- Single row (id = 1): the owner's resume PDF, attached by auto-apply. Stored only in the owner's database.
create table if not exists resume_file (
    id bigint not null,
    filename varchar(200) not null,
    content_type varchar(60) not null,
    data bytea not null,
    uploaded_at timestamp(6) with time zone not null,
    primary key (id)
);
