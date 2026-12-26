package com.lakshya.service;

import com.lakshya.entity.*;
import com.lakshya.repository.*;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Auto-apply on top of the work queue (com.lakshya.queue.WorkQueue). Approving a job on a supported application page
 * (Greenhouse, Lever, Ashby, Workable, Recruitee) queues it; workers (the browser extension, the cloud worker) claim one
 * at a time with everything needed to fill the form, under a lease they can extend. Failures are retried with backoff
 * and dead-lettered after the last attempt.
 * The extension reports the outcome; every outcome that needs the owner creates a notification.
 * Modes: OFF (nothing handed out), PRACTICE (fill, never submit), AUTO_SUBMIT (fill and submit when nothing needs the owner).
 */
@Service
public class AutoApplyService {
 public static final Set<String> MODES=Set.of("OFF","PRACTICE","AUTO_SUBMIT");
 public static final Set<String> OUTCOMES=Set.of("SUBMITTED","REVIEW","NEEDS_YOU","FAILED");
 static final int MAX_ATTEMPTS=3;
 static final Duration LEASE=Duration.ofMinutes(10);
 /** Queue kind for auto-apply work (table work_item). */
 public static final String KIND="AUTO_APPLY";

 private final ApplicationRepository apps;
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final SavedAnswerRepository answers;
 private final ResumeService resumes;
 private final NotificationRepository notifications;
 private final com.lakshya.queue.WorkQueue queue;
 public AutoApplyService(ApplicationRepository apps,JobRepository jobs,ProfileRepository profiles,SavedAnswerRepository answers,
   ResumeService resumes,NotificationRepository notifications,com.lakshya.queue.WorkQueue queue){
  this.apps=apps;this.jobs=jobs;this.profiles=profiles;this.answers=answers;this.resumes=resumes;this.notifications=notifications;
  this.queue=queue;
 }

 public record Fill(String firstName,String lastName,String fullName,String email,String phone,String location,
   String linkedinUrl,String githubUrl,String portfolioUrl,String workAuthorization,String noticePeriod,
   String expectedSalary,String relocation,String yearsExperience,String country){}
 public record AnswerItem(String question,String keywords,String answer){}
 public record Task(Long applicationId,String mode,String url,String title,String company,Fill fill,List<AnswerItem> answers,
   String resumeFilename,boolean resumeAvailable,Long resumeId,String resumeLabel){}
 public record Report(String outcome,String message,List<String> unanswered,String confirmation){}

 public static boolean supported(String url){
  return AtsLinks.supported(url);   // Greenhouse, Lever, Ashby, Workable, SmartRecruiters, Recruitee
 }

 public String mode(){return profile().autoApplyMode==null?"PRACTICE":profile().autoApplyMode;}
 public String setMode(String mode){
  String m=mode==null?"":mode.strip().toUpperCase(Locale.ROOT);
  if(!MODES.contains(m))throw new IllegalArgumentException("Mode must be OFF, PRACTICE or AUTO_SUBMIT.");
  CandidateProfile p=profile();p.autoApplyMode=m;profiles.save(p);
  queue.publish(KIND,null);   // waiting workers re-check (e.g. after switching from OFF), on every instance
  return m;
 }

 public Optional<Task> next(){return next("worker");}

