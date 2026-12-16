package com.jobpilot.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DiscoveryServiceTest {
 @Test void rejectsUnsafeJobLinks() {
  assertFalse(DiscoveryService.allowedApplyUrl("http://jobs.lever.co/company/id"));
  assertFalse(DiscoveryService.allowedApplyUrl("https://jobs.lever.co.evil.example/id"));
  assertFalse(DiscoveryService.allowedApplyUrl("https://example.com/redirect"));
  assertFalse(DiscoveryService.allowedApplyUrl("javascript:alert(1)"));
  assertFalse(DiscoveryService.allowedApplyUrl(""));
 }
 @Test void acceptsOfficialJobLinks() {
  assertTrue(DiscoveryService.allowedApplyUrl("https://jobs.lever.co/company/id"));
  assertTrue(DiscoveryService.allowedApplyUrl("https://job-boards.greenhouse.io/company/jobs/id"));
  assertTrue(DiscoveryService.allowedApplyUrl("https://boards.greenhouse.io/company/jobs/id"));
 }
 @Test void trimsTextSafely() {
  assertEquals("abc",DiscoveryService.trim(" abcde ",3));
  assertEquals("",DiscoveryService.trim(null,10));
 }
}
