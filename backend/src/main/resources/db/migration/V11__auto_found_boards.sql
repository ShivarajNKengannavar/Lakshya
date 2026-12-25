-- Company boards Lakshya found by itself: when a discovered job links to a company's application system
-- (Greenhouse, Lever, Ashby, Workable, SmartRecruiters, Recruitee), that company's public board is added
-- so its other matching jobs are found too. Only role-matching jobs are imported from these boards.
alter table job_source add column if not exists auto_added boolean not null default false;
