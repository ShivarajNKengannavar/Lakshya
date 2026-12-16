package com.jobpilot.controller;

import com.jobpilot.entity.*;
import com.jobpilot.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClient;
import java.util.*;

@RestController
@RequestMapping("/api/ai")
public class AIController {
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final RestClient ollama;
 private final String model;
 public AIController(JobRepository jobs,ProfileRepository profiles,
     @Value("${jobpilot.ai.base-url:http://127.0.0.1:11434}") String url,
     @Value("${jobpilot.ai.model:qwen2.5:1.5b}") String model){
  this.jobs=jobs;this.profiles=profiles;this.ollama=RestClient.builder().baseUrl(url).build();this.model=model;
 }
 public record Health(boolean connected,String model){}
 @GetMapping("/health") public Health health(){
  try{ollama.get().uri("/api/tags").retrieve().toBodilessEntity();return new Health(true,model);}
  catch(Exception ignored){return new Health(false,model);}
 }
 public record Assessment(String jobTitle,String company,String model,String result,boolean aiGenerated){}
 @PostMapping("/match/{id}") public Assessment match(@PathVariable Long id){
  JobListing job=jobs.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  CandidateProfile person=profiles.findById(1L).orElseGet(CandidateProfile::new);
  if(person.skills.isBlank()&&person.resumeText.isBlank())
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Add your actual skills or resume first");
  String prompt="You are a careful career coach. Evaluate only supplied evidence. Never invent skills, experience, scores, probabilities or application status. In under 160 words, provide strengths, evidence gaps and improvements. Candidate skills: "
   +clamp(person.skills,900)+"\nCandidate summary: "+clamp(person.summary,1500)
   +"\nCandidate resume: "+clamp(person.resumeText,7000)
   +"\nJob title: "+job.title+"\nJob description: "+clamp(job.description,6500);
  try{
   Map<String,Object> body=Map.of("model",model,"prompt",prompt,"stream",false,
      "options",Map.of("num_predict",280,"temperature",0.2));
   @SuppressWarnings("unchecked")
   Map<String,Object> response=ollama.post().uri("/api/generate").contentType(MediaType.APPLICATION_JSON)
      .body(body).retrieve().body(Map.class);
   String result=response==null?"":String.valueOf(response.getOrDefault("response",""));
   if(result.isBlank())throw new IllegalArgumentException("Empty response");
   return new Assessment(job.title,job.company,model,result,true);
  }catch(Exception exception){
   throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Local Ollama inference unavailable");
  }
 }
 private static String clamp(String value,int max){if(value==null)return "";return value.substring(0,Math.min(value.length(),max));}
}
