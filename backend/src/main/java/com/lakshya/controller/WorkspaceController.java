package com.lakshya.controller;

import com.lakshya.entity.*;
import com.lakshya.repository.*;
import com.lakshya.service.DiscoveryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.data.domain.Limit;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api")
public class WorkspaceController {
 private final ProfileRepository profiles;
 private final JobRepository jobs;
 private final SourceRepository sources;
 private final ApplicationRepository apps;
 private final DiscoveryService discovery;
 /** Optional so unit tests can construct the controller without it. */
 @org.springframework.beans.factory.annotation.Autowired(required=false) com.lakshya.repository.ResumeFileRepository resumeFiles;
 public WorkspaceController(ProfileRepository p,JobRepository j,SourceRepository s,ApplicationRepository a,DiscoveryService d){
  profiles=p;jobs=j;sources=s;apps=a;discovery=d;
 }
 private CandidateProfile profile(){return profiles.findById(CandidateProfile.OWNER_ID).orElseGet(()->profiles.save(new CandidateProfile()));}
 @GetMapping("/profile") public CandidateProfile getProfile(){return profile();}
 public record ProfileInput(
  @Size(max=120) String name,@Size(max=160) String email,@Size(max=40) String phone,
  @Size(max=200) String location,@Size(max=1000) String skills,
  @Size(max=250) String roles,@Size(max=250) String locations,@Size(max=3000) String summary,
  @Pattern(regexp="^$|^[A-Za-z]{2}$",message="Use a two-letter country code, or leave blank for worldwide") String discoveryCountry,
  @Pattern(regexp="^$|(?i)^(ENTRY|MID|SENIOR|ANY)$",message="Experience level must be ENTRY, MID, SENIOR or ANY") String experienceLevel){}
 @PutMapping("/profile") public CandidateProfile saveProfile(@Valid @RequestBody ProfileInput input){
  CandidateProfile p=profile();
  p.name=s(input.name());p.email=s(input.email());p.phone=s(input.phone());
  p.location=s(input.location());p.skills=s(input.skills());p.roles=s(input.roles());
  p.locations=s(input.locations());p.summary=s(input.summary());
  // Absent fields (older clients) keep the stored values.
  if(input.discoveryCountry()!=null)p.discoveryCountry=s(input.discoveryCountry()).toUpperCase(Locale.ROOT);
  if(input.experienceLevel()!=null&&!input.experienceLevel().isBlank())p.experienceLevel=s(input.experienceLevel()).toUpperCase(Locale.ROOT);
  return profiles.save(p);
 }
 @PostMapping(value="/profile/resume",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 public Map<String,Object> resume(@RequestParam("file") MultipartFile file){
  String name=Optional.ofNullable(file.getOriginalFilename()).orElse("");
  if(file.isEmpty()||file.getSize()>10_000_000||!name.toLowerCase(Locale.ROOT).endsWith(".pdf"))
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Provide a PDF smaller than 10 MB");
  try{
   byte[] bytes=file.getBytes();
   if(bytes.length<5||bytes[0]!='%'||bytes[1]!='P'||bytes[2]!='D'||bytes[3]!='F'||bytes[4]!='-')
     throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Not a PDF");
   try(var document=Loader.loadPDF(bytes)){
    if(document.isEncrypted()||document.getNumberOfPages()>25)
     throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Encrypted PDFs or PDFs longer than 25 pages are unsupported");
    String text=new PDFTextStripper().getText(document);
    if(text.isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"No selectable text in PDF");
    CandidateProfile p=profile();
    p.resumeFilename=DiscoveryService.trim(name,200);
    p.resumeText=DiscoveryService.trim(text,100000);
    profiles.save(p);
    // Keep the original PDF too, so auto-apply can attach it (stored only in the owner's database).
    if(resumeFiles!=null)resumeFiles.save(new com.lakshya.entity.ResumeFile(p.resumeFilename,bytes));
    return Map.of("filename",p.resumeFilename,"characters",p.resumeText.length());
   }
  }catch(ResponseStatusException ex){throw ex;}
   catch(Exception ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Could not parse PDF");}
 }
 @DeleteMapping("/profile/resume") public ResponseEntity<Void> removeResume(){
  CandidateProfile p=profile();p.resumeFilename="";p.resumeText="";profiles.save(p);
  if(resumeFiles!=null&&resumeFiles.existsById(com.lakshya.entity.ResumeFile.ID))resumeFiles.deleteById(com.lakshya.entity.ResumeFile.ID);
  return ResponseEntity.noContent().build();
 }
 public record SourceInput(@NotBlank String provider,@NotBlank String slug,@Size(max=160) String label){}
 @GetMapping("/sources") public List<JobSource> listSources(){return sources.findAll();}
 @PostMapping("/sources") public JobSource addSource(@Valid @RequestBody SourceInput input){
  String provider=input.provider().strip().toUpperCase(Locale.ROOT);
  String slug=input.slug().strip().toLowerCase(Locale.ROOT);
  if(!com.lakshya.service.AtsLinks.validSlug(provider,slug))
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Use one of "+String.join(", ",com.lakshya.service.AtsLinks.PROVIDERS)
     +" and the company's board name (letters, numbers, dots, dashes)");
  if(sources.findByProviderAndSlug(provider,slug).isPresent())throw new ResponseStatusException(HttpStatus.CONFLICT,"Board already added");
  return sources.save(new JobSource(provider,slug,DiscoveryService.trim(input.label()==null?slug:input.label(),160)));
 }
 @DeleteMapping("/sources/{id}") public ResponseEntity<Void> deleteSource(@PathVariable Long id){
  if(!sources.existsById(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  sources.deleteById(id);return ResponseEntity.noContent().build();
 }
 @PostMapping("/sources/{id}/sync") public DiscoveryService.SyncReport sync(@PathVariable Long id){
  return discovery.sync(sources.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND)));
 }
 @PostMapping("/sources/sync") public List<DiscoveryService.SyncReport> syncAll(){return discovery.syncAll();}
 public static final int MAX_JOBS=1000;
 /** List view: summaries only (no full description), filtered and ordered by the database. */
 @GetMapping("/jobs") public List<JobSummary> listJobs(@RequestParam(defaultValue="") String q,
   @RequestParam(defaultValue="false") boolean saved,@RequestParam(defaultValue="500") int limit){
  String needle=q.strip().toLowerCase(Locale.ROOT);
  if(needle.length()>100)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Search text is too long");
  int size=Math.clamp(limit,1,MAX_JOBS);
  return jobs.search(saved,!needle.isEmpty(),"%"+likeEscape(needle)+"%",Limit.of(size)).stream()
    .map(j->new JobSummary(j.id(),j.source(),j.title(),j.company(),j.location(),j.url(),snippet(j.snippet()),j.saved(),j.createdAt()))
    .toList();
 }
 /** Detail view: the full listing including description. */
 @GetMapping("/jobs/{id}") public JobListing getJob(@PathVariable Long id){
  return jobs.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
 }
 @PutMapping("/jobs/{id}/saved") public ResponseEntity<Void> toggleSave(@PathVariable Long id,@RequestBody Map<String,Boolean> update){
  JobListing job=jobs.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  job.saved=Boolean.TRUE.equals(update.get("saved"));jobs.save(job);
  return ResponseEntity.noContent().build();
 }
 /** Escapes LIKE wildcards; the query declares '!' as the escape character. */
 static String likeEscape(String value){return value.replace("!","!!").replace("%","!%").replace("_","!_");}
 /** Card preview: cut on a word boundary near 200 characters. */
 static String snippet(String text){
  if(text==null)return "";
  String t=text.strip();
  if(t.length()<200)return t;
  int cut=t.lastIndexOf(' ',200);
  return t.substring(0,cut>120?cut:200)+"\u2026";
 }
 public record ApplicationInput(@NotBlank String status,@Size(max=3000) String notes,@Size(max=1800) String evidence){}
 private static final Set<String> STATES=Set.of("DRAFT","READY_FOR_REVIEW","APPROVED","OPENED_EXTERNALLY","SUBMITTED_SELF_REPORTED","INTERVIEW","REJECTED","WITHDRAWN","SKIPPED","SUBMITTED_AUTO");
 @GetMapping("/applications") public List<ApplicationRecord> listApplications(){return apps.findAllByOrderByUpdatedAtDesc();}
 @PostMapping("/applications/jobs/{id}") public ApplicationRecord createApplication(@PathVariable Long id){
  if(!jobs.existsById(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Job not found");
  return apps.findByJobId(id).orElseGet(()->apps.save(new ApplicationRecord(id)));
 }
 @PutMapping("/applications/{id}") public ApplicationRecord saveApplication(@PathVariable Long id,@Valid @RequestBody ApplicationInput input){
  ApplicationRecord app=apps.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  String state=input.status().toUpperCase(Locale.ROOT).strip();
  if(!STATES.contains(state))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status");
  if("SUBMITTED_SELF_REPORTED".equals(state)&&s(input.evidence()).isBlank())
    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Enter your submission confirmation or reference");
  app.status=state;app.notes=s(input.notes());app.evidence=s(input.evidence());app.updatedAt=Instant.now();
  return apps.save(app);
 }
 @GetMapping("/stats") public Map<String,Long> stats(){
  return Map.of("discovered",jobs.count(),"saved",jobs.countBySavedTrue(),
   "applications",apps.countByStatusIn(Set.of("SUBMITTED_SELF_REPORTED","SUBMITTED_AUTO","INTERVIEW","REJECTED")),
   "approvals",apps.countByStatus("READY_FOR_REVIEW"),
   "interviews",apps.countByStatus("INTERVIEW"));
 }
 private static String s(String value){return value==null?"":value.strip();}
}
