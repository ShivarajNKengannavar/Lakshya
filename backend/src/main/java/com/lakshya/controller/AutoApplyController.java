package com.lakshya.controller;

import com.lakshya.entity.ApplicationRecord;
import com.lakshya.repository.ApplicationRepository;
import com.lakshya.repository.JobRepository;
import com.lakshya.service.ResumeService;
import com.lakshya.service.AutoApplyService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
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
 private final com.lakshya.queue.WorkQueue queue;
 public AutoApplyController(AutoApplyService service,ResumeService resumes,ApplicationRepository apps,JobRepository jobs,com.lakshya.queue.WorkQueue queue){
  this.queue=queue;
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
 /** Next application to fill. Workers name themselves with the X-Lakshya-Worker header (shown on the queue dashboard). */
 /** Longest a long poll may wait (stays under common proxy timeouts). */
 static final int MAX_WAIT_SECONDS=55;
 /**
  * Next application to fill. Workers name themselves with the X-Lakshya-Worker header (shown on the queue dashboard).
  * With wait=N (seconds, up to 55) the request is held until a job is due or N seconds pass: a long-running worker
  * gets a job within a second of its approval, and costs nothing while it waits.
  */
 @GetMapping("/next") public ResponseEntity<AutoApplyService.Task> next(@RequestHeader(value="X-Lakshya-Worker",required=false) String worker,
   @RequestParam(defaultValue="0") int wait){
  String name=worker==null?"worker":worker.replaceAll("[^A-Za-z0-9 ._:-]","").strip();
  name=name.isEmpty()?"worker":name.length()>80?name.substring(0,80):name;
  java.util.Optional<AutoApplyService.Task> task;
  if(wait<=0)task=service.next(name);
  else try{task=service.await(name,java.time.Duration.ofSeconds(Math.min(wait,MAX_WAIT_SECONDS)));}
   catch(InterruptedException e){Thread.currentThread().interrupt();task=java.util.Optional.empty();}
  return task.map(ResponseEntity::ok).orElseGet(()->ResponseEntity.noContent().build());
 }
 /** A worker still filling this application extends its lease; 409 when the lease was lost (stop and do not submit). */
 @PostMapping("/{id}/heartbeat") public ResponseEntity<Void> heartbeat(@PathVariable Long id){
  return service.heartbeat(id)?ResponseEntity.noContent().build():ResponseEntity.status(HttpStatus.CONFLICT).build();
 }
 /** One queue item with the job it is for (title and company), for the dashboard. */
 public record QueueRow(long id,long applicationId,String state,int attempts,int maxAttempts,java.time.Instant runAfter,String worker,
   java.time.Instant leaseUntil,String lastError,java.time.Instant createdAt,java.time.Instant startedAt,java.time.Instant finishedAt,
   String title,String company,String applyState){}
 public record QueueView(String mode,com.lakshya.queue.WorkQueue.Stats stats,List<QueueRow> recent,List<AutoApplyService.WorkerView> workers){}
 /** Queue health for the dashboard: counts, throughput, workers and recent items (optionally in one state). */
 @GetMapping("/queue") public QueueView queue(@RequestParam(required=false) String state){
  String s=state==null||state.isBlank()?null:state.strip().toUpperCase(java.util.Locale.ROOT);
  if(s!=null&&!List.of("READY","RUNNING","DONE","DEAD","CANCELLED").contains(s))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unknown state.");
  List<com.lakshya.queue.WorkQueue.Item> items=queue.recent(AutoApplyService.KIND,s,50);
  Map<Long,ApplicationRecord> byApp=new java.util.HashMap<>();
  apps.findAllById(items.stream().map(com.lakshya.queue.WorkQueue.Item::refId).distinct().toList()).forEach(a->byApp.put(a.id,a));
  Map<Long,com.lakshya.entity.JobListing> byJob=new java.util.HashMap<>();
  jobs.findAllById(byApp.values().stream().map(a->a.jobId).distinct().toList()).forEach(j->byJob.put(j.id,j));
  List<QueueRow> rows=items.stream().map(i->{
   ApplicationRecord a=byApp.get(i.refId());
   com.lakshya.entity.JobListing j=a==null?null:byJob.get(a.jobId);
   return new QueueRow(i.id(),i.refId(),i.state(),i.attempts(),i.maxAttempts(),i.runAfter(),i.leaseOwner(),i.leaseUntil(),i.lastError(),
     i.createdAt(),i.startedAt(),i.finishedAt(),j==null?null:j.title,j==null?null:j.company,a==null?null:a.applyState);
  }).toList();
  return new QueueView(service.mode(),queue.stats(AutoApplyService.KIND),rows,service.workers());
 }
 /** Skip a retry's remaining backoff: the item becomes due now (and waiting workers are woken). */
 @PostMapping("/queue/{itemId}/run-now") public ResponseEntity<Void> runNow(@PathVariable long itemId){
  queue.runNow(itemId);
  return ResponseEntity.noContent().build();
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
