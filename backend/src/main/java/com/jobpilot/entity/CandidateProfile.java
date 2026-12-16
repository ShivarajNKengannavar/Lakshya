package com.jobpilot.entity;
import jakarta.persistence.*;
@Entity public class CandidateProfile {
 @Id public Long id=1L;
 @Column(length=120) public String name="";
 @Column(length=160) public String email="";
 @Column(length=40) public String phone="";
 @Column(length=200) public String location="";
 @Column(length=1000) public String skills="";
 @Column(length=250) public String roles="Java Developer, Software Engineer";
 @Column(length=250) public String locations="Bengaluru, Remote";
 @Column(length=3000) public String summary="";
 @Column(length=200) public String resumeFilename="";
 @Column(columnDefinition="text") public String resumeText="";
}
