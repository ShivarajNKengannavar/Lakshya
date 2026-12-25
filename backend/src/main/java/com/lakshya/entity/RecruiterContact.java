package com.lakshya.entity;
import jakarta.persistence.*;
import java.time.Instant;
/** A recruiter or HR contact from the owner's own list. Private: device keys cannot read these. */
@Entity @Table(name="recruiter_contact")
public class RecruiterContact {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(name="company_id",nullable=false) public Long companyId;
 @Column(nullable=false,length=160) public String fullName;
 @Column(length=80) public String firstName;
 @Column(length=200) public String title;
 @Column(length=200) public String email;
 @Column(length=300) public String linkedinUrl;
 @Column(length=100) public String city;
 /** When the owner marked this person as contacted, so nobody is messaged twice by mistake. */
 public Instant contactedAt;
 @Column(nullable=false) public Instant createdAt=Instant.now();
}
