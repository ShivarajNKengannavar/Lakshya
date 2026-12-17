package com.jobpilot.repository;
import com.jobpilot.entity.ApplicationRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface ApplicationRepository extends JpaRepository<ApplicationRecord,Long>{
 Optional<ApplicationRecord> findByJobId(Long id);
 List<ApplicationRecord> findAllByOrderByUpdatedAtDesc();
 long countByStatus(String status);
 long countByStatusIn(Collection<String> statuses);
}
