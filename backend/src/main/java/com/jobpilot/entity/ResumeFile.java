package com.jobpilot.entity;
import jakarta.persistence.*;
import java.time.Instant;
/** The owner's original resume PDF (single row), attached to applications by auto-apply. */
@Entity @Table(name="resume_file")
public class ResumeFile {
 public static final long ID=1L;
 @Id public Long id=ID;
 @Column(nullable=false,length=200) public String filename;
 @Column(nullable=false,length=60) public String contentType="application/pdf";
 @Column(nullable=false) public byte[] data;
 @Column(nullable=false) public Instant uploadedAt=Instant.now();
 public ResumeFile(){}
 public ResumeFile(String filename,byte[] data){this.filename=filename;this.data=data;}
}
