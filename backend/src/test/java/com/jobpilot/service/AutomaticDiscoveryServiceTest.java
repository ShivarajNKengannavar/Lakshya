package com.jobpilot.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import java.time.*;
import com.jobpilot.entity.DiscoveryState;
class AutomaticDiscoveryServiceTest {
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
