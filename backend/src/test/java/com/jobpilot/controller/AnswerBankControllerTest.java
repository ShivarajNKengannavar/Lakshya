package com.jobpilot.controller;

import com.jobpilot.entity.CandidateProfile;
import com.jobpilot.entity.SavedAnswer;
import com.jobpilot.repository.ProfileRepository;
import com.jobpilot.repository.SavedAnswerRepository;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AnswerBankControllerTest {
 private final ProfileRepository profiles=mock(ProfileRepository.class);
 private final SavedAnswerRepository answers=mock(SavedAnswerRepository.class);
 private final AnswerBankController api=new AnswerBankController(profiles,answers);
 private final CandidateProfile profile=new CandidateProfile();
 AnswerBankControllerTest(){
  when(profiles.findById(CandidateProfile.OWNER_ID)).thenReturn(Optional.of(profile));
  when(answers.save(any())).thenAnswer(i->i.getArgument(0));
 }

 @Test void validatesLinks(){
  assertEquals("",AnswerBankController.url("  ","LinkedIn",List.of("linkedin.com")));
  assertEquals("https://www.linkedin.com/in/me",AnswerBankController.url(" https://www.linkedin.com/in/me ","LinkedIn",List.of("linkedin.com")));
  assertEquals("https://in.linkedin.com/in/me",AnswerBankController.url("https://in.linkedin.com/in/me","LinkedIn",List.of("linkedin.com")));
  assertEquals("https://me.dev",AnswerBankController.url("https://me.dev","Portfolio",List.of()));
  for(String bad:List.of("http://linkedin.com/in/me","https://evil-linkedin.com/in/me","linkedin.com/in/me","javascript:alert(1)","https://user@linkedin.com/x")){
   var e=assertThrows(ResponseStatusException.class,()->AnswerBankController.url(bad,"LinkedIn",List.of("linkedin.com")),bad);
   assertEquals(HttpStatus.BAD_REQUEST,e.getStatusCode());
  }
 }
 @Test void savesTrimmedApplicationDetails(){
  var saved=api.saveDetails(new AnswerBankController.ApplicationDetails("https://www.linkedin.com/in/me","https://github.com/me","",
    " Indian citizen; no sponsorship needed ","Immediate"," 6-8 LPA ","Open to Bengaluru","0 (fresher)"));
  assertEquals("Indian citizen; no sponsorship needed",profile.workAuthorization);
  assertEquals("6-8 LPA",saved.expectedSalary());
  assertEquals("https://github.com/me",saved.githubUrl());
  verify(profiles).save(profile);
 }
 @Test void managesSavedAnswers(){
  var created=api.create(new AnswerBankController.AnswerInput(" Tell us about yourself "," I build Spring Boot services. "," About Yourself, Introduce "));
  assertEquals("Tell us about yourself",created.question);
  assertEquals("about yourself, introduce",created.keywords);
  assertEquals(created.createdAt,created.updatedAt);
  when(answers.findById(5L)).thenReturn(Optional.empty());
  assertThrows(ResponseStatusException.class,()->api.update(5L,new AnswerBankController.AnswerInput("Why us?","Because.","")));
  when(answers.existsById(6L)).thenReturn(false);
  assertThrows(ResponseStatusException.class,()->api.delete(6L));
  when(answers.count()).thenReturn((long)AnswerBankController.MAX_ANSWERS);
  var full=assertThrows(ResponseStatusException.class,()->api.create(new AnswerBankController.AnswerInput("Another one","Yes","")));
  assertEquals(HttpStatus.CONFLICT,full.getStatusCode());
 }
 @Test void updatesExistingAnswer(){
  SavedAnswer a=new SavedAnswer();a.id=7L;a.question="Old";a.answer="Old";
  when(answers.findById(7L)).thenReturn(Optional.of(a));
  var updated=api.update(7L,new AnswerBankController.AnswerInput("Are you open to remote work?","Yes, fully remote or hybrid.","remote, hybrid"));
  assertEquals("Yes, fully remote or hybrid.",updated.answer);
 }
 @Test void rejectsInvalidInput(){
  var v=Validation.buildDefaultValidatorFactory().getValidator();
  assertFalse(v.validate(new AnswerBankController.AnswerInput("ab","x","")).isEmpty(),"question too short");
  assertFalse(v.validate(new AnswerBankController.AnswerInput("Valid question"," ","")).isEmpty(),"blank answer");
  assertFalse(v.validate(new AnswerBankController.AnswerInput("Valid question","a".repeat(3001),"")).isEmpty(),"answer too long");
  assertFalse(v.validate(new AnswerBankController.ApplicationDetails("","","","","x".repeat(101),"","","")).isEmpty(),"notice period too long");
 }
}