 /** A worker that asked for work recently: waiting now (on a long poll) and/or filling an application. */
 public record WorkerView(String name,Instant lastSeen,boolean waiting,Long fillingApplicationId){}
 private final Map<String,Instant> seen=new java.util.concurrent.ConcurrentHashMap<>();
 private final Map<String,java.util.concurrent.atomic.AtomicInteger> waits=new java.util.concurrent.ConcurrentHashMap<>();
 private void saw(String worker){seen.put(worker,Instant.now());}
 /** Workers seen in the last 24 hours, most recent first (kept in memory; a restart starts the list afresh). */
 public List<WorkerView> workers(){
  Instant cutoff=Instant.now().minus(Duration.ofHours(24));
  seen.entrySet().removeIf(e->e.getValue().isBefore(cutoff));
  Map<String,Long> filling=new HashMap<>();
  for(com.lakshya.queue.WorkQueue.Item i:queue.recent(KIND,"RUNNING",50))if(i.leaseOwner()!=null)filling.put(i.leaseOwner(),i.refId());
  List<WorkerView> out=new ArrayList<>();
  for(Map.Entry<String,Instant> e:seen.entrySet()){
   var w=waits.get(e.getKey());
   out.add(new WorkerView(e.getKey(),e.getValue(),w!=null&&w.get()>0,filling.get(e.getKey())));
  }
  out.sort(Comparator.comparing(WorkerView::lastSeen).reversed());
  return out;
 }

 /** Longest a waiting worker goes without one database check, as a safety net. */
 static final Duration IDLE_CHECK=Duration.ofMinutes(10);
 private volatile long checkedVersion=-1;
 private volatile Instant lastCheck=Instant.EPOCH;

 /**
  * Long poll: the next task, waiting up to {@code wait} for one. While nothing changes, waiting costs no database
  * queries (the free database can sleep); approving a job, a retry coming due, an expired lease or a mode change wakes
  * the waiters at once, and they check at least every {@link #IDLE_CHECK}.
  */
 public Optional<Task> await(String worker,Duration wait) throws InterruptedException {
  var counter=waits.computeIfAbsent(worker,k->new java.util.concurrent.atomic.AtomicInteger());
  counter.incrementAndGet();
  try{return awaitTask(worker,wait);}
  finally{counter.decrementAndGet();saw(worker);}
 }
 private Optional<Task> awaitTask(String worker,Duration wait) throws InterruptedException {
  Instant deadline=Instant.now().plus(wait);
  com.lakshya.queue.WorkQueue.Signal signal=queue.signal(KIND);
  while(true){
   long seen=signal.version();
   Instant now=Instant.now();
   boolean check=seen!=checkedVersion|signal.due(now)|!now.isBefore(lastCheck.plus(IDLE_CHECK));
   if(check){
    Optional<Task> task=next(worker);
    if(task.isPresent())return task;
    checkedVersion=seen;lastCheck=Instant.now();
   }
   if(!Instant.now().isBefore(deadline))return Optional.empty();
   Instant until=deadline.isBefore(lastCheck.plus(IDLE_CHECK))?deadline:lastCheck.plus(IDLE_CHECK);
   signal.await(seen,until);
  }
 }

 /**
  * Next approved application to fill, claimed from the work queue for this worker under a 10-minute lease (the worker
  * can extend it with {@link #heartbeat}). Any number of workers can ask at once; each application goes to one of
  * them. Empty when nothing is due or the mode is OFF.
  */
 public Optional<Task> next(String worker){
  if(worker!=null&&!worker.isBlank())saw(worker);
  String mode=mode();
  if("OFF".equals(mode))return Optional.empty();
  sweep();
  for(int guard=0;guard<25;guard++){
   Optional<com.lakshya.queue.WorkQueue.Claim> claim=queue.claim(KIND,worker==null||worker.isBlank()?"worker":worker,LEASE);
   if(claim.isEmpty())return Optional.empty();
   long itemId=claim.get().id();
   ApplicationRecord r=apps.findById(claim.get().refId()).orElse(null);
   if(r==null||!"APPROVED".equals(r.status)){queue.cancelItem(itemId,"The job is no longer approved.");continue;}
   Optional<JobListing> job=jobs.findById(r.jobId);
   if(job.isEmpty()||!supported(job.get().url)){queue.cancelItem(itemId,"Not an application site Lakshya can fill.");continue;}
   Instant now=Instant.now();
   r.applyState="FILLING";r.applyAttempts=claim.get().attempts();r.leaseUntil=now.plus(LEASE);
   apps.save(r);
   JobListing j=job.get();
   CandidateProfile p=profile();
   Optional<ResumeService.Choice> choice=resumes.resolve(r,j);
   Optional<ResumeService.Download> file=choice.flatMap(c->resumes.file(c.id()));
   r.resumeUsed=choice.map(ResumeService.Choice::label).orElse(null);
   apps.save(r);
   return Optional.of(new Task(r.id,mode,j.url,j.title,j.company,fill(p),
     answers.findAllByOrderByUpdatedAtDesc().stream().map(a->new AnswerItem(a.question,a.keywords,a.answer)).toList(),
     file.map(ResumeService.Download::filename).orElse(""),file.isPresent(),
     choice.map(ResumeService.Choice::id).orElse(null),choice.map(ResumeService.Choice::label).orElse(null)));
  }
  return Optional.empty();
 }

