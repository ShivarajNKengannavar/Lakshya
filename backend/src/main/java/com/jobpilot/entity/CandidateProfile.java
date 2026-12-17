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
 /** ENTRY, MID, SENIOR or ANY. */
 @Column(length=10) public String experienceLevel="ENTRY";
}
