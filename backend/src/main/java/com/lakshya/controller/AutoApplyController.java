package com.lakshya.controller;

import com.lakshya.entity.ApplicationRecord;
import com.lakshya.repository.ApplicationRepository;
import com.lakshya.repository.JobRepository;
import com.lakshya.service.ResumeService;
import com.lakshya.service.AutoApplyService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import java.util.NoSuchElementException;

/** Auto-apply queue used by the browser extension (device key), plus the mode switch and retry for the owner. */
@RestController
@RequestMapping("/api/autoapply")
public class AutoApplyController {
 private final AutoApplyService service;
 private final ResumeService resumes;
 private final ApplicationRepository apps;
 private final JobRepository jobs;
 public AutoApplyController(AutoApplyService service,ResumeService resumes,ApplicationRepository apps,JobRepository jobs){
  this.service=service;this.resumes=resumes;this.apps=apps;this.jobs=jobs;
 }
 public record ModeInput(String mode){}
 public record Outcome(Long id,String status,String applyState,String applyNote){
  static Outcome of(ApplicationRecord r){return new Outcome(r.id,r.status,r.applyState,r.applyNote);}
 }

 @GetMapping("/mode") public Map<String,String> mode(){return Map.of("mode",service.mode());}
 @PutMapping("/mode") public Map<String,String> setMode(@RequestBody ModeInput in){
  try{return Map.of("mode",service.setMode(in.mode()));}
  catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
 }
 @GetMapping("/next") public ResponseEntity<AutoApplyService.Task> next(){
  return service.next().map(ResponseEntity::ok).orElseGet(()->ResponseEntity.noContent().build());
 }
 /** The resume for one application (the owner's choice or the best match); without applicationId, the main resume. */
 @GetMapping("/resume") public ResponseEntity<byte[]> resume(@RequestParam(required=false) Long applicationId){
  long id=ResumeService.MAIN;
  if(applicationId!=null){
   ApplicationRecord r=apps.findById(applicationId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Application not found."));
   id=resumes.resolve(r,jobs.findById(r.jobId).orElse(null)).map(ResumeService.Choice::id).orElse(ResumeService.MAIN);
  }
  ResumeService.Download f=resumes.file(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Upload your resume PDF in Profile first."));
  return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
    .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(f.filename()).build().toString()).body(f.data());
 }
 @PostMapping("/{id}/report") public Outcome report(@PathVariable Long id,@RequestBody AutoApplyService.Report report){
  try{return Outcome.of(service.report(id,report));}
  catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
  catch(NoSuchElementException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,e.getMessage());}
  catch(IllegalStateException e){throw new ResponseStatusException(HttpStatus.CONFLICT,e.getMessage());}
 }
 @PostMapping("/{id}/retry") public Outcome retry(@PathVariable Long id){
  try{return Outcome.of(service.retry(id));}
  catch(NoSuchElementException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,e.getMessage());}
  catch(IllegalStateException e){throw new ResponseStatusException(HttpStatus.CONFLICT,e.getMessage());}
 }
}
