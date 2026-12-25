package com.lakshya.entity;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(uniqueConstraints=@UniqueConstraint(columnNames={"provider","slug"}))
public class JobSource {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,length=20) public String provider;
 @Column(nullable=false,length=100) public String slug;
 @Column(length=160) public String label;
 public boolean enabled=true;
 /** Added by Lakshya from a discovered job link (only role-matching jobs are imported from it). */
 @Column(name="auto_added",nullable=false) public boolean autoAdded=false;
 public Instant lastSync;
 @Column(length=300) public String lastError;
 public JobSource(){}
 public JobSource(String p,String s,String l){provider=p;slug=s;label=l;}
}
