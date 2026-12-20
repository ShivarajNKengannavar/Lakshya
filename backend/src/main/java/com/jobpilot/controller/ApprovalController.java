package com.jobpilot.controller;

import com.jobpilot.entity.ApplicationRecord;
import com.jobpilot.entity.JobListing;
import com.jobpilot.repository.ApplicationRepository;
import com.jobpilot.repository.JobRepository;
import com.jobpilot.repository.JobSummary;
import com.jobpilot.service.ShortlistService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Approval inbox: auto-shortlisted jobs waiting for the owner, and approved ones ready to apply. */
@RestController
@RequestMapping("/api/approvals")
public class ApprovalController {
 private final ApplicationRepository apps;
 private final JobRepository jobs;
 private final ShortlistService shortlist;
 public ApprovalController(ApplicationRepository apps,JobRepository jobs,ShortlistService shortlist){
  this.apps=apps;this.jobs=jobs;this.shortlist=shortlist;
 }
 public record ApprovalItem(Long id,String status,String origin,String matchReasons,Instant createdAt,Instant updatedAt,JobSummary job,
   String applyState,String applyNote,int applyAttempts,boolean autoApplySupported){}

 @GetMapping public List<ApprovalItem> list(){
  List<ApplicationRecord> records=apps.findByStatusInOrderByUpdatedAtDesc(List.of("READY_FOR_REVIEW","APPROVED"));
  Map<Long,JobListing> byId=jobs.findAllById(records.stream().map(r->r.jobId).toList()).stream()
    .collect(Collectors.toMap(j->j.id,Function.identity()));
  return records.stream().map(r->{
   JobListing j=byId.get(r.jobId);
   JobSummary summary=j==null?null:new JobSummary(j.id,j.source,j.title,j.company,j.location,j.url,
     WorkspaceController.snippet(j.description),j.saved,j.createdAt);
   return new ApprovalItem(r.id,r.status,r.origin,r.matchReasons,r.createdAt,r.updatedAt,summary,
     r.applyState,r.applyNote,r.applyAttempts,j!=null&&com.jobpilot.service.AutoApplyService.supported(j.url));
  }).toList();
 }
 @PostMapping("/{id}/approve") public ApprovalItem approve(@PathVariable Long id){return move(id,"READY_FOR_REVIEW","APPROVED");}
 @PostMapping("/{id}/skip") public ApprovalItem skip(@PathVariable Long id){return move(id,"READY_FOR_REVIEW","SKIPPED");}
 /** Called when the owner opens the official application for an approved job. */
 @PostMapping("/{id}/opened") public ApprovalItem opened(@PathVariable Long id){return move(id,"APPROVED","OPENED_EXTERNALLY");}
 @PostMapping("/scan") public ShortlistService.ScanResult scan(@RequestParam(defaultValue="false") boolean rescan){return shortlist.scan(rescan);}

 private ApprovalItem move(Long id,String from,String to){
  ApplicationRecord r=apps.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  if(!from.equals(r.status))throw new ResponseStatusException(HttpStatus.CONFLICT,"This item is no longer "+from.toLowerCase(Locale.ROOT).replace('_',' ')+".");
  r.status=to;r.updatedAt=Instant.now();
  apps.save(r);
  return new ApprovalItem(r.id,r.status,r.origin,r.matchReasons,r.createdAt,r.updatedAt,null,r.applyState,r.applyNote,r.applyAttempts,false);
 }
}
