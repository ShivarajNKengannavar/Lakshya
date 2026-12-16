package com.jobpilot.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
class AutomaticDiscoveryServiceTest {
 @Test void rejectsUnsafeURLs(){
  assertFalse(AutomaticDiscoveryService.safeUrl("http://himalayas.app/jobs/test"));
  assertFalse(AutomaticDiscoveryService.safeUrl("https://himalayas.app.evil.test/jobs/test"));
  assertFalse(AutomaticDiscoveryService.safeUrl("javascript:alert(1)"));
  assertTrue(AutomaticDiscoveryService.safeUrl("https://himalayas.app/jobs/test"));
 }
 @Test void buildsQueriesFromProfile(){
  assertEquals(List.of("Java Developer","Software Engineer"),AutomaticDiscoveryService.keywords("Java Developer, Software Engineer"));
  assertEquals(List.of("Java Developer","Software Engineer"),AutomaticDiscoveryService.keywords(""));
  assertEquals(3,AutomaticDiscoveryService.keywords("Java, React, DevOps, Python").size());
 }
}
