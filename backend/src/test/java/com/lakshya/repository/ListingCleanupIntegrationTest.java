package com.lakshya.repository;

import com.lakshya.entity.ApplicationRecord;
import com.lakshya.entity.JobListing;
import com.lakshya.scheduler.ListingCleanup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

/** Real PostgreSQL: only stale, unsaved listings without any application record are deleted. Rolls back. */
@SpringBootTest
@Transactional
class ListingCleanupIntegrationTest {
 @Autowired JobRepository jobs;
 @Autowired ApplicationRepository apps;

 private JobListing job(String external,int ageDays,boolean saved){
  JobListing j=new JobListing();
  j.source="CLEANUP_TEST";j.externalId=external;j.title="Role "+external;j.company="Acme";j.url="https://example.com/"+external;
  j.saved=saved;j.createdAt=Instant.now().minus(Duration.ofDays(ageDays));j.updatedAt=j.createdAt;
  return jobs.save(j);
 }

 @Test void deletesOnlyOldUnusedListings(){
  JobListing staleUnused=job("stale-unused",90,false);
  JobListing staleSaved=job("stale-saved",90,true);
  JobListing staleSkipped=job("stale-skipped",90,false);
  JobListing staleApproved=job("stale-approved",90,false);
  JobListing fresh=job("fresh",5,false);
  ApplicationRecord skipped=new ApplicationRecord(staleSkipped.id);skipped.status="SKIPPED";apps.save(skipped);
  ApplicationRecord approved=new ApplicationRecord(staleApproved.id);approved.status="APPROVED";apps.save(approved);
  jobs.flush();

  int deleted=new ListingCleanup(jobs,60).cleanUp();

  assertTrue(deleted>=1,"the stale unused listing is deleted");
  assertFalse(jobs.existsById(staleUnused.id));
  assertTrue(jobs.existsById(staleSaved.id),"saved jobs are kept");
  assertTrue(jobs.existsById(staleSkipped.id),"skipped jobs are kept, so they are never suggested again");
  assertTrue(jobs.existsById(staleApproved.id),"approved jobs are kept");
  assertTrue(jobs.existsById(fresh.id),"recently refreshed listings are kept");
 }

 @Test void keepDaysZeroKeepsEverything(){
  JobListing staleUnused=job("stale-unused-2",400,false);
  jobs.flush();
  assertEquals(0,new ListingCleanup(jobs,0).cleanUp());
  assertTrue(jobs.existsById(staleUnused.id));
 }
}
