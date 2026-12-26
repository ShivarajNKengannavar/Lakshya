package com.lakshya.controller;

import com.lakshya.entity.ApplicationRecord;
import com.lakshya.entity.JobListing;
import com.lakshya.repository.ApplicationRepository;
import com.lakshya.repository.JobRepository;
import com.lakshya.repository.JobSummary;
import com.lakshya.repository.ProfileRepository;
import com.lakshya.service.ShortlistService;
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
 private final com.lakshya.service.ResumeService resumes;
 private final ProfileRepository profiles;
 private final com.lakshya.service.AutoApplyService autoApply;
 public ApprovalController(ApplicationRepository apps,JobRepository jobs,ShortlistService shortlist,
   com.lakshya.service.ResumeService resumes,ProfileRepository profiles,com.lakshya.service.AutoApplyService autoApply){
  this.apps=apps;this.jobs=jobs;this.shortlist=shortlist;this.resumes=resumes;this.profiles=profiles;this.autoApply=autoApply;
 }
 public record ApprovalItem(Long id,String status,String origin,String matchReasons,Instant createdAt,Instant updatedAt,JobSummary job,
   String applyState,String applyNote,int applyAttempts,boolean autoApplySupported,com.lakshya.service.ResumeService.Choice resume){}
 /** resumeId: null = pick automatically, 0 = main résumé, otherwise a résumé version id. */
 public record ResumeInput(Long resumeId){}

 @GetMapping public List<ApprovalItem> list(){
  List<ApplicationRecord> records=apps.findByStatusInOrderByUpdatedAtDesc(List.of("READY_FOR_REVIEW","APPROVED"));
  Map<Long,JobListing> byId=jobs.findAllById(records.stream().map(r->r.jobId).toList()).stream()
    .collect(Collectors.toMap(j->j.id,Function.identity()));
  List<com.lakshya.service.ResumeService.Candidate> candidates=resumes.candidates();
  String skills=profiles.findById(com.lakshya.entity.CandidateProfile.OWNER_ID).map(p->p.skills).orElse("");
  return records.stream().map(r->{
   JobListing j=byId.get(r.jobId);
   JobSummary summary=j==null?null:new JobSummary(j.id,j.source,j.title,j.company,j.location,j.url,
     WorkspaceController.snippet(j.description),j.saved,j.createdAt);
   return new ApprovalItem(r.id,r.status,r.origin,r.matchReasons,r.createdAt,r.updatedAt,summary,
     r.applyState,r.applyNote,r.applyAttempts,j!=null&&com.lakshya.service.AutoApplyService.supported(j.url),
     resumes.resolve(r,j,candidates,skills).orElse(null));
  }).toList();
 }
 @PostMapping("/{id}/approve") public ApprovalItem approve(@PathVariable Long id){return move(id,"READY_FOR_REVIEW","APPROVED");}
 @PostMapping("/{id}/skip") public ApprovalItem skip(@PathVariable Long id){return move(id,"READY_FOR_REVIEW","SKIPPED");}
 /** Called when the owner opens the official application for an approved job. */
 @PostMapping("/{id}/opened") public ApprovalItem opened(@PathVariable Long id){return move(id,"APPROVED","OPENED_EXTERNALLY");}
 @PostMapping("/{id}/resume") public Map<String,Object> chooseResume(@PathVariable Long id,@RequestBody ResumeInput in){
  ApplicationRecord r=apps.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  if(!List.of("READY_FOR_REVIEW","APPROVED").contains(r.status))
   throw new ResponseStatusException(HttpStatus.CONFLICT,"This job is no longer waiting or approved.");
  if(in.resumeId()!=null&&!resumes.exists(in.resumeId()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"That résumé no longer exists.");
  r.resumeChoice=in.resumeId();apps.save(r);
  var choice=resumes.resolve(r,jobs.findById(r.jobId).orElse(null));
  return Map.of("id",r.id,"resume",choice.<Object>map(c->c).orElse(Map.of()));
 }
 @PostMapping("/scan") public ShortlistService.ScanResult scan(@RequestParam(defaultValue="false") boolean rescan){return shortlist.scan(rescan);}

 private ApprovalItem move(Long id,String from,String to){
  ApplicationRecord r=apps.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  if(!from.equals(r.status))throw new ResponseStatusException(HttpStatus.CONFLICT,"This item is no longer "+from.toLowerCase(Locale.ROOT).replace('_',' ')+".");
  r.status=to;r.updatedAt=Instant.now();
  apps.save(r);
  if("APPROVED".equals(to))autoApply.enqueue(r);   // queued for auto-apply straight away
  else autoApply.cancel(r.id,"APPROVED".equals(from)?"You opened the application yourself.":"The job was not approved.");
  return new ApprovalItem(r.id,r.status,r.origin,r.matchReasons,r.createdAt,r.updatedAt,null,r.applyState,r.applyNote,r.applyAttempts,false,null);
 }
}
