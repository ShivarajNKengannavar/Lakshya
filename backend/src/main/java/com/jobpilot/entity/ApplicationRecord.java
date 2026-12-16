package com.jobpilot.entity;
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
 public ApplicationRecord(){}
 public ApplicationRecord(Long id){jobId=id;}
}
