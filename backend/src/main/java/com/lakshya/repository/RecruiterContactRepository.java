package com.lakshya.repository;
import com.lakshya.entity.RecruiterContact;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.*;
public interface RecruiterContactRepository extends JpaRepository<RecruiterContact,Long>{
 List<RecruiterContact> findByCompanyIdIn(Collection<Long> companyIds);
 @Query("select lower(c.email) from RecruiterContact c where c.email is not null and c.email <> ''") List<String> allEmails();
 @Query("select lower(c.linkedinUrl) from RecruiterContact c where c.linkedinUrl is not null and c.linkedinUrl <> ''") List<String> allLinkedin();
 long countByContactedAtIsNotNull();
}
