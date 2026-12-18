package com.jobpilot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpilot.entity.*;
import com.jobpilot.repository.*;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;

@Service
public class DiscoveryService {
 private final SourceRepository sources;
 private final JobRepository jobs;
 private final ObjectMapper mapper=new ObjectMapper();
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
 public DiscoveryService(SourceRepository s,JobRepository j){sources=s;jobs=j;}
 public record SyncReport(Long sourceId,int received,int saved,String error){}
 public static String trim(String s,int length){if(s==null)return "";s=s.strip();return s.length()>length?s.substring(0,length):s;}
 public static boolean allowedApplyUrl(String value){
  try {
   URI uri=URI.create(value);
   String host=uri.getHost();
   if(!"https".equalsIgnoreCase(uri.getScheme())||host==null)return false;
   host=host.toLowerCase(Locale.ROOT);
   return host.equals("boards.greenhouse.io")||host.equals("job-boards.greenhouse.io")||host.equals("jobs.lever.co")||host.endsWith(".greenhouse.io")||host.endsWith(".lever.co");
  }catch(Exception e){return false;}
 }
 public SyncReport sync(JobSource source) {
  if(!source.enabled)return new SyncReport(source.id,0,0,"Disabled source");
  int received=0,saved=0;String failure=null;
  try {
   String endpoint=switch(source.provider){
    case "GREENHOUSE" -> "https://boards-api.greenhouse.io/v1/boards/"+source.slug+"/jobs?content=true";
    case "LEVER" -> "https://api.lever.co/v0/postings/"+source.slug+"?mode=json";
    default -> throw new IllegalArgumentException("Unsupported provider");
   };
   HttpRequest req=HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(20))
     .header("Accept","application/json").header("User-Agent","JobPilot/0.3 (+personal job discovery)").GET().build();
   HttpResponse<String> res=http.send(req,HttpResponse.BodyHandlers.ofString());
   if(res.statusCode()!=200)throw new IllegalStateException("Provider returned HTTP "+res.statusCode());
   if(res.body().length()>7_000_000)throw new IllegalStateException("Provider response exceeds limit");
   JsonNode root=mapper.readTree(res.body());
   JsonNode list=source.provider.equals("GREENHOUSE")?root.path("jobs"):root;
   if(!list.isArray())throw new IllegalStateException("Unexpected provider response");
   received=list.size();
   for(JsonNode node:list){
    if(saved>=500)break;
    String external=node.path("id").asText("");
    String title=trim(TextCleaner.inline(node.path("title").asText("")),250);
    String url=source.provider.equals("GREENHOUSE")?node.path("absolute_url").asText(""):node.path("hostedUrl").asText("");
    if(external.isBlank()||title.isBlank()||!allowedApplyUrl(url))continue;
    String sourceKey=source.provider+":"+source.slug;
    JobListing job=jobs.findBySourceAndExternalId(sourceKey,external).orElseGet(JobListing::new);
    job.source=sourceKey;job.externalId=external;job.title=title;
    job.company=trim(TextCleaner.inline(source.label==null||source.label.isBlank()?source.slug:source.label),180);
    job.location=trim(source.provider.equals("GREENHOUSE")?node.path("location").path("name").asText("Not specified"):node.path("categories").path("location").asText("Not specified"),200);
    job.url=url;
    String desc=source.provider.equals("GREENHOUSE")?node.path("content").asText(""):node.path("descriptionPlain").asText("");
    job.description=trim(TextCleaner.html(desc),20000);
    job.updatedAt=Instant.now();
    jobs.save(job);saved++;
   }
   source.lastSync=Instant.now();
  }catch(InterruptedException e){Thread.currentThread().interrupt();failure="Request interrupted";}
   catch(Exception e){failure=trim(e.getMessage()==null?"Unable to reach provider":e.getMessage(),290);}
  source.lastError=failure;sources.save(source);
  return new SyncReport(source.id,received,saved,failure);
 }
 public List<SyncReport> syncAll(){
  List<SyncReport> reports=new ArrayList<>();
  for(JobSource s:sources.findAllByEnabledTrue())reports.add(sync(s));
  return reports;
 }
}
