package com.lakshya.service;

import com.lakshya.entity.ApplicationRecord;
import com.lakshya.entity.CandidateProfile;
import com.lakshya.entity.JobListing;
import com.lakshya.entity.Notification;
import com.lakshya.repository.ApplicationRepository;
import com.lakshya.repository.JobRepository;
import com.lakshya.repository.NotificationRepository;
import com.lakshya.repository.ProfileRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Autopilot shortlist: checks each new listing against the owner's profile once and moves good matches to
 * READY_FOR_REVIEW with plain-language reasons. Nothing is applied for; the owner approves every item.
 *
 * Rules: the title matches a target role (exact phrase, or all of its specific words); at least two profile skills
 * (or all, if fewer are listed) appear in the listing; the title's seniority does not contradict the chosen level.
 * Guards: one record per job, one active application per company, a daily limit, and only listings from the last
 * 14 days (older backlog is marked checked without being shortlisted).
 */
@Service
public class ShortlistService {
 public static final Set<String> ACTIVE=Set.of("READY_FOR_REVIEW","APPROVED","OPENED_EXTERNALLY","SUBMITTED_SELF_REPORTED","SUBMITTED_AUTO","INTERVIEW");
 static final Duration RECENT=Duration.ofDays(14);
 static final Duration COMPANY_COOLDOWN=Duration.ofDays(30);
 private static final Set<String> GENERIC=Set.of("developer","engineer","engineering","software","senior","junior","intern","internship",
   "trainee","associate","graduate","entry","level","i","ii","iii","iv","the","and","of","for","a","an","sde","specialist","lead","staff","principal");
 private static final List<String> SENIOR_WORDS=List.of("senior","sr","staff","lead","principal","manager","director","head","architect","vp");
 private static final List<String> ENTRY_WORDS=List.of("intern","internship","junior","jr","graduate","entry","trainee","fresher","associate","apprentice");

 private final JobRepository jobs;
 private final ApplicationRepository apps;
 private final ProfileRepository profiles;
 private final NotificationRepository notifications;
 private final int maxPerDay;

 public ShortlistService(JobRepository jobs,ApplicationRepository apps,ProfileRepository profiles,NotificationRepository notifications,
   @Value("${lakshya.autopilot.max-per-day:10}") int maxPerDay){
  this.jobs=jobs;this.apps=apps;this.profiles=profiles;this.notifications=notifications;this.maxPerDay=Math.max(0,maxPerDay);
 }

 public record ScanResult(int checked,int shortlisted,String message){}
 public record Match(String role,List<String> skills,String level){
  public String reasons(){
   StringBuilder s=new StringBuilder("Role: ").append(role);
   if(!skills.isEmpty())s.append(" · Skills: ").append(String.join(", ",skills));
   s.append(" · Level: ").append(switch(level){case "ENTRY"->"entry";case "SENIOR"->"senior";default->"not stated";});
   return s.length()>600?s.substring(0,600):s.toString();
  }
 }

