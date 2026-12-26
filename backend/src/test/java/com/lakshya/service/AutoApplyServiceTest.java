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
 private final com.lakshya.queue.WorkQueue queue=mock(com.lakshya.queue.WorkQueue.class);
 private final AutoApplyService service=new AutoApplyService(apps,jobs,profiles,answers,new ResumeService(resumes,versions,profiles),notes,queue);
 private final CandidateProfile profile=new CandidateProfile();

 AutoApplyServiceTest(){
  profile.name="Test Applicant";profile.email="t@example.com";profile.discoveryCountry="IN";profile.autoApplyMode="AUTO_SUBMIT";
  when(profiles.findById(CandidateProfile.OWNER_ID)).thenReturn(Optional.of(profile));
  when(apps.save(any())).thenAnswer(i->i.getArgument(0));
  when(answers.findAllByOrderByUpdatedAtDesc()).thenReturn(List.of());
  when(resumes.findById(ResumeFile.ID)).thenReturn(Optional.empty());
  when(queue.signal(AutoApplyService.KIND)).thenReturn(signal);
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
  when(queue.claim(eq(AutoApplyService.KIND),eq("cloud-1"),any())).thenReturn(Optional.of(new com.lakshya.queue.WorkQueue.Claim(900,2,1,3)));
  var task=service.next("cloud-1").orElseThrow();
  verify(queue).enqueue(AutoApplyService.KIND,2L,0,3,0);
  verify(queue,never()).enqueue(eq(AutoApplyService.KIND),eq(1L),anyInt(),anyInt(),anyInt());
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
  verifyNoInteractions(queue);
 }
 @Test void claimedItemsThatAreNoLongerApprovedAreCancelled(){
  var r=approved(3,30,"https://jobs.lever.co/acme/abc");r.status="SKIPPED";
  when(apps.findByStatusInOrderByUpdatedAtDesc(List.of("APPROVED"))).thenReturn(List.of());
  when(queue.claim(any(),any(),any())).thenReturn(Optional.of(new com.lakshya.queue.WorkQueue.Claim(901,3,1,3)),Optional.empty());
  assertTrue(service.next().isEmpty());
  verify(queue).cancelItem(eq(901L),anyString());
 }
 @Test void onlyUnfinishedApplicationsAreQueued(){
  ApplicationRecord r=new ApplicationRecord(1L);
  assertTrue(AutoApplyService.waiting(r),"never started");
  r.applyState="FAILED";r.applyAttempts=1;
  assertTrue(AutoApplyService.waiting(r),"failed with attempts left");
  r.applyAttempts=3;
  assertFalse(AutoApplyService.waiting(r),"attempt cap");
  for(String s:List.of("REVIEW","NEEDS_YOU","SUBMITTED")){
   ApplicationRecord x=new ApplicationRecord(1L);x.applyState=s;
   assertFalse(AutoApplyService.waiting(x),s+" must never be re-queued (no duplicate applications)");
  }
 }
 @Test void approvingQueuesOnlySupportedJobs(){
  var ok=approved(4,40,"https://jobs.lever.co/acme/abc");
  var no=approved(5,50,"https://stripe.com/jobs/5");
  service.enqueue(ok);service.enqueue(no);
  verify(queue).enqueue(AutoApplyService.KIND,4L,0,3,0);
  verify(queue,never()).enqueue(eq(AutoApplyService.KIND),eq(5L),anyInt(),anyInt(),anyInt());
 }
 private final com.lakshya.queue.WorkQueue.Signal signal=new com.lakshya.queue.WorkQueue.Signal();
 private void useSignal(){/* the constructor wires the real signal for every test */}

 @Test void longPollHandsOverAnApprovedJobWithinASecond() throws Exception{
  useSignal();
  approved(20,200,"https://jobs.lever.co/acme/abc");
  when(queue.claim(any(),any(),any())).thenReturn(Optional.empty());
  var executor=java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
  executor.schedule(()->{
   when(queue.claim(any(),any(),any())).thenReturn(Optional.of(new com.lakshya.queue.WorkQueue.Claim(950,20,1,3)));
   signal.bump();   // what enqueue() does when the owner approves
  },400,java.util.concurrent.TimeUnit.MILLISECONDS);
  long t0=System.nanoTime();
  var task=service.await("laptop",Duration.ofSeconds(10));
  long ms=(System.nanoTime()-t0)/1_000_000;
  executor.shutdownNow();
  assertEquals(20L,task.orElseThrow().applicationId());
  assertTrue(ms<1500,"handed over quickly, took "+ms+" ms");
  verify(queue,times(2)).claim(any(),any(),any());
 }
 @Test void waitingWithNothingToDoMakesOneCheckNotOnePerSecond() throws Exception{
  useSignal();
  when(queue.claim(any(),any(),any())).thenReturn(Optional.empty());
  long t0=System.nanoTime();
  assertTrue(service.await("laptop",Duration.ofMillis(1500)).isEmpty());
  long ms=(System.nanoTime()-t0)/1_000_000;
  assertTrue(ms>=1400,"waited the full time, took "+ms+" ms");
  verify(queue,times(1)).claim(any(),any(),any());
  assertTrue(service.await("laptop",Duration.ofMillis(300)).isEmpty());
  verify(queue,times(1)).claim(any(),any(),any());   // still nothing changed: no new database check
 }
 @Test void aRetryComingDueWakesTheWaiter() throws Exception{
  useSignal();
  when(queue.claim(any(),any(),any())).thenReturn(Optional.empty());
  assertTrue(service.await("laptop",Duration.ofMillis(50)).isEmpty());   // first check
  signal.wakeAt(java.time.Instant.now().plusMillis(300));               // a backoff ends soon
  assertTrue(service.await("laptop",Duration.ofMillis(1200)).isEmpty());
  verify(queue,times(2)).claim(any(),any(),any());
 }

 @Test void workersAreListedAndShownWaitingDuringALongPoll() throws Exception{
  when(queue.claim(any(),any(),any())).thenReturn(Optional.empty());
  when(queue.recent(AutoApplyService.KIND,"RUNNING",50)).thenReturn(List.of());
  service.next("github-actions-1");
  var executor=java.util.concurrent.Executors.newSingleThreadExecutor();
  var poll=executor.submit(()->service.await("laptop",Duration.ofMillis(800)));
  Thread.sleep(300);
  var during=service.workers();
  assertEquals("laptop",during.get(0).name());
  assertTrue(during.get(0).waiting(),"on a long poll right now");
  assertFalse(during.stream().filter(w->w.name().equals("github-actions-1")).findFirst().orElseThrow().waiting());
  poll.get();executor.shutdown();
  assertFalse(service.workers().get(0).waiting(),"the poll ended");
 }

 @Test void submittedOutcomeRecordsProofAndNotifies(){
  var r=approved(3,30,"https://jobs.lever.co/acme/abc");
  when(queue.running(AutoApplyService.KIND,3L)).thenReturn(Optional.of(77L));
  service.report(3L,new AutoApplyService.Report("SUBMITTED","Filled 8 fields",null,"Thank you for applying!"));
  assertEquals("SUBMITTED_AUTO",r.status);
  assertEquals("SUBMITTED",r.applyState);
  assertTrue(r.evidence.contains("Thank you for applying!"));
  var note=ArgumentCaptor.forClass(Notification.class);
  verify(notes).save(note.capture());
  assertEquals("Applied: Java Developer at Acme",note.getValue().title);
  verify(queue).complete(77L);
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
 @Test void failedIsRetriedWithBackoffAndNotifiesOnlyWhenDeadLettered(){
  var r=approved(6,60,"https://jobs.lever.co/acme/abc");
  when(queue.running(AutoApplyService.KIND,6L)).thenReturn(Optional.of(88L));
  when(queue.fail(eq(88L),anyString())).thenReturn("READY","DEAD");
  r.applyAttempts=1;
  service.report(6L,new AutoApplyService.Report("FAILED","Page took too long",null,null));
  verify(notes,never()).save(any());
  assertTrue(r.applyNote.contains("try again"));
  r.applyAttempts=3;
  service.report(6L,new AutoApplyService.Report("FAILED","Page took too long",null,null));
  verify(notes).save(argThat(n->n.title.startsWith("Couldn't apply")));
  verify(queue,never()).complete(anyLong());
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
  verify(queue).requeue(AutoApplyService.KIND,8L,0,3);
 }
}
