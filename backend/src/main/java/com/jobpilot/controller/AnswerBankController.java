package com.jobpilot.controller;

import com.jobpilot.entity.CandidateProfile;
import com.jobpilot.entity.SavedAnswer;
import com.jobpilot.repository.ProfileRepository;
import com.jobpilot.repository.SavedAnswerRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Answer bank: application details (links, work authorisation, notice period, salary, relocation, experience) and
 * reusable answers to common questions. Auto-apply fills forms only from what is stored here.
 * Demographic questions (gender, ethnicity, disability, veteran status) are deliberately never stored or answered.
 */
@RestController
@RequestMapping("/api")
public class AnswerBankController {
 static final int MAX_ANSWERS=100;
 private final ProfileRepository profiles;
 private final SavedAnswerRepository answers;
 public AnswerBankController(ProfileRepository profiles,SavedAnswerRepository answers){this.profiles=profiles;this.answers=answers;}

 public record ApplicationDetails(
   @Size(max=200) String linkedinUrl,@Size(max=200) String githubUrl,@Size(max=200) String portfolioUrl,
   @Size(max=200) String workAuthorization,@Size(max=100) String noticePeriod,@Size(max=100) String expectedSalary,
   @Size(max=200) String relocation,@Size(max=50) String yearsExperience){}

 @GetMapping("/profile/application-details") public ApplicationDetails details(){
  CandidateProfile p=profile();
  return new ApplicationDetails(p.linkedinUrl,p.githubUrl,p.portfolioUrl,p.workAuthorization,p.noticePeriod,p.expectedSalary,p.relocation,p.yearsExperience);
 }
 @PutMapping("/profile/application-details") public ApplicationDetails saveDetails(@Valid @RequestBody ApplicationDetails in){
  CandidateProfile p=profile();
  p.linkedinUrl=url(in.linkedinUrl(),"LinkedIn",List.of("linkedin.com"));
  p.githubUrl=url(in.githubUrl(),"GitHub",List.of("github.com"));
  p.portfolioUrl=url(in.portfolioUrl(),"Portfolio",List.of());
  p.workAuthorization=s(in.workAuthorization());p.noticePeriod=s(in.noticePeriod());p.expectedSalary=s(in.expectedSalary());
  p.relocation=s(in.relocation());p.yearsExperience=s(in.yearsExperience());
  profiles.save(p);
  return details();
 }

 public record AnswerInput(@NotBlank @Size(min=3,max=300) String question,@NotBlank @Size(max=3000) String answer,@Size(max=300) String keywords){}

 @GetMapping("/answers") public List<SavedAnswer> list(){return answers.findAllByOrderByUpdatedAtDesc();}
 @PostMapping("/answers") public SavedAnswer create(@Valid @RequestBody AnswerInput in){
  if(answers.count()>=MAX_ANSWERS)throw new ResponseStatusException(HttpStatus.CONFLICT,"You can keep up to "+MAX_ANSWERS+" saved answers.");
  SavedAnswer a=new SavedAnswer();
  apply(a,in);a.createdAt=a.updatedAt;
  return answers.save(a);
 }
 @PutMapping("/answers/{id}") public SavedAnswer update(@PathVariable Long id,@Valid @RequestBody AnswerInput in){
  SavedAnswer a=answers.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  apply(a,in);
  return answers.save(a);
 }
 @DeleteMapping("/answers/{id}") public ResponseEntity<Void> delete(@PathVariable Long id){
  if(!answers.existsById(id))throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  answers.deleteById(id);
  return ResponseEntity.noContent().build();
 }

 private static void apply(SavedAnswer a,AnswerInput in){
  a.question=in.question().strip();a.answer=in.answer().strip();
  a.keywords=in.keywords()==null?"":in.keywords().strip().toLowerCase(Locale.ROOT);
  a.updatedAt=Instant.now();
 }
 private CandidateProfile profile(){return profiles.findById(CandidateProfile.OWNER_ID).orElseGet(()->profiles.save(new CandidateProfile()));}
 private static String s(String v){return v==null?"":v.strip();}

 /** Blank, or an https URL (optionally required to be on one of the given hosts). */
 static String url(String value,String label,List<String> hosts){
  String v=s(value);
  if(v.isEmpty())return "";
  try{
   URI u=URI.create(v);
   String host=u.getHost()==null?"":u.getHost().toLowerCase(Locale.ROOT);
   boolean hostOk=hosts.isEmpty()||hosts.stream().anyMatch(h->host.equals(h)||host.endsWith("."+h));
   if("https".equalsIgnoreCase(u.getScheme())&&host.contains(".")&&u.getUserInfo()==null&&hostOk)return v;
  }catch(IllegalArgumentException ignored){/* fall through to the error */}
  throw new ResponseStatusException(HttpStatus.BAD_REQUEST,label+" link must be a full https:// address"
    +(hosts.isEmpty()?".":" on "+String.join(" or ",hosts)+"."));
 }
}
