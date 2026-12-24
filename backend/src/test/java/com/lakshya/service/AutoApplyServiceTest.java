package com.lakshya.service;

import com.lakshya.entity.*;
import com.lakshya.repository.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AutoApplyServiceTest {
 private final ApplicationRepository apps=mock(ApplicationRepository.class);
 private final JobRepository jobs=mock(JobRepository.class);
 private final ProfileRepository profiles=mock(ProfileRepository.class);
 private final SavedAnswerRepository answers=mock(SavedAnswerRepository.class);
 private final ResumeFileRepository resumes=mock(ResumeFileRepository.class);
 private final NotificationRepository notes=mock(NotificationRepository.class);
 private final com.lakshya.repository.ResumeVersionRepository versions=mock(com.lakshya.repository.ResumeVersionRepository.class);
 private final AutoApplyService service=new AutoApplyService(apps,jobs,profiles,answers,new ResumeService(resumes,versions,profiles),notes);
 private final CandidateProfile profile=new CandidateProfile();

 AutoApplyServiceTest(){
  profile.name="Test Applicant";profile.email="t@example.com";profile.discoveryCountry="IN";profile.autoApplyMode="AUTO_SUBMIT";
  when(profiles.findById(CandidateProfile.OWNER_ID)).thenReturn(Optional.of(profile));
  when(apps.save(any())).thenAnswer(i->i.getArgument(0));
  when(answers.findAllByOrderByUpdatedAtDesc()).thenReturn(List.of());
  when(resumes.findById(ResumeFile.ID)).thenReturn(Optional.empty());
 }
 private ApplicationRecord approved(long id,long jobId,String url){
  ApplicationRecord r=new ApplicationRecord(jobId);r.id=id;r.status="APPROVED";
  JobListing j=new JobListing();j.id=jobId;j.title="Java Developer";j.company="Acme";j.url=url;
  when(jobs.findById(jobId)).thenReturn(Optional.of(j));
  when(apps.findById(id)).thenReturn(Optional.of(r));
  return r;
 }

 @Test void supportsOnlyGreenhouseAndLeverOverHttps(){
  assertTrue(AutoApplyService.supported("https://job-boards.greenhouse.io/acme/jobs/1"));
  assertTrue(AutoApplyService.supported("https://jobs.lever.co/acme/abc"));
  assertFalse(AutoApplyService.supported("http://jobs.lever.co/acme/abc"));
  assertFalse(AutoApplyService.supported("https://stripe.com/jobs/search?gh_jid=1"));
  assertFalse(AutoApplyService.supported("https://jobs.lever.co.evil.com/x"));
  assertFalse(AutoApplyService.supported("not a url"));
 }
 @Test void validatesMode(){
  assertEquals("OFF",service.setMode("off"));
  assertThrows(IllegalArgumentException.class,()->service.setMode("YOLO"));
 }
 @Test void handsOutSupportedJobWithLeaseAndFillData(){
  var unsupported=approved(1,10,"https://stripe.com/jobs/1");
  var r=approved(2,20,"https://jobs.lever.co/acme/abc");
  when(apps.findByStatusInOrderByUpdatedAtDesc(List.of("APPROVED"))).thenReturn(List.of(unsupported,r));
  var task=service.next().orElseThrow();
  assertEquals(2L,task.applicationId());
  assertEquals("AUTO_SUBMIT",task.mode());
  assertEquals("Test",task.fill().firstName());
  assertEquals("Applicant",task.fill().lastName());
  assertEquals("India",task.fill().country());
  assertEquals("FILLING",r.applyState);
  assertEquals(1,r.applyAttempts);
  assertTrue(r.leaseUntil.isAfter(Instant.now()));
  assertNull(unsupported.applyState,"unsupported sites are never touched");
 }
 @Test void offModeHandsOutNothing(){
  profile.autoApplyMode="OFF";
  assertTrue(service.next().isEmpty());
  verify(apps,never()).findByStatusInOrderByUpdatedAtDesc(any());
 }
 @Test void retriesAbandonedLeasesButNotActiveOnesOrExhaustedOnes(){
  Instant now=Instant.now();
  ApplicationRecord r=new ApplicationRecord(1L);
  r.applyState="FILLING";r.leaseUntil=now.plus(Duration.ofMinutes(5));
  assertFalse(AutoApplyService.due(r,now),"lease still active");
  r.leaseUntil=now.minus(Duration.ofMinutes(1));
  assertTrue(AutoApplyService.due(r,now),"abandoned lease");
  r.applyAttempts=3;
  assertFalse(AutoApplyService.due(r,now),"attempt cap");
  for(String s:List.of("REVIEW","NEEDS_YOU","SUBMITTED")){
   ApplicationRecord x=new ApplicationRecord(1L);x.applyState=s;
   assertFalse(AutoApplyService.due(x,now),s+" must never be re-queued (no duplicate applications)");
  }
 }
 @Test void submittedOutcomeRecordsProofAndNotifies(){
  var r=approved(3,30,"https://jobs.lever.co/acme/abc");
  service.report(3L,new AutoApplyService.Report("SUBMITTED","Filled 8 fields",null,"Thank you for applying!"));
  assertEquals("SUBMITTED_AUTO",r.status);
  assertEquals("SUBMITTED",r.applyState);
  assertTrue(r.evidence.contains("Thank you for applying!"));
  var note=ArgumentCaptor.forClass(Notification.class);
  verify(notes).save(note.capture());
  assertEquals("Applied: Java Developer at Acme",note.getValue().title);
 }
 @Test void practiceModeCanNeverSubmit(){
  profile.autoApplyMode="PRACTICE";
  var r=approved(4,40,"https://jobs.lever.co/acme/abc");
  assertThrows(IllegalStateException.class,()->service.report(4L,new AutoApplyService.Report("SUBMITTED","",null,"x")));
  assertEquals("APPROVED",r.status);
 }
 @Test void needsYouListsTheQuestions(){
  var r=approved(5,50,"https://jobs.lever.co/acme/abc");
  service.report(5L,new AutoApplyService.Report("needs_you","",List.of("Are you authorised to work?"," ","Consent: privacy"),null));
  assertEquals("NEEDS_YOU",r.applyState);
  assertEquals("Needs your answer: Are you authorised to work?; Consent: privacy",r.applyNote);
  verify(notes).save(argThat(n->n.title.equals("Needs you: Java Developer at Acme")));
 }
 @Test void failedNotifiesOnlyOnLastAttempt(){
  var r=approved(6,60,"https://jobs.lever.co/acme/abc");
  r.applyAttempts=1;
  service.report(6L,new AutoApplyService.Report("FAILED","Page took too long",null,null));
  verify(notes,never()).save(any());
  r.applyAttempts=3;
  service.report(6L,new AutoApplyService.Report("FAILED","Page took too long",null,null));
  verify(notes).save(argThat(n->n.title.startsWith("Couldn't apply")));
 }
 @Test void rejectsUnknownOutcomesAndNonApprovedRecords(){
  var r=approved(7,70,"https://jobs.lever.co/acme/abc");
  assertThrows(IllegalArgumentException.class,()->service.report(7L,new AutoApplyService.Report("MAYBE","",null,null)));
  r.status="SKIPPED";
  assertThrows(IllegalStateException.class,()->service.report(7L,new AutoApplyService.Report("REVIEW","",null,null)));
 }
 @Test void retryClearsState(){
  var r=approved(8,80,"https://jobs.lever.co/acme/abc");
  r.applyState="NEEDS_YOU";r.applyAttempts=3;r.applyNote="x";
  service.retry(8L);
  assertNull(r.applyState);assertEquals(0,r.applyAttempts);assertNull(r.applyNote);
 }
}
