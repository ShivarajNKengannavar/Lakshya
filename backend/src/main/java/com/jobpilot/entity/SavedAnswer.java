package com.jobpilot.entity;
import jakarta.persistence.*;
import java.time.Instant;
/** One reusable answer to a common application question, e.g. "Tell us about yourself". */
@Entity @Table(name="saved_answer")
public class SavedAnswer {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,length=300) public String question;
 @Column(nullable=false,length=3000) public String answer;
 /** Comma-separated words that identify matching form questions, e.g. "about yourself, introduce". */
 @Column(length=300) public String keywords="";
 @Column(nullable=false) public Instant createdAt=Instant.now();
 @Column(nullable=false) public Instant updatedAt=Instant.now();
}