 /**
  * Queues approved applications that are waiting but have no live queue item: approvals made before the queue existed,
  * or ones that missed the approve hook. Enqueueing is idempotent, so this is safe to run on every claim.
  */
 void sweep(){
  for(ApplicationRecord r:apps.findByStatusInOrderByUpdatedAtDesc(List.of("APPROVED")))
   if(waiting(r))jobs.findById(r.jobId).filter(j->supported(j.url)).ifPresent(j->queue.enqueue(KIND,r.id,0,MAX_ATTEMPTS,r.applyAttempts));
 }
 /** Still to be filled: never started, or failed with attempts left (finished outcomes are never queued again). */
 static boolean waiting(ApplicationRecord r){
  if(r.applyAttempts>=MAX_ATTEMPTS)return false;
  return r.applyState==null||"FAILED".equals(r.applyState)||"FILLING".equals(r.applyState);
 }
 /** Called when the owner approves a job: queue it at once if Lakshya can fill its form. */
 public void enqueue(ApplicationRecord r){
  if(r==null||r.id==null||!"APPROVED".equals(r.status))return;
  jobs.findById(r.jobId).filter(j->supported(j.url)).ifPresent(j->queue.enqueue(KIND,r.id,0,MAX_ATTEMPTS,r.applyAttempts));
 }
 /** Called when the job leaves APPROVED (skipped, or applied to by hand): drop any queued work. */
 public void cancel(Long applicationId,String reason){if(applicationId!=null)queue.cancel(KIND,applicationId,reason);}
 /** A worker still filling this application extends its lease. False when the lease was lost. */
 public boolean heartbeat(Long applicationId){
  boolean ok=queue.heartbeat(KIND,applicationId,LEASE);
  if(ok)apps.findById(applicationId).ifPresent(r->{r.leaseUntil=Instant.now().plus(LEASE);apps.save(r);});
  return ok;
 }

