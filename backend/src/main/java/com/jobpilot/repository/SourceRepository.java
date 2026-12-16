package com.jobpilot.repository;
import com.jobpilot.entity.JobSource;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface SourceRepository extends JpaRepository<JobSource,Long>{
 Optional<JobSource> findByProviderAndSlug(String provider,String slug);
 List<JobSource> findAllByEnabledTrue();
}
