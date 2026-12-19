package com.jobpilot.repository;
import com.jobpilot.entity.ApplicationRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.*;
public interface ApplicationRepository extends JpaRepository<ApplicationRecord,Long>{
 Optional<ApplicationRecord> findByJobId(Long id);
 List<ApplicationRecord> findAllByOrderByUpdatedAtDesc();
 long countByStatus(String status);
 List<ApplicationRecord> findByStatusInOrderByUpdatedAtDesc(Collection<String> statuses);
 long countByOriginAndCreatedAtAfter(String origin,Instant after);
 /** Active applications for the same employer (case-insensitive) updated since the given time. */
 @Query("select count(a) from ApplicationRecord a, JobListing j where a.jobId = j.id and lower(j.company) = lower(:company) and a.status in :statuses and a.updatedAt > :since")
 long countActiveForCompanySince(@Param("company") String company,@Param("statuses") Collection<String> statuses,@Param("since") Instant since);
 long countByStatusIn(Collection<String> statuses);
}
