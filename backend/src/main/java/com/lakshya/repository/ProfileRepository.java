package com.lakshya.repository;
import com.lakshya.entity.CandidateProfile;
import org.springframework.data.jpa.repository.JpaRepository;
public interface ProfileRepository extends JpaRepository<CandidateProfile,Long>{}
