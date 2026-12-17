-- Job list is ordered newest first and frequently filtered by saved.
create index if not exists idx_job_listing_created_at on job_listing (created_at desc);
create index if not exists idx_job_listing_saved on job_listing (saved) where saved;
