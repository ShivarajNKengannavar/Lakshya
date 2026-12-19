package com.jobpilot.entity;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(uniqueConstraints=@UniqueConstraint(columnNames={"source","external_id"}))
public class JobListing {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,length=180) public String source;
 @Column(name="external_id",nullable=false,length=200) public String externalId;
 @Column(nullable=false,length=250) public String title;
 @Column(nullable=false,length=180) public String company;
 @Column(length=200) public String location;
 @Column(nullable=false,length=1800) public String url;
 @Column(columnDefinition="text") public String description;
 public boolean saved=false;
 /** True once the autopilot has checked this listing against the profile. */
 public boolean evaluated=false;
 public Instant createdAt=Instant.now();
 public Instant updatedAt=Instant.now();
}
