package com.jobpilot.entity;
import jakarta.persistence.*;
@Entity public class CandidateProfile {
 /** JobPilot is single-owner: there is exactly one profile row. */
 public static final long OWNER_ID=1L;
 @Id public Long id=OWNER_ID;
 @Column(length=120) public String name="";
 @Column(length=160) public String email="";
 @Column(length=40) public String phone="";
 @Column(length=200) public String location="";
 @Column(length=1000) public String skills="";
 @Column(length=250) public String roles="";
 @Column(length=250) public String locations="";
 @Column(length=3000) public String summary="";
 @Column(length=200) public String resumeFilename="";
 @Column(columnDefinition="text") public String resumeText="";
 /** ISO 3166 alpha-2 country for automatic discovery; blank = worldwide. */
 @Column(length=2) public String discoveryCountry="IN";
 // ---- Application details (answer bank), filled into forms by auto-apply ----
 @Column(length=200) public String linkedinUrl="";
 @Column(length=200) public String githubUrl="";
 @Column(length=200) public String portfolioUrl="";
 /** e.g. "Indian citizen; no sponsorship needed". */
 @Column(length=200) public String workAuthorization="";
 /** e.g. "Immediate" or "30 days". */
 @Column(length=100) public String noticePeriod="";
 /** e.g. "6-8 LPA" (free text; only filled when a form asks). */
 @Column(length=100) public String expectedSalary="";
 /** e.g. "Open to relocating to Bengaluru or Pune". */
 @Column(length=200) public String relocation="";
 /** e.g. "0 (fresher)" or "2". */
 @Column(length=50) public String yearsExperience="";
 /** OFF, PRACTICE (fill, never submit) or AUTO_SUBMIT. */
 @Column(length=12) public String autoApplyMode="PRACTICE";
 /** ENTRY, MID, SENIOR or ANY. */
 @Column(length=10) public String experienceLevel="ENTRY";
}
