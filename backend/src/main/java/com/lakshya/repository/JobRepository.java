package com.lakshya.repository;
import com.lakshya.entity.JobListing;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import org.springframework.data.repository.query.Param;
import java.util.*;
public interface JobRepository extends JpaRepository<JobListing,Long>{
 Optional<JobListing> findBySourceAndExternalId(String source,String externalId);
 long countBySavedTrue();
 /** Autopilot: newest listings not yet checked against the profile. */
 List<JobListing> findTop200ByEvaluatedFalseOrderByCreatedAtDesc();
 /** Autopilot rescan: recent listings without an application record are checked again. */
 @Modifying @Transactional
 @Query("update JobListing j set j.evaluated = false where j.updatedAt >= :since and not exists (select a.id from ApplicationRecord a where a.jobId = j.id)")
 int resetEvaluatedSince(@Param("since") Instant since);
 /** Old listings that no feed refreshed since {@code before}, never saved, never applied to or shortlisted. */
 @Modifying @Transactional
 @Query("delete from JobListing j where j.updatedAt < :before and j.saved = false and not exists (select a.id from ApplicationRecord a where a.jobId = j.id)")
 int deleteStaleUnused(@Param("before") Instant before);
 /** Search runs in the database and only a short description prefix leaves it. Pattern must be escaped with '!' and lower-case. */
 @Query("""
   select new com.lakshya.repository.JobSummary(j.id,j.source,j.title,j.company,j.location,j.url,
     substring(coalesce(j.description,''),1,220),j.saved,j.createdAt)
   from JobListing j
   where (:savedOnly = false or j.saved = true)
     and (:hasQuery = false
       or lower(j.title) like :pattern escape '!'
       or lower(j.company) like :pattern escape '!'
       or lower(coalesce(j.location,'')) like :pattern escape '!'
       or lower(coalesce(j.description,'')) like :pattern escape '!')
   order by j.createdAt desc, j.id desc
   """)
 List<JobSummary> search(@Param("savedOnly") boolean savedOnly,@Param("hasQuery") boolean hasQuery,
   @Param("pattern") String pattern,Limit limit);
}
