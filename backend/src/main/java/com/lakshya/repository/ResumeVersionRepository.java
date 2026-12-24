package com.lakshya.repository;
import com.lakshya.entity.ResumeVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ResumeVersionRepository extends JpaRepository<ResumeVersion,Long>{
 List<ResumeVersion> findAllByOrderByIdAsc();
}
