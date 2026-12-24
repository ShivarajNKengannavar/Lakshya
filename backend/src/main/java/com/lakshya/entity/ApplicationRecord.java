package com.lakshya.entity;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(uniqueConstraints=@UniqueConstraint(columnNames="job_id"))
public class ApplicationRecord {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(name="job_id",nullable=false) public Long jobId;
 @Column(nullable=false,length=40) public String status="DRAFT";
 @Column(length=3000) public String notes="";
 @Column(length=1800) public String evidence="";
 public Instant updatedAt=Instant.now();
 /** AUTO when Lakshya shortlisted it for approval, MANUAL when the owner created it. */
 @Column(length=10) public String origin="MANUAL";
 /** Plain-language reasons the listing matched the profile (auto-shortlisted records only). */
 @Column(length=600) public String matchReasons="";
 public Instant createdAt=Instant.now();
 // ---- Auto-apply progress: null (queued), FILLING, REVIEW, NEEDS_YOU, FAILED, SUBMITTED ----
 @Column(length=20) public String applyState;
 public int applyAttempts=0;
 @Column(length=1000) public String applyNote;
 public Instant leaseUntil;
 /** null = pick automatically, 0 = main resume, otherwise ResumeVersion id. */
 public Long resumeChoice;
 @Column(length=80) public String resumeUsed;
 public ApplicationRecord(){}
 public ApplicationRecord(Long id){jobId=id;}
}
