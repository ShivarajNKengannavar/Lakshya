package com.lakshya.controller;

import com.lakshya.entity.*;
import com.lakshya.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import java.time.Duration;
import java.util.*;

/**
 * AI match assessments. Speaks two protocols:
 * <ul>
 *  <li><b>Ollama</b> (default): a local Ollama at http://127.0.0.1:11434, or any Ollama-compatible endpoint.</li>
 *  <li><b>OpenAI-compatible</b>: hosted services such as Groq (https://api.groq.com/openai/v1) or Google Gemini,
 *      used when LAKSHYA_AI_PROVIDER=openai, or automatically when the address ends in /v1.</li>
 * </ul>
 * LAKSHYA_AI_API_KEY is sent as a bearer token. The key is never logged or returned.
 */
@RestController
@RequestMapping("/api/ai")
public class AIController {
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final RestClient client;
 private final RestClient healthClient;
 private final String model;
 private final boolean local;
 private final boolean openai;
 private final String provider;

 public AIController(JobRepository jobs,ProfileRepository profiles,
     @Value("${lakshya.ai.base-url:http://127.0.0.1:11434}") String url,
     @Value("${lakshya.ai.model:qwen2.5:1.5b}") String model,
     @Value("${lakshya.ai.api-key:}") String apiKey,
     @Value("${lakshya.ai.timeout-seconds:180}") int timeoutSeconds,
     @Value("${lakshya.ai.provider:auto}") String provider){
  this.jobs=jobs;this.profiles=profiles;this.model=model.strip();
  String base=url.strip().replaceAll("/+$","");
  this.local=base.contains("://127.0.0.1")||base.contains("://localhost");
  String p=provider==null?"auto":provider.strip().toLowerCase(Locale.ROOT);
  this.openai=p.equals("openai")||(p.equals("auto")&&base.endsWith("/v1"));
  this.provider=openai?providerName(base):"Ollama";
  // Small local models on modest hardware can take a minute or more per assessment.
  this.client=client(base,apiKey,Duration.ofSeconds(Math.clamp(timeoutSeconds,10,900)));
  // Health checks must stay fast so the dashboard never waits on a busy model.
  this.healthClient=client(base,apiKey,Duration.ofSeconds(5));
 }

 /** local=true: Ollama on the backend's own machine (unreachable from a cloud host). problem: why it is offline, if known. */
 public record Health(boolean connected,String model,boolean local,String provider,String problem){}

 @GetMapping("/health") public Health health(){
  try{
   if(!openai){healthClient.get().uri("/api/tags").retrieve().toBodilessEntity();return new Health(true,model,local,provider,null);}
   Map<?,?> models=healthClient.get().uri("/models").retrieve().body(Map.class);
   List<String> ids=new ArrayList<>();
   if(models!=null&&models.get("data") instanceof List<?> data)
    for(Object m:data)if(m instanceof Map<?,?> row&&row.get("id")!=null)ids.add(String.valueOf(row.get("id")));
   if(!ids.isEmpty()&&!ids.contains(model))
    return new Health(false,model,false,provider,provider+" does not offer the model \""+model+"\". Check LAKSHYA_AI_MODEL.");
   return new Health(true,model,false,provider,null);
  }catch(RestClientResponseException e){
   return new Health(false,model,local,provider,explain(e.getStatusCode().value()));
  }catch(Exception e){
   return new Health(false,model,local,provider,null);
  }
 }

 public record Assessment(String jobTitle,String company,String model,String result,boolean aiGenerated){}

 private static final String COACH="You are a careful career coach. Evaluate only supplied evidence. Never invent skills, experience, scores, probabilities or application status. In under 160 words, provide strengths, evidence gaps and improvements.";

