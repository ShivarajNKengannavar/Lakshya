package com.jobpilot.repository;

import com.jobpilot.controller.ApprovalController;
import com.jobpilot.entity.ApplicationRecord;
import com.jobpilot.entity.CandidateProfile;
import com.jobpilot.entity.JobListing;
import com.jobpilot.service.ShortlistService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

/** Autopilot against real PostgreSQL: V6 schema, JPQL guards, notifications and approval transitions. Rolls back. */
@SpringBootTest
@Transactional
class AutopilotIntegrationTest {
 @Autowired JobRepository jobs;
 @Autowired ApplicationRepository apps;
 @Autowired ProfileRepository profiles;
 @Autowired NotificationRepository notifications;
 @Autowired ShortlistService shortlist;
 @Autowired ApprovalController approvals;
 @Autowired EntityManager em;

 private JobListing job(String external,String title,String company){
  JobListing j=new JobListing();
  j.source="AUTOPILOT-TEST";j.externalId=external;j.title=title;j.company=company;j.location="Remote";
  j.url="https://example.com/"+external;j.description="Daily work with Java, Spring Boot and PostgreSQL.";
  return jobs.save(j);
 }

 @Test void shortlistsNotifiesGuardsAndApproves(){
  CandidateProfile p=profiles.findById(CandidateProfile.OWNER_ID).orElseGet(CandidateProfile::new);
  p.roles="Zeta Platform Developer";p.skills="Java, Spring Boot, PostgreSQL";p.experienceLevel="ENTRY";
  profiles.save(p);
  JobListing first=job("a","Junior Zeta Platform Developer","Zeta Labs");
  JobListing sameCompany=job("b","Zeta Platform Developer","ZETA LABS");
  JobListing unrelated=job("c","Office Manager","Elsewhere");
  long unreadBefore=notifications.countByReadAtIsNull();
  jobs.flush();

  ShortlistService.ScanResult result=shortlist.scan(false);
  assertTrue(result.shortlisted()>=1,result.message());
  var a=apps.findByJobId(first.id);
  var b=apps.findByJobId(sameCompany.id);
  assertEquals(1,(a.isPresent()?1:0)+(b.isPresent()?1:0),"exactly one active application per company (case-insensitive)");
  ApplicationRecord record=a.orElseGet(b::orElseThrow);
  JobListing kept=a.isPresent()?first:sameCompany, blocked=a.isPresent()?sameCompany:first;
  assertEquals("READY_FOR_REVIEW",record.status);
  assertEquals("AUTO",record.origin);
  assertTrue(record.matchReasons.contains("Zeta Platform Developer"),record.matchReasons);
  assertTrue(apps.findByJobId(unrelated.id).isEmpty());
  assertTrue(notifications.countByReadAtIsNull()>unreadBefore,"a notification was created");

  // Rescan resets only recent listings without an application record.
  em.flush();
  jobs.resetEvaluatedSince(Instant.now().minus(Duration.ofDays(14)));
  em.clear();
  assertFalse(jobs.findById(blocked.id).orElseThrow().evaluated);
  assertTrue(jobs.findById(kept.id).orElseThrow().evaluated);

  // Approval inbox: listed with its job, approve, refuse a second approval, then mark opened.
  assertTrue(approvals.list().stream().anyMatch(i->i.id().equals(record.id)&&i.job()!=null&&i.job().title().contains("Zeta")));
  assertEquals("APPROVED",approvals.approve(record.id).status());
  assertThrows(ResponseStatusException.class,()->approvals.approve(record.id));
  assertEquals("OPENED_EXTERNALLY",approvals.opened(record.id).status());

  notifications.markAllRead(Instant.now());
  em.clear();
  assertEquals(0,notifications.countByReadAtIsNull());
 }
}
