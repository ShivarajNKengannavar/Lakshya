package com.jobpilot.repository;
import com.jobpilot.entity.JobListing;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.*;
public interface JobRepository extends JpaRepository<JobListing,Long>{
 Optional<JobListing> findBySourceAndExternalId(String source,String externalId);
 long countBySavedTrue();
 /** Search runs in the database and only a short description prefix leaves it. Pattern must be escaped with '!' and lower-case. */
 @Query("""
   select new com.jobpilot.repository.JobSummary(j.id,j.source,j.title,j.company,j.location,j.url,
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
