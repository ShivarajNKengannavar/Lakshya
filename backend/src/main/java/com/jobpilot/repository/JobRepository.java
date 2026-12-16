package com.jobpilot.repository;
import com.jobpilot.entity.JobListing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface JobRepository extends JpaRepository<JobListing,Long>{
 Optional<JobListing> findBySourceAndExternalId(String source,String externalId);
 List<JobListing> findAllByOrderByCreatedAtDesc();
 List<JobListing> findBySavedTrueOrderByCreatedAtDesc();
}
