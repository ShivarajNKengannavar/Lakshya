package com.jobpilot.entity;
import jakarta.persistence.*;
import java.time.Instant;
/** Single-row record of the last automatic discovery run; survives restarts and Render sleeps. */
@Entity public class DiscoveryState {
 @Id public Long id=1L;
 public Instant lastSuccess;
 public int lastImported;
 @Column(length=300) public String lastError;
 @Column(length=250) public String lastQuery;
}
