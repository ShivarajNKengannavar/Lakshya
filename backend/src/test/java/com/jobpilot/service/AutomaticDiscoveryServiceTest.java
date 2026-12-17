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
  assertEquals(List.of("Java Developer","Software Engineer"),AutomaticDiscoveryService.keywords(""));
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
}
