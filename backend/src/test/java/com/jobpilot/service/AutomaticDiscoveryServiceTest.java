package com.jobpilot.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import java.time.*;
import com.jobpilot.entity.DiscoveryState;
import com.jobpilot.entity.JobListing;
import com.jobpilot.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
class AutomaticDiscoveryServiceTest {
 private static final String FEED="""
  [{"guid":"g1","title":"QA &amp; Automation Engineer","companyName":"Velocix R&amp;D","applicationLink":"https://example.com/1",
    "seniority":["Entry-level"],"description":"<p>Join the R&amp;D team</p>"},
   {"guid":"g2","title":"Senior Architect","companyName":"Acme","applicationLink":"https://example.com/2","seniority":["Senior"]},
   {"guid":"g3","title":"Graduate SDE","companyName":"Acme","applicationLink":"https://example.com/3","seniority":["Entry-level"]}]
  """;
 private final JobRepository jobs=mock(JobRepository.class);
 private final AutomaticDiscoveryService service=new AutomaticDiscoveryService(jobs,mock(ProfileRepository.class),mock(DiscoveryStateRepository.class));

 @Test void importsEachListingOncePerRunEvenWhenSeveralRolesMatch() throws Exception {
  when(jobs.findBySourceAndExternalId(anyString(),anyString())).thenReturn(Optional.empty());
  var feed=new ObjectMapper().readTree(FEED);
  Set<String> seen=new HashSet<>();
  assertEquals(2,service.importItems(feed,"ENTRY",seen,120),"first role: g1 and g3 (g2 is senior)");
  assertEquals(0,service.importItems(feed,"ENTRY",seen,120),"second role returns the same jobs: nothing new");
  verify(jobs,times(2)).save(any());
 }
 @Test void storesCleanTextAndRespectsBudget() throws Exception {
  when(jobs.findBySourceAndExternalId(anyString(),anyString())).thenReturn(Optional.empty());
  var saved=new ArrayList<JobListing>();
  when(jobs.save(any())).thenAnswer(i->{saved.add(i.getArgument(0));return i.getArgument(0);});
  assertEquals(1,service.importItems(new ObjectMapper().readTree(FEED),"ANY",new HashSet<>(),1),"budget caps imports");
  assertEquals("QA & Automation Engineer",saved.getFirst().title);
  assertEquals("Velocix R&D",saved.getFirst().company);
  assertEquals("Join the R&D team",saved.getFirst().description);
 }
 @Test void rejectsUnsafeURLs(){
  assertFalse(AutomaticDiscoveryService.safeUrl("http://himalayas.app/jobs/test"));
  assertFalse(AutomaticDiscoveryService.safeUrl("https://127.0.0.1/jobs/test"));
  assertFalse(AutomaticDiscoveryService.safeUrl("javascript:alert(1)"));
  assertTrue(AutomaticDiscoveryService.safeUrl("https://himalayas.app/jobs/test"));
 }
 @Test void buildsQueriesFromProfile(){
  assertEquals(List.of("Java Developer","Software Engineer"),AutomaticDiscoveryService.keywords("Java Developer, Software Engineer"));
  assertEquals(List.of(),AutomaticDiscoveryService.keywords(""),"no hard-coded fallback roles");
  assertEquals(List.of(),AutomaticDiscoveryService.keywords(null));
  assertEquals(3,AutomaticDiscoveryService.keywords("Java, React, DevOps, Python").size());
 }
 @Test void skipsOnlyRecentIdenticalQueries(){
  Instant now=Instant.parse("2026-12-17T12:00:00Z");
  DiscoveryState s=new DiscoveryState();
  assertFalse(AutomaticDiscoveryService.shouldSkip(s,"java developer",now),"never run");
  s.lastSuccess=now.minus(Duration.ofHours(2));s.lastQuery="java developer";
  assertTrue(AutomaticDiscoveryService.shouldSkip(s,"java developer",now),"same roles, recent");
  assertFalse(AutomaticDiscoveryService.shouldSkip(s,"react developer",now),"roles changed");
  s.lastSuccess=now.minus(Duration.ofHours(24));
  assertFalse(AutomaticDiscoveryService.shouldSkip(s,"java developer",now),"older than a day");
 }
 @Test void normalisesCountryAndLevel(){
  assertEquals("IN",AutomaticDiscoveryService.country(" in "));
  assertEquals("",AutomaticDiscoveryService.country(""),"blank means worldwide");
  assertEquals("",AutomaticDiscoveryService.country("IND"));
  assertEquals("MID",AutomaticDiscoveryService.level("mid"));
  assertEquals("ENTRY",AutomaticDiscoveryService.level("bogus"));
 }
 @Test void filtersBySeniority(){
  var entry=List.of("Entry-level");var senior=List.of("Senior","Manager");
  assertTrue(AutomaticDiscoveryService.levelMatches("ENTRY",entry));
  assertFalse(AutomaticDiscoveryService.levelMatches("ENTRY",senior));
  assertTrue(AutomaticDiscoveryService.levelMatches("SENIOR",senior));
  assertFalse(AutomaticDiscoveryService.levelMatches("MID",entry));
  assertTrue(AutomaticDiscoveryService.levelMatches("ANY",senior));
  assertTrue(AutomaticDiscoveryService.levelMatches("SENIOR",List.of()),"untagged listings are kept");
 }
}
