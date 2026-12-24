package com.lakshya.entity;
import jakarta.persistence.*;
import java.time.Instant;
/** An extra resume PDF with a short name, such as "Backend Java". The main resume is ResumeFile. */
@Entity @Table(name="resume_version")
public class ResumeVersion {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,length=60) public String label;
 @Column(nullable=false,length=200) public String filename;
 @Column(nullable=false,length=60) public String contentType="application/pdf";
 @Column(nullable=false) public byte[] data;
 @Column(name="text_content",nullable=false,columnDefinition="text") public String textContent;
 @Column(nullable=false) public Instant uploadedAt=Instant.now();
 public ResumeVersion(){}
}
