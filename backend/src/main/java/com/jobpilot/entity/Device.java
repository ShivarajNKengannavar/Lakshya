package com.jobpilot.entity;
import jakarta.persistence.*;
import java.time.Instant;
/** A paired device (phone app or browser extension). The key itself is never stored, only its SHA-256 hash. */
@Entity
public class Device {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,length=60) public String name;
 /** ANDROID, EXTENSION or OTHER. */
 @Column(nullable=false,length=20) public String kind;
 @Column(name="token_hash",nullable=false,length=64,unique=true) public String tokenHash;
 /** Recognisable fragment shown in Settings, e.g. "jpd_Ab3f…x9Qe". */
 @Column(nullable=false,length=24) public String tokenHint;
 @Column(nullable=false) public Instant createdAt=Instant.now();
 public Instant lastUsedAt;
 public Instant revokedAt;
}
