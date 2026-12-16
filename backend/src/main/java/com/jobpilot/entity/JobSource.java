package com.jobpilot.entity;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(uniqueConstraints=@UniqueConstraint(columnNames={"provider","slug"}))
public class JobSource {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,length=20) public String provider;
 @Column(nullable=false,length=100) public String slug;
 @Column(length=160) public String label;
 public boolean enabled=true;
 public Instant lastSync;
 @Column(length=300) public String lastError;
 public JobSource(){}
 public JobSource(String p,String s,String l){provider=p;slug=s;label=l;}
}
