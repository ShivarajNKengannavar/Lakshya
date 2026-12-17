-- Owner-configurable discovery scope. Defaults preserve previous behaviour (India, entry level).
alter table candidate_profile add column if not exists discovery_country varchar(2) default 'IN';
alter table candidate_profile add column if not exists experience_level varchar(10) default 'ENTRY';
update candidate_profile set discovery_country = 'IN' where discovery_country is null;
update candidate_profile set experience_level = 'ENTRY' where experience_level is null;
