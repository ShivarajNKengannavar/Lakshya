package com.lakshya.service;

import com.lakshya.entity.*;
import com.lakshya.repository.*;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Auto-apply queue for the browser extension. Approved applications on supported company application pages
 * (Greenhouse, Lever) are handed out one at a time with everything needed to fill the form, under a short lease.
 * The extension reports the outcome; every outcome that needs the owner creates a notification.
 * Modes: OFF (nothing handed out), PRACTICE (fill, never submit), AUTO_SUBMIT (fill and submit when nothing needs the owner).
 */
@Service
public class AutoApplyService {
 public static final Set<String> MODES=Set.of("OFF","PRACTICE","AUTO_SUBMIT");
 public static final Set<String> OUTCOMES=Set.of("SUBMITTED","REVIEW","NEEDS_YOU","FAILED");
 static final int MAX_ATTEMPTS=3;
 static final Duration LEASE=Duration.ofMinutes(10);
 private static final Set<String> HOSTS=Set.of("boards.greenhouse.io","job-boards.greenhouse.io","jobs.lever.co","jobs.eu.lever.co");

 private final ApplicationRepository apps;
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final SavedAnswerRepository answers;
 private final ResumeService resumes;
 private final NotificationRepository notifications;
 public AutoApplyService(ApplicationRepository apps,JobRepository jobs,ProfileRepository profiles,SavedAnswerRepository answers,
   ResumeService resumes,NotificationRepository notifications){
  this.apps=apps;this.jobs=jobs;this.profiles=profiles;this.answers=answers;this.resumes=resumes;this.notifications=notifications;
 }

 public record Fill(String firstName,String lastName,String fullName,String email,String phone,String location,
   String linkedinUrl,String githubUrl,String portfolioUrl,String workAuthorization,String noticePeriod,
   String expectedSalary,String relocation,String yearsExperience,String country){}
 public record AnswerItem(String question,String keywords,String answer){}
 public record Task(Long applicationId,String mode,String url,String title,String company,Fill fill,List<AnswerItem> answers,
   String resumeFilename,boolean resumeAvailable,Long resumeId,String resumeLabel){}
 public record Report(String outcome,String message,List<String> unanswered,String confirmation){}

 public static boolean supported(String url){
  try{
   URI u=URI.create(url);
   return "https".equalsIgnoreCase(u.getScheme())&&u.getHost()!=null&&HOSTS.contains(u.getHost().toLowerCase(Locale.ROOT));
  }catch(Exception e){return false;}
 }

 public String mode(){return profile().autoApplyMode==null?"PRACTICE":profile().autoApplyMode;}
 public String setMode(String mode){
  String m=mode==null?"":mode.strip().toUpperCase(Locale.ROOT);
  if(!MODES.contains(m))throw new IllegalArgumentException("Mode must be OFF, PRACTICE or AUTO_SUBMIT.");
  CandidateProfile p=profile();p.autoApplyMode=m;profiles.save(p);
  return m;
 }

 /** Next approved application to fill, leased for 10 minutes; empty when nothing is due or the mode is OFF. */
 public synchronized Optional<Task> next(){
  String mode=mode();
  if("OFF".equals(mode))return Optional.empty();
  Instant now=Instant.now();
  for(ApplicationRecord r:apps.findByStatusInOrderByUpdatedAtDesc(List.of("APPROVED"))){
   if(!due(r,now))continue;
   Optional<JobListing> job=jobs.findById(r.jobId);
   if(job.isEmpty()||!supported(job.get().url))continue;
   r.applyState="FILLING";r.applyAttempts++;r.leaseUntil=now.plus(LEASE);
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

 static boolean due(ApplicationRecord r,Instant now){
  if(r.applyAttempts>=MAX_ATTEMPTS)return false;
  String s=r.applyState;
  if(s==null||"FAILED".equals(s))return true;
  return "FILLING".equals(s)&&(r.leaseUntil==null||r.leaseUntil.isBefore(now)); // abandoned lease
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
   default->{ // FAILED
    r.applyState="FAILED";r.applyNote=cap(message.isEmpty()?"Auto-apply could not finish.":message,1000);
    if(r.applyAttempts>=MAX_ATTEMPTS)notify("APPLY_FAILED","Couldn't apply to "+what,r.applyNote+" Open it and apply yourself.","Approvals");
   }
  }
  return apps.save(r);
 }

 /** Owner action: clear the state so the extension tries again. */
 public ApplicationRecord retry(Long id){
  ApplicationRecord r=apps.findById(id).orElseThrow(()->new NoSuchElementException("Application not found."));
  if(!"APPROVED".equals(r.status))throw new IllegalStateException("Only approved applications can be retried.");
  r.applyState=null;r.applyAttempts=0;r.applyNote=null;r.leaseUntil=null;r.updatedAt=Instant.now();
  return apps.save(r);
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