 public ApplicationRecord report(Long id,Report report){
  String outcome=report.outcome()==null?"":report.outcome().strip().toUpperCase(Locale.ROOT);
  if(!OUTCOMES.contains(outcome))throw new IllegalArgumentException("Unknown outcome.");
  ApplicationRecord r=apps.findById(id).orElseThrow(()->new NoSuchElementException("Application not found."));
  if(!"APPROVED".equals(r.status))throw new IllegalStateException("This application is no longer approved.");
  if("SUBMITTED".equals(outcome)&&"PRACTICE".equals(mode()))throw new IllegalStateException("Practice mode never submits.");
  JobListing j=jobs.findById(r.jobId).orElse(null);
  String what=j==null?"this job":j.title+" at "+j.company;
  List<String> unanswered=report.unanswered()==null?List.of():report.unanswered().stream()
    .filter(Objects::nonNull).map(String::strip).filter(s->!s.isEmpty()).limit(8).map(s->cap(s,120)).toList();
  String message=cap(report.message()==null?"":report.message().strip(),400);
  Instant now=Instant.now();
  r.leaseUntil=null;r.updatedAt=now;
  Optional<Long> item=queue.running(KIND,id);
  if(!"FAILED".equals(outcome))item.ifPresent(queue::complete);
  switch(outcome){
   case "SUBMITTED"->{
    r.status="SUBMITTED_AUTO";r.applyState="SUBMITTED";
    r.evidence=cap("Auto-submitted "+now+"."+(r.resumeUsed==null?"":" Résumé sent: "+r.resumeUsed+".")+" "
      +(report.confirmation()==null?"":report.confirmation().strip()),1800);
    r.applyNote="Submitted automatically.";
    notify("APPLIED","Applied: "+what,"The employer confirmed receipt. Proof is saved in Applications.","Applications");
   }
   case "REVIEW"->{
    r.applyState="REVIEW";r.applyNote=cap(message.isEmpty()?"Form filled in a browser tab. Check it and submit it yourself.":message,1000);
    notify("REVIEW_READY","Ready for your check: "+what,r.applyNote,"Approvals");
   }
   case "NEEDS_YOU"->{
    r.applyState="NEEDS_YOU";
    r.applyNote=cap((unanswered.isEmpty()?message:"Needs your answer: "+String.join("; ",unanswered)),1000);
    notify("NEEDS_YOU","Needs you: "+what,r.applyNote,"Approvals");
   }
   default->{ // FAILED: retried after a backoff, or dead-lettered after the last attempt
    String next=item.map(i->queue.fail(i,message.isEmpty()?"Auto-apply could not finish.":message)).orElse(r.applyAttempts>=MAX_ATTEMPTS?"DEAD":"READY");
    boolean last="DEAD".equals(next)||r.applyAttempts>=MAX_ATTEMPTS;
    r.applyState="FAILED";
    r.applyNote=cap((message.isEmpty()?"Auto-apply could not finish.":message)+(last?"":" Lakshya will try again in a few minutes."),1000);
    if(last)notify("APPLY_FAILED","Couldn't apply to "+what,r.applyNote+" Open it and apply yourself.","Approvals");
   }
  }
  return apps.save(r);
 }

 /** Owner action: clear the state so the extension tries again. */
 public ApplicationRecord retry(Long id){
  ApplicationRecord r=apps.findById(id).orElseThrow(()->new NoSuchElementException("Application not found."));
  if(!"APPROVED".equals(r.status))throw new IllegalStateException("Only approved applications can be retried.");
  r.applyState=null;r.applyAttempts=0;r.applyNote=null;r.leaseUntil=null;r.updatedAt=Instant.now();
  ApplicationRecord saved=apps.save(r);
  queue.requeue(KIND,id,0,MAX_ATTEMPTS);
  return saved;
 }

 static Fill fill(CandidateProfile p){
  String name=s(p.name);
  int space=name.indexOf(' ');
  String first=space<0?name:name.substring(0,space),last=space<0?"":name.substring(space+1).strip();
  return new Fill(first,last,name,s(p.email),s(p.phone),s(p.location),s(p.linkedinUrl),s(p.githubUrl),s(p.portfolioUrl),
    s(p.workAuthorization),s(p.noticePeriod),s(p.expectedSalary),s(p.relocation),s(p.yearsExperience),country(p.discoveryCountry));
 }
 /** "IN" -> "India"; blank when not set. Used for country selects next to phone numbers. */
 static String country(String code){
  String c=s(code).toUpperCase(Locale.ROOT);
  return c.matches("[A-Z]{2}")?Locale.of("",c).getDisplayCountry(Locale.ENGLISH):"";
 }
 private void notify(String type,String title,String body,String link){
  notifications.save(new Notification(type,cap(title,160),cap(body,600),link));
 }
 private CandidateProfile profile(){return profiles.findById(CandidateProfile.OWNER_ID).orElseGet(CandidateProfile::new);}
 private static String s(String v){return v==null?"":v.strip();}
 static String cap(String v,int max){return v.length()>max?v.substring(0,max):v;}
}