 /** Checks unchecked listings. With rescan=true, recent listings are checked again (after profile edits). */
 public synchronized ScanResult scan(boolean rescan){
  CandidateProfile profile=profiles.findById(CandidateProfile.OWNER_ID).orElseGet(CandidateProfile::new);
  List<String> roles=splitList(profile.roles,60,5);
  List<String> skills=splitList(profile.skills,40,40);
  if(roles.isEmpty())return new ScanResult(0,0,"Add your target roles in Profile so Lakshya can shortlist jobs for you.");
  Instant now=Instant.now();
  if(rescan)jobs.resetEvaluatedSince(now.minus(RECENT));
  Instant startOfToday=LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant();
  int budget=(int)Math.max(0,maxPerDay-apps.countByOriginAndCreatedAtAfter("AUTO",startOfToday));
  if(budget==0)return new ScanResult(0,0,"Today's limit of "+maxPerDay+" shortlisted jobs is reached. New matches will be added tomorrow.");

  int checked=0,shortlisted=0;
  List<String> picked=new ArrayList<>();
  // Jobs Lakshya can auto-apply to first: when a feed and the company's own board list the same job, the
  // auto-apply copy wins and the one-application-per-company rule skips the other.
  List<JobListing> batch=new ArrayList<>(jobs.findTop200ByEvaluatedFalseOrderByCreatedAtDesc());
  batch.sort(Comparator.comparing((JobListing j)->!AtsLinks.supported(j.url)));
  for(JobListing job:batch){
   if(shortlisted>=budget)break; // leave the rest unchecked for the next day
   checked++;
   job.evaluated=true;
   jobs.save(job);
   Instant seen=job.updatedAt!=null?job.updatedAt:job.createdAt;
   if(seen==null||seen.isBefore(now.minus(RECENT)))continue;
   Match match=match(job.title,job.description,roles,skills,profile.experienceLevel);
   if(match==null||apps.findByJobId(job.id).isPresent())continue;
   if(apps.countActiveForCompanySince(job.company,ACTIVE,now.minus(COMPANY_COOLDOWN))>0)continue;
   ApplicationRecord record=new ApplicationRecord(job.id);
   record.status="READY_FOR_REVIEW";record.origin="AUTO";record.matchReasons=match.reasons();
   record.createdAt=now;record.updatedAt=now;
   apps.save(record);
   shortlisted++;
   if(picked.size()<3)picked.add(job.title+" at "+job.company);
  }
  if(shortlisted>0){
   String title=shortlisted==1?"1 new job is ready for your approval":shortlisted+" new jobs are ready for your approval";
   String body=String.join(" · ",picked)+(shortlisted>picked.size()?" and more":"");
   notifications.save(new Notification("APPROVALS_READY",title,body.length()>600?body.substring(0,600):body,"Approvals"));
  }
  String message=shortlisted>0?shortlisted+" new match"+(shortlisted==1?"":"es")+" waiting for your approval."
    :checked==0?"No new listings to check. Run discovery to find more."
    :"Checked "+checked+" listing"+(checked==1?"":"s")+"; none matched your profile closely enough.";
  return new ScanResult(checked,shortlisted,message);
 }

 /** Returns why a listing fits the profile, or null if it does not. */
 static Match match(String title,String description,List<String> roles,List<String> skills,String level){
  String t=" "+normalize(title)+" ";
  String text=" "+normalize((title==null?"":title)+" "+(description==null?"":description))+" ";
  String role=null;
  for(String candidate:roles){
   String r=normalize(candidate);
   if(r.isBlank())continue;
   if(t.contains(" "+r+" ")){role=candidate;break;}
   List<String> core=Arrays.stream(r.split(" ")).filter(w->!GENERIC.contains(w)).toList();
   if(!core.isEmpty()&&core.stream().allMatch(w->t.contains(" "+w+" "))){role=candidate;break;}
  }
  if(role==null)return null;
  String titleLevel=levelOf(t);
  String wanted=level==null||level.isBlank()?"ENTRY":level.toUpperCase(Locale.ROOT);
  if("ENTRY".equals(wanted)&&"SENIOR".equals(titleLevel))return null;
  if("SENIOR".equals(wanted)&&"ENTRY".equals(titleLevel))return null;
  if("MID".equals(wanted)&&(t.contains(" intern ")||t.contains(" internship ")))return null;
  List<String> found=new ArrayList<>();
  for(String skill:skills){
   String s=normalize(skill);
   if(!s.isBlank()&&text.contains(" "+s+" "))found.add(skill.strip());
  }
  if(found.size()<Math.min(2,skills.size()))return null;
  return new Match(role.strip(),found.size()>5?List.copyOf(found.subList(0,5)):List.copyOf(found),titleLevel);
 }

 static String levelOf(String paddedTitle){
  for(String w:SENIOR_WORDS)if(paddedTitle.contains(" "+w+" "))return "SENIOR";
  for(String w:ENTRY_WORDS)if(paddedTitle.contains(" "+w+" "))return "ENTRY";
  return "UNSPECIFIED";
 }

 /** Lower-case words; keeps tech tokens like c++, c#, node.js, .net; drops sentence-ending dots. */
 static String normalize(String value){
  if(value==null)return "";
  String s=value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9+#.]+"," ");
  s=s.replaceAll("\\.(?=\\s|$)"," ");
  return s.replaceAll("\\s+"," ").strip();
 }

 static List<String> splitList(String value,int maxLength,int maxItems){
  LinkedHashSet<String> items=new LinkedHashSet<>();
  if(value!=null)for(String part:value.split("[,;\\n]")){
   String item=part.strip();
   if(item.length()>=1&&item.length()<=maxLength&&items.size()<maxItems)items.add(item);
  }
  return List.copyOf(items);
 }
}
