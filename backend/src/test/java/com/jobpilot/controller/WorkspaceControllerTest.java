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
 @Test void countsOnlyRecordedStatuses() {
  ApplicationRecord draft=new ApplicationRecord(1L);
  ApplicationRecord submitted=new ApplicationRecord(2L);submitted.status="SUBMITTED_SELF_REPORTED";
  ApplicationRecord review=new ApplicationRecord(3L);review.status="READY_FOR_REVIEW";
  ApplicationRecord interview=new ApplicationRecord(4L);interview.status="INTERVIEW";
  when(apps.findAll()).thenReturn(List.of(draft,submitted,review,interview));
  when(jobs.findBySavedTrueOrderByCreatedAtDesc()).thenReturn(List.of());
  Map<String,Long> stats=api.stats();
  assertEquals(2L,stats.get("applications"));
  assertEquals(1L,stats.get("approvals"));
  assertEquals(1L,stats.get("interviews"));
 }
}
