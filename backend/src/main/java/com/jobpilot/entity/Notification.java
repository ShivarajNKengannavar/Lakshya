package com.jobpilot.entity;
import jakarta.persistence.*;
import java.time.Instant;
/** In-app notification shown under the bell (e.g. "3 new jobs are ready for your approval"). */
@Entity
public class Notification {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
 @Column(nullable=false,length=30) public String type;
 @Column(nullable=false,length=160) public String title;
 @Column(length=600) public String body;
 /** Workspace page to open when the notification is clicked, e.g. "Approvals". */
 @Column(length=40) public String link;
 @Column(nullable=false) public Instant createdAt=Instant.now();
 public Instant readAt;
 public Notification(){}
 public Notification(String type,String title,String body,String link){this.type=type;this.title=title;this.body=body;this.link=link;}
}