 @PostMapping("/match/{id}") public Assessment match(@PathVariable Long id){
  JobListing job=jobs.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  CandidateProfile person=profiles.findById(CandidateProfile.OWNER_ID).orElseGet(CandidateProfile::new);
  if(person.skills.isBlank()&&person.resumeText.isBlank())
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Add your actual skills or resume first");
  String evidence="Candidate skills: "+clamp(person.skills,900)+"\nCandidate summary: "+clamp(person.summary,1500)
   +"\nCandidate resume: "+clamp(person.resumeText,7000)
   +"\nJob title: "+job.title+"\nJob description: "+clamp(job.description,6500);
  try{
   String result=openai?chat(evidence):generate(COACH+" "+evidence);
   if(result==null||result.isBlank())throw new IllegalArgumentException("Empty response");
   return new Assessment(job.title,job.company,model,result.strip(),true);
  }catch(RestClientResponseException e){
   String why=explain(e.getStatusCode().value());
   throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"AI model unavailable: "+(why!=null?why:provider+" returned an error"));
  }catch(Exception e){
   throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"AI model unavailable: the backend cannot reach "+provider);
  }
 }

 /**
  * Free-form writing (e.g. an outreach draft) with whichever model is configured. Throws when the model cannot be
  * reached, so callers can fall back to a template.
  */
 public String write(String system,String user,int maxTokens){
  String out;
  if(openai){
   Map<String,Object> body=chatBody(system,user,Math.clamp(maxTokens,50,800),0.4);
   Map<?,?> response=client.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(Map.class);
   out=response!=null&&response.get("choices") instanceof List<?> choices&&!choices.isEmpty()&&choices.get(0) instanceof Map<?,?> first
      &&first.get("message") instanceof Map<?,?> message&&message.get("content")!=null?String.valueOf(message.get("content")):"";
  }else{
   Map<String,Object> body=Map.of("model",model,"prompt",system+"\n\n"+user,"stream",false,"options",Map.of("num_predict",Math.clamp(maxTokens,50,800),"temperature",0.4));
   Map<?,?> response=client.post().uri("/api/generate").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(Map.class);
   out=response==null?"":String.valueOf(response.containsKey("response")?response.get("response"):"");
  }
  if(out.isBlank())throw new IllegalStateException("Empty response");
  return out.strip();
 }

 /** Ollama: POST /api/generate */
 private String generate(String prompt){
  Map<String,Object> body=Map.of("model",model,"prompt",prompt,"stream",false,"options",Map.of("num_predict",280,"temperature",0.2));
  Map<?,?> response=client.post().uri("/api/generate").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(Map.class);
  return response==null?"":String.valueOf(response.containsKey("response")?response.get("response"):"");
 }

 /**
  * Request body for an OpenAI-compatible chat. Reasoning models (gpt-oss, o-series, DeepSeek R1, Qwen3) spend part of the
  * token budget thinking before they answer: ask them to think briefly and give them room, or the answer comes back empty.
  */
 Map<String,Object> chatBody(String system,String user,int maxTokens,double temperature){
  Map<String,Object> body=new LinkedHashMap<>();
  body.put("model",model);body.put("temperature",temperature);
  body.put("messages",List.of(Map.of("role","system","content",system),Map.of("role","user","content",user)));
  if(reasoning(model)){body.put("max_tokens",Math.max(maxTokens,1500));body.put("reasoning_effort","low");}
  else body.put("max_tokens",maxTokens);
  return body;
 }
 static boolean reasoning(String model){
  String m=model==null?"":model.toLowerCase(Locale.ROOT);
  return m.contains("gpt-oss")||m.matches("(.*/)?o[1-9].*")||m.contains("deepseek-r1")||m.contains("qwen3");
 }

 /** OpenAI-compatible: POST /chat/completions, answer in choices[0].message.content */
 private String chat(String evidence){
  Map<String,Object> body=chatBody(COACH,evidence,320,0.2);
  Map<?,?> response=client.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(Map.class);
  if(response!=null&&response.get("choices") instanceof List<?> choices&&!choices.isEmpty()
     &&choices.get(0) instanceof Map<?,?> first&&first.get("message") instanceof Map<?,?> message&&message.get("content")!=null)
   return String.valueOf(message.get("content"));
  return "";
 }

 /** A plain-language reason for common provider errors; null when there is nothing more specific to say. */
 private String explain(int status){
  return switch(status){
   case 401,403->provider+" rejected the API key. Check LAKSHYA_AI_API_KEY.";
   case 404->provider+" does not offer the model \""+model+"\" at this address. Check LAKSHYA_AI_MODEL and LAKSHYA_AI_BASE_URL.";
   case 429->provider+"'s free limit was reached for now. Try again in a minute.";
   default->null;
  };
 }

 private static String providerName(String base){
  if(base.contains("groq.com"))return "Groq";
  if(base.contains("generativelanguage.googleapis.com"))return "Gemini";
  if(base.contains("openrouter.ai"))return "OpenRouter";
  if(base.contains("api.openai.com"))return "OpenAI";
  return "AI service";
 }
 private static String clamp(String value,int max){if(value==null)return "";return value.substring(0,Math.min(value.length(),max));}
 private static RestClient client(String url,String apiKey,Duration readTimeout){
  SimpleClientHttpRequestFactory timeouts=new SimpleClientHttpRequestFactory();
  timeouts.setConnectTimeout(Duration.ofSeconds(3));
  timeouts.setReadTimeout(readTimeout);
  RestClient.Builder builder=RestClient.builder().baseUrl(url).requestFactory(timeouts);
  if(apiKey!=null&&!apiKey.isBlank())builder.defaultHeader(HttpHeaders.AUTHORIZATION,"Bearer "+apiKey.strip());
  return builder.build();
 }
}
