package com.lakshya.controller;

import com.lakshya.entity.*;
import com.lakshya.repository.*;
import com.lakshya.service.ContactService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Recruiter contacts from the owner's own list: import, company job boards, contacts on matching jobs and message
 * drafts. Device keys are refused for these paths (ApiAccessFilter), so only the signed-in owner can read them.
 * Lakshya never sends anything to these people; the owner writes to them.
 */
@RestController
@RequestMapping("/api/contacts")
public class ContactController {
 static final long MAX_FILE=5L*1024*1024;
 private final ContactService service;
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final AIController ai;
 public ContactController(ContactService service,JobRepository jobs,ProfileRepository profiles,AIController ai){
  this.service=service;this.jobs=jobs;this.profiles=profiles;this.ai=ai;
 }

 @PostMapping(value="/import",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 public ContactService.ImportResult importCsv(@RequestParam("file") MultipartFile file){
  if(file.isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a CSV file.");
  if(file.getSize()>MAX_FILE)throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"The file is larger than 5 MB.");
  String name=Objects.requireNonNullElse(file.getOriginalFilename(),"").toLowerCase(Locale.ROOT);
  if(!name.endsWith(".csv"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Upload a .csv file (in Google Sheets: File, Download, Comma-separated values).");
  try{
   ContactService.ImportResult result=service.importCsv(new String(file.getBytes(),StandardCharsets.UTF_8));
   if(result.newCompanies()>0)service.findBoards(false);   // check the new companies for job boards straight away
   return result;
  }catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
   catch(java.io.IOException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"The file could not be read.");}
 }

 @GetMapping("/summary") public ContactService.Summary summary(){return service.summary();}

 /** Check companies for public job boards in the background: new ones, or all of them with recheck=true. */
 @PostMapping("/find-boards") public ContactService.Summary findBoards(@RequestParam(defaultValue="false") boolean recheck){
  return service.findBoards(recheck);
 }

 @GetMapping("/for-job/{jobId}") public List<ContactService.ContactView> forJob(@PathVariable Long jobId){
  try{return service.forJob(jobId);}
  catch(NoSuchElementException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,e.getMessage());}
 }

 public record Contacted(boolean contacted){}
 @PostMapping("/{id}/contacted") public ContactService.ContactView contacted(@PathVariable Long id,@RequestBody Contacted body){
  try{return service.markContacted(id,body.contacted());}
  catch(NoSuchElementException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,e.getMessage());}
 }

 @DeleteMapping public ResponseEntity<Void> deleteAll(){service.deleteAll();return ResponseEntity.noContent().build();}

 public record DraftRequest(Long contactId,Long jobId){}
 public record Draft(String subject,String body,boolean aiGenerated){}

 /** A short, personal note to this person about this job, from the owner's real profile. Never sent by Lakshya. */
 @PostMapping("/draft") public Draft draft(@RequestBody DraftRequest req){
  RecruiterContact person=service.contact(req.contactId()).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Contact not found"));
  String company=service.company(person.companyId).map(c->c.name).orElse("your company");
  JobListing job=req.jobId()==null?null:jobs.findById(req.jobId()).orElse(null);
  CandidateProfile me=profiles.findById(CandidateProfile.OWNER_ID).orElseGet(CandidateProfile::new);
  String subject=job!=null?"Regarding the "+job.title+" role at "+company:"Exploring opportunities at "+company;
  String system="You write short, warm, professional messages from a job seeker to a recruiter or hiring contact. "
   +"Use only the facts given. Never invent experience, numbers, achievements or names. 70 to 110 words, plain text, "
   +"no subject line, no placeholders in brackets. Greet the recipient by first name and sign off with the sender's name.";
  String user="Recipient: "+person.fullName+(blank(person.title)?"":", "+person.title)+" at "+company
   +"\nRole: "+(job==null?"(no specific role; ask about suitable openings)":job.title)
   +"\nSender: "+orElse(me.name,"(not given)")
   +"\nSender skills: "+clip(me.skills,400)
   +"\nSender summary: "+clip(me.summary,600)
   +"\nSender experience: "+orElse(me.yearsExperience,"(not given)")
   +"\nSender LinkedIn: "+orElse(me.linkedinUrl,"(not given)");
  try{return new Draft(subject,ai.write(system,user,320),true);}
  catch(Exception e){return new Draft(subject,template(person,company,job,me),false);}
 }

 public static String template(RecruiterContact person,String company,JobListing job,CandidateProfile me){
  String first=orElse(person.firstName,person.fullName.split("\\s+")[0]);
  List<String> skills=Arrays.stream(Objects.requireNonNullElse(me.skills,"").split("[,;\\n]")).map(String::strip).filter(s->!s.isEmpty()).limit(4).toList();
  StringBuilder b=new StringBuilder("Hi ").append(first).append(",\n\n");
  b.append(job!=null?"I came across the "+job.title+" opening at "+company+" and would love to be considered."
                    :"I'm exploring opportunities at "+company+" and would love to be considered for a suitable role.");
  if(!skills.isEmpty())b.append(" I work with ").append(String.join(", ",skills)).append('.');
  if(!blank(me.yearsExperience))b.append(" I have ").append(me.yearsExperience.strip()).append(me.yearsExperience.strip().matches("\\d+(\\.\\d+)?\\+?")?" years":"").append(" of experience.");
  b.append("\n\nWould you be open to a short conversation, or could you point me to the right person? I'd be happy to share my résumé.");
  if(!blank(me.linkedinUrl))b.append("\n\nMy profile: ").append(me.linkedinUrl.strip());
  b.append("\n\nThank you,\n").append(orElse(me.name,""));
  return b.toString().strip();
 }
 private static boolean blank(String s){return s==null||s.isBlank();}
 private static String orElse(String s,String other){return blank(s)?other:s.strip();}
 private static String clip(String s,int max){return s==null?"":s.length()<=max?s:s.substring(0,max);}
}
