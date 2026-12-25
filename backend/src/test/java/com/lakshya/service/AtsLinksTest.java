package com.lakshya.service;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class AtsLinksTest {
 @Test void recognisesTheSixApplicationSystems(){
  for(String url:List.of(
    "https://boards.greenhouse.io/acme/jobs/123","https://job-boards.greenhouse.io/acme/jobs/123",
    "https://jobs.lever.co/acme/1b2c","https://jobs.eu.lever.co/acme/1b2c",
    "https://jobs.ashbyhq.com/ramp/a6f959cb-1076-40d5-bfd1-7293cc77826b",
    "https://apply.workable.com/j/DF694D45CA","https://apply.workable.com/blueground/j/DF694D45CA/",
    "https://bunq.recruitee.com/o/branch-manager-france"))
   assertTrue(AtsLinks.supported(url)&&AtsLinks.known(url),url);
 }
 @Test void smartRecruitersIsReadButLeftToYou(){
  String url="https://jobs.smartrecruiters.com/BoschGroup/744000168660021";
  assertTrue(AtsLinks.known(url),"its boards are read");
  assertFalse(AtsLinks.supported(url),"its forms sit behind a bot check, so they are Apply yourself");
  assertFalse(AtsLinks.known("https://www.linkedin.com/jobs/view/1"));
 }
 @Test void refusesLookalikesAndJobBoardsThatForbidAutomation(){
  for(String url:List.of(
    "http://jobs.lever.co/acme/1","https://jobs.lever.co.evil.example/acme","https://evil.example/jobs.lever.co/acme",
    "https://user@jobs.lever.co/acme","https://jobs.lever.co:8443/acme","https://www.recruitee.com/o/x","https://app.recruitee.com/x",
    "https://evil.recruitee.com.example/o/x","https://www.linkedin.com/jobs/view/1","https://www.naukri.com/job-listings-1",
    "https://in.indeed.com/viewjob?jk=1","javascript:alert(1)","","not a url"))
   assertFalse(AtsLinks.supported(url),url);
  assertFalse(AtsLinks.supported(null));
 }
 @Test void findsTheCompanyBoardBehindAJobLink(){
  assertEquals(new AtsLinks.Board("GREENHOUSE","acme"),AtsLinks.board("https://boards.greenhouse.io/acme/jobs/123").orElseThrow());
  assertEquals(new AtsLinks.Board("GREENHOUSE","acme"),AtsLinks.board("https://boards.greenhouse.io/embed/job_app?for=acme&token=123").orElseThrow());
  assertEquals(new AtsLinks.Board("LEVER","acme"),AtsLinks.board("https://jobs.lever.co/Acme/1b2c/apply").orElseThrow());
  assertEquals(new AtsLinks.Board("ASHBY","ramp"),AtsLinks.board("https://jobs.ashbyhq.com/Ramp/a6f9/application").orElseThrow());
  assertEquals(new AtsLinks.Board("WORKABLE","blueground"),AtsLinks.board("https://apply.workable.com/blueground/j/DF69/").orElseThrow());
  assertEquals(new AtsLinks.Board("SMARTRECRUITERS","boschgroup"),AtsLinks.board("https://jobs.smartrecruiters.com/BoschGroup/7440").orElseThrow());
  assertEquals(new AtsLinks.Board("RECRUITEE","bunq"),AtsLinks.board("https://bunq.recruitee.com/o/branch-manager").orElseThrow());
 }
 @Test void noBoardWhenTheLinkDoesNotNameOne(){
  assertTrue(AtsLinks.board("https://apply.workable.com/j/DF694D45CA").isEmpty(),"short Workable links have no account name");
  assertTrue(AtsLinks.board("https://jobs.smartrecruiters.com/oneclick-ui/company/x").isEmpty());
  assertTrue(AtsLinks.board("https://boards.greenhouse.io/").isEmpty());
  assertTrue(AtsLinks.board("https://boards.greenhouse.io/embed/job_app?token=1").isEmpty());
  assertTrue(AtsLinks.board("https://jobs.lever.co/..%2F..%2Fadmin").isEmpty(),"board names are letters, numbers, dots and dashes only");
  assertTrue(AtsLinks.board("https://example.com/acme").isEmpty());
 }
 @Test void validatesBoardNames(){
  assertTrue(AtsLinks.validSlug("ASHBY","ramp"));
  assertTrue(AtsLinks.validSlug("SMARTRECRUITERS","boschgroup"));
  assertFalse(AtsLinks.validSlug("LINKEDIN","acme"));
  assertFalse(AtsLinks.validSlug("LEVER","evil/path"));
  assertFalse(AtsLinks.validSlug("LEVER","-acme"));
  assertFalse(AtsLinks.validSlug("LEVER",""));
 }
 @Test void roleMatchingKeepsRelevantTitlesOnly(){
  List<String> roles=List.of("Java Developer","Software Engineer");
  assertTrue(DiscoveryService.roleMatches("Senior Java Engineer",roles));
  assertTrue(DiscoveryService.roleMatches("Backend Engineer (Java, Spring)",roles));
  assertTrue(DiscoveryService.roleMatches("Software Developer II",roles),"developer and engineer count as the same word");
  assertFalse(DiscoveryService.roleMatches("JavaScript Developer",roles),"Java is not JavaScript");
  assertFalse(DiscoveryService.roleMatches("Paid Growth Lead, International",roles));
  assertFalse(DiscoveryService.roleMatches("Software Sales Manager",roles),"generic roles need all their words");
  assertTrue(DiscoveryService.roleMatches("Frontend Developer",List.of("React Developer","Frontend Engineer")));
  assertFalse(DiscoveryService.roleMatches("Anything",List.of()));
 }
 @Test void boardNameGuessesForProbing(){
  assertEquals(List.of("velocixrd","velocix-rd"),AutomaticDiscoveryService.slugs("Velocix R&D Ltd"));
  assertEquals(List.of("huggingface","hugging-face"),AutomaticDiscoveryService.slugs("Hugging Face"));
  assertEquals(List.of("ramp"),AutomaticDiscoveryService.slugs("Ramp"));
  assertEquals(List.of("blueground"),AutomaticDiscoveryService.slugs("Blueground, Inc."));
  assertTrue(AutomaticDiscoveryService.slugs("!!!").isEmpty());
 }
 @Test void sameTitleToleratesSmallDifferences(){
  assertTrue(AutomaticDiscoveryService.sameTitle("Senior Java Engineer (Remote)","Senior Java Engineer"));
  assertTrue(AutomaticDiscoveryService.sameTitle("Backend Engineer - Payments","Backend Engineer, Payments"));
  assertFalse(AutomaticDiscoveryService.sameTitle("Senior Java Engineer","Product Designer"));
  assertFalse(AutomaticDiscoveryService.sameTitle("Java Engineer","Senior Staff Java Platform Engineer"));
  assertFalse(AutomaticDiscoveryService.sameTitle("",""));
 }
}
