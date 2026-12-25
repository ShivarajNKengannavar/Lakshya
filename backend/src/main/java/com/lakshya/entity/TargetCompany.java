package com.lakshya.entity;
import jakarta.persistence.*;
import java.time.Instant;
/** A company from the owner's recruiter list, and whether it has a public job board Lakshya can read. */
@Entity @Table(name="target_company")
public class TargetCompany {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,length=160) public String name;
 /** Website host such as "acko.com", or "name:acko" when the list gave no website. */
 @Column(nullable=false,length=160,unique=true) public String domain;
 public Instant checkedAt;
 @Column(length=20) public String boardProvider;
 @Column(length=100) public String boardSlug;
 @Column(length=200) public String checkNote;
 public TargetCompany(){}
 public TargetCompany(String name,String domain){this.name=name;this.domain=domain;}
}
