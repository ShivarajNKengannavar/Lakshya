package com.jobpilot.service;

import com.jobpilot.entity.ApplicationRecord;
import com.jobpilot.entity.CandidateProfile;
import com.jobpilot.entity.JobListing;
import com.jobpilot.entity.Notification;
import com.jobpilot.repository.ApplicationRepository;
import com.jobpilot.repository.JobRepository;
import com.jobpilot.repository.NotificationRepository;
import com.jobpilot.repository.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ShortlistServiceTest {
 private static final List<String> ROLES=List.of("Java Developer","Software Engineer");
 private static final List<String> SKILLS=List.of("Java","Spring Boot","PostgreSQL","React","C++","Node.js");

 // ---------- matching rules ----------
 @Test void matchesRoleByKeyWordsAndExplainsWhy(){
  var m=ShortlistService.match("Junior Java Engineer","We use Java, Spring Boot and PostgreSQL daily.",ROLES,SKILLS,"ENTRY");
  assertNotNull(m);
  assertEquals("Role: Java Developer · Skills: Java, Spring Boot, PostgreSQL · Level: entry",m.reasons());
 }
 @Test void matchesExactRolePhrase(){
  assertNotNull(ShortlistService.match("Software Engineer I","Java and React on a small team.",ROLES,SKILLS,"ENTRY"));
 }
 @Test void rejectsSeniorTitlesForEntryLevelAndViceVersa(){
  assertNull(ShortlistService.match("Senior Java Developer","Java, Spring Boot",ROLES,SKILLS,"ENTRY"));
  assertNull(ShortlistService.match("Java Developer Intern","Java, Spring Boot",ROLES,SKILLS,"SENIOR"));
  assertNotNull(ShortlistService.match("Senior Java Developer","Java, Spring Boot",ROLES,SKILLS,"ANY"));
 }
 @Test void needsTwoSkillsAndWholeWords(){
  assertNull(ShortlistService.match("Java Developer","Only Java is mentioned here.",ROLES,SKILLS,"ENTRY"),"one skill is not enough");
  var m=ShortlistService.match("Backend Developer","We use Javascript and Spring Boot.",List.of("Backend Developer"),
    List.of("Java","Spring Boot","Javascript"),"ENTRY");
  assertNotNull(m);
  assertEquals(List.of("Spring Boot","Javascript"),m.skills(),"'Javascript' must not count as 'Java'");
  var tokens=ShortlistService.match("Java Developer","Experience with C++ and Node.js.",ROLES,SKILLS,"ENTRY");
  assertNotNull(tokens,"tech tokens with symbols and dots match");
  assertTrue(tokens.skills().containsAll(List.of("C++","Node.js")));
 }
 @Test void unrelatedTitlesDoNotMatch(){
  assertNull(ShortlistService.match("Sales Executive","Java Spring Boot PostgreSQL",ROLES,SKILLS,"ENTRY"));
  assertNull(ShortlistService.match("JavaScript Developer","Java, Spring Boot",List.of("Java Developer"),SKILLS,"ENTRY"),"java must be a whole word in the title");
 }
 @Test void worksWithoutSkillsListed(){
  assertNotNull(ShortlistService.match("Java Developer","anything",ROLES,List.of(),"ENTRY"));
 }

 // ---------- scan behaviour ----------
 private final JobRepository jobs=mock(JobRepository.class);
 private final ApplicationRepository apps=mock(ApplicationRepository.class);
 private final ProfileRepository profiles=mock(ProfileRepository.class);
 private final NotificationRepository notes=mock(NotificationRepository.class);

 private ShortlistService service(int max){
  var p=new CandidateProfile();p.roles="Java Developer";p.skills="Java, Spring Boot";p.experienceLevel="ENTRY";
  when(profiles.findById(1L)).thenReturn(Optional.of(p));
  when(apps.findByJobId(anyLong())).thenReturn(Optional.empty());
  return new ShortlistService(jobs,apps,profiles,notes,max);
 }
 private static JobListing job(long id,String title,String company,Instant updated){
  var j=new JobListing();j.id=id;j.title=title;j.company=company;j.description="Java and Spring Boot";j.updatedAt=updated;j.createdAt=updated;
  return j;
 }

 @Test void shortlistsMatchesOnceAndNotifiesOnce(){
  var now=Instant.now();
  when(jobs.findTop200ByEvaluatedFalseOrderByCreatedAtDesc()).thenReturn(List.of(
    job(1,"Java Developer","Acme",now),job(2,"Sales Lead","Acme",now),job(3,"Junior Java Developer","Globex",now)));
  var saved=new ArrayList<ApplicationRecord>();
  var s=service(10);
  when(apps.save(any())).thenAnswer(i->{saved.add(i.getArgument(0));return i.getArgument(0);});
  var result=s.scan(false);
  assertEquals(3,result.checked());
  assertEquals(2,result.shortlisted());
  assertTrue(saved.stream().allMatch(r->"READY_FOR_REVIEW".equals(r.status)&&"AUTO".equals(r.origin)&&r.matchReasons.startsWith("Role: Java Developer")));
  var note=ArgumentCaptor.forClass(Notification.class);
  verify(notes,times(1)).save(note.capture());
  assertEquals("2 new jobs are ready for your approval",note.getValue().title);
  assertEquals("Approvals",note.getValue().link);
  verify(jobs,times(3)).save(argThat(j->j.evaluated));
 }
 @Test void respectsDailyLimitAndLeavesTheRestForTomorrow(){
  var now=Instant.now();
  var s=service(10);
  when(apps.countByOriginAndCreatedAtAfter(eq("AUTO"),any())).thenReturn(9L);
  when(jobs.findTop200ByEvaluatedFalseOrderByCreatedAtDesc()).thenReturn(List.of(
    job(1,"Java Developer","A",now),job(2,"Java Developer","B",now),job(3,"Java Developer","C",now)));
  var result=s.scan(false);
  assertEquals(1,result.shortlisted());
  verify(jobs,times(1)).save(any());
 }
 @Test void stopsWhenLimitAlreadyReached(){
  var s=service(10);
  when(apps.countByOriginAndCreatedAtAfter(eq("AUTO"),any())).thenReturn(10L);
  var result=s.scan(false);
  assertEquals(0,result.checked());
  assertTrue(result.message().contains("limit"));
  verify(jobs,never()).findTop200ByEvaluatedFalseOrderByCreatedAtDesc();
 }
 @Test void skipsOldBacklogCompanyDuplicatesAndExistingRecords(){
  var now=Instant.now();
  var s=service(10);
  when(jobs.findTop200ByEvaluatedFalseOrderByCreatedAtDesc()).thenReturn(List.of(
    job(1,"Java Developer","Old Co",now.minus(Duration.ofDays(20))),
    job(2,"Java Developer","Busy Co",now),
    job(3,"Java Developer","Known Co",now)));
  when(apps.countActiveForCompanySince(eq("Busy Co"),any(),any())).thenReturn(1L);
  when(apps.findByJobId(3L)).thenReturn(Optional.of(new ApplicationRecord(3L)));
  var result=s.scan(false);
  assertEquals(3,result.checked());
  assertEquals(0,result.shortlisted());
  verify(apps,never()).save(any());
  verify(notes,never()).save(any());
 }
 @Test void needsRolesAndCanRescan(){
  var empty=new CandidateProfile();empty.roles="";
  when(profiles.findById(1L)).thenReturn(Optional.of(empty));
  var result=new ShortlistService(jobs,apps,profiles,notes,10).scan(true);
  assertTrue(result.message().contains("target roles"));
  verify(jobs,never()).resetEvaluatedSince(any());
  service(10).scan(true);
  verify(jobs).resetEvaluatedSince(any());
 }
}
