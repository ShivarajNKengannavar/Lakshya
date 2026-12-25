package com.lakshya.repository;
import com.lakshya.entity.TargetCompany;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TargetCompanyRepository extends JpaRepository<TargetCompany,Long>{
 Optional<TargetCompany> findByDomain(String domain);
 List<TargetCompany> findByCheckedAtIsNull();
 long countByCheckedAtIsNotNull();
 long countByBoardSlugIsNotNull();
}
