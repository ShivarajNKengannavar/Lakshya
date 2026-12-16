package com.jobpilot.repository;
import com.jobpilot.entity.CandidateProfile;
import org.springframework.data.jpa.repository.JpaRepository;
public interface ProfileRepository extends JpaRepository<CandidateProfile,Long>{}
