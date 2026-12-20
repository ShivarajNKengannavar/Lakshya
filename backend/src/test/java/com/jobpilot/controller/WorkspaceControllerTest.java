package com.jobpilot.controller;

import com.jobpilot.entity.*;
import com.jobpilot.repository.*;
import com.jobpilot.service.DiscoveryService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkspaceControllerTest {
 private final ProfileRepository profiles=mock(ProfileRepository.class);
 private final JobRepository jobs=mock(JobRepository.class);
 private final SourceRepository sources=mock(SourceRepository.class);
 private final ApplicationRepository apps=mock(ApplicationRepository.class);
 private final DiscoveryService discovery=mock(DiscoveryService.class);
 private final WorkspaceController api=new WorkspaceController(profiles,jobs,sources,apps,discovery);

 @Test void rejectsDuplicateCompanyBoard() {
  when(sources.findByProviderAndSlug("GREENHOUSE","company")).thenReturn(Optional.of(new JobSource()));
  ResponseStatusException ex=assertThrows(ResponseStatusException.class,
    ()->api.addSource(new WorkspaceController.SourceInput("GREENHOUSE","company","Company")));
  assertEquals(HttpStatus.CONFLICT,ex.getStatusCode());
 }
 @Test void rejectsUnsupportedProviderAndSlug() {
  assertThrows(ResponseStatusException.class,
    ()->api.addSource(new WorkspaceController.SourceInput("UNKNOWN","company","Company")));
  assertThrows(ResponseStatusException.class,
    ()->api.addSource(new WorkspaceController.SourceInput("LEVER","evil/path","Company")));
 }
 @Test void doesNotClaimSubmissionWithoutEvidence() {
  ApplicationRecord record=new ApplicationRecord(123L);
  record.id=12L;
  when(apps.findById(12L)).thenReturn(Optional.of(record));
  assertThrows(ResponseStatusException.class,
    ()->api.saveApplication(12L,new WorkspaceController.ApplicationInput("SUBMITTED_SELF_REPORTED","note","")));
  verify(apps,never()).save(Mockito.any());
 }
 @Test void cannotCreateDraftForNonexistentJob() {
  when(jobs.existsById(42L)).thenReturn(false);
  assertThrows(ResponseStatusException.class,()->api.createApplication(42L));
 }
 @Test void countsOnlyRecordedStatusesInTheDatabase() {
  when(apps.countByStatusIn(Set.of("SUBMITTED_SELF_REPORTED","SUBMITTED_AUTO","INTERVIEW","REJECTED"))).thenReturn(2L);
  when(apps.countByStatus("READY_FOR_REVIEW")).thenReturn(1L);
  when(apps.countByStatus("INTERVIEW")).thenReturn(1L);
  when(jobs.countBySavedTrue()).thenReturn(3L);
  Map<String,Long> stats=api.stats();
  assertEquals(2L,stats.get("applications"));
  assertEquals(1L,stats.get("approvals"));
  assertEquals(1L,stats.get("interviews"));
  assertEquals(3L,stats.get("saved"));
  verify(apps,never()).findAll();
 }
 @Test void escapesLikeWildcards(){
  assertEquals("100!% remote!_dev!!",WorkspaceController.likeEscape("100% remote_dev!"));
 }
 @Test void snippetCutsOnWordBoundary(){
  assertEquals("short text",WorkspaceController.snippet("  short text "));
  String longText="word ".repeat(80);
  String cut=WorkspaceController.snippet(longText);
  assertTrue(cut.length()<=201&&cut.endsWith("\u2026"));
  assertFalse(cut.contains("wor\u2026"),"never cuts mid-word");
  assertEquals("",WorkspaceController.snippet(null));
 }
 @Test void listJobsClampsLimitAndPassesEscapedPattern(){
  when(jobs.search(anyBoolean(),anyBoolean(),anyString(),any())).thenReturn(List.of());
  api.listJobs("50%",false,99999);
  verify(jobs).search(false,true,"%50!%%",org.springframework.data.domain.Limit.of(WorkspaceController.MAX_JOBS));
  assertThrows(ResponseStatusException.class,()->api.listJobs("x".repeat(101),false,10));
 }
 @Test void rejectsInvalidDiscoveryPreferences(){
  var validator=jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator();
  var bad=new WorkspaceController.ProfileInput("","","","","","","","","IND","EXPERT");
  assertEquals(2,validator.validate(bad).size());
  var ok=new WorkspaceController.ProfileInput("","","","","","","","","","any");
  assertTrue(validator.validate(ok).isEmpty());
 }
}
