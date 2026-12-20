package com.jobpilot.controller;

import com.jobpilot.entity.ApplicationRecord;
import com.jobpilot.entity.ResumeFile;
import com.jobpilot.repository.ResumeFileRepository;
import com.jobpilot.service.AutoApplyService;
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
 private final ResumeFileRepository resumes;
 public AutoApplyController(AutoApplyService service,ResumeFileRepository resumes){this.service=service;this.resumes=resumes;}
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
 @GetMapping("/resume") public ResponseEntity<byte[]> resume(){
  ResumeFile f=resumes.findById(ResumeFile.ID).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Upload your resume PDF in Profile first."));
  return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
    .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(f.filename).build().toString()).body(f.data);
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
