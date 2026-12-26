package com.lakshya.scheduler;
import com.lakshya.repository.JobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.time.Instant;

/**
 * Keeps the database small (the free Neon plan has 1 GB): deletes job listings that no feed has refreshed for
 * {@code lakshya.listings.keep-days}, that were never saved, and that have no application or approval record.
 * Saved, approved, skipped and applied jobs are never touched.
 */
@Component
public class ListingCleanup {
 private static final Logger log=LoggerFactory.getLogger(ListingCleanup.class);
 private final JobRepository jobs;
 private final int keepDays;
 private final SingleRunner runner;
 public ListingCleanup(JobRepository jobs,int keepDays){this(jobs,keepDays,null);}
 @org.springframework.beans.factory.annotation.Autowired
 public ListingCleanup(JobRepository jobs,@Value("${lakshya.listings.keep-days:60}") int keepDays,SingleRunner runner){
  this.jobs=jobs;this.keepDays=keepDays;this.runner=runner;
 }

 /** Daily; on one instance at a time when several share the database. */
 @Scheduled(initialDelayString="${lakshya.listings.cleanup-initial-delay-ms:600000}",fixedDelayString="${lakshya.listings.cleanup-interval-ms:86400000}")
 public void scheduledCleanUp(){
  if(runner==null)cleanUp();else runner.runAlone("listing-cleanup",this::cleanUp);
 }

 public int cleanUp(){
  if(keepDays<=0)return 0;
  int deleted=jobs.deleteStaleUnused(Instant.now().minus(Duration.ofDays(keepDays)));
  if(deleted>0)log.info("Deleted {} old job listings that were never saved or applied to.",deleted);
  return deleted;
 }
}
