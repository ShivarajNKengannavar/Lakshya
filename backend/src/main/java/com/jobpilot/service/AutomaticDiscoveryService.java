package com.jobpilot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpilot.entity.CandidateProfile;
import com.jobpilot.entity.JobListing;
import com.jobpilot.repository.JobRepository;
import com.jobpilot.repository.ProfileRepository;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Public, attribution-preserving remote-job discovery.
 * No company slugs or credentials required. Avoids scraping HTML and bypassing protections.
 * Himalayas caches data daily; therefore scheduled calls are limited to once a day.
 */
@Service
public class AutomaticDiscoveryService {
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
   .followRedirects(HttpClient.Redirect.NEVER).build();
 private final ObjectMapper mapper=new ObjectMapper();
 private volatile Instant lastSuccess;
 private volatile String lastError;
 private volatile int lastImported;
 public AutomaticDiscoveryService(JobRepository jobs,ProfileRepository profiles) {
  this.jobs=jobs;this.profiles=profiles;
 }
 public record DiscoverResult(int received,int imported,String provider,Instant refreshedAt,String error) {}
 public record DiscoveryStatus(Instant lastSuccess,int lastImported,String lastError,String provider) {}
 public DiscoveryStatus status(){return new DiscoveryStatus(lastSuccess,lastImported,lastError,"Himalayas (public remote jobs)");}
 public synchronized DiscoverResult refresh(){
  // Respect the provider's daily data cache; avoid excessive requests on button clicks.
  if(lastSuccess!=null && Duration.between(lastSuccess,Instant.now()).toHours()<23)
   return new DiscoverResult(0,0,"Himalayas",lastSuccess,"Already refreshed today; use the saved listings.");
  CandidateProfile profile=profiles.findById(1L).orElseGet(CandidateProfile::new);
  List<String> terms=keywords(profile.roles);
  int received=0,imported=0;
  String error=null;
  try {
   for(String term:terms) {
    String query=URLEncoder.encode(term,StandardCharsets.UTF_8);
    URI uri=URI.create("https://himalayas.app/jobs/api/search?q="+query+"&country=IN&sort=recent&page=1");
    HttpRequest request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(22))
      .header("Accept","application/json").header("User-Agent","JobPilotAI/0.4 (personal remote job search)")
      .GET().build();
    HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());
    if(response.statusCode()==429)throw new IllegalStateException("Himalayas rate limit reached; retry tomorrow");
    if(response.statusCode()!=200)throw new IllegalStateException("Himalayas returned HTTP "+response.statusCode());
    if(response.body().length()>8_000_000)throw new IllegalStateException("Feed response exceeded size limit");
    JsonNode root=mapper.readTree(response.body());
    JsonNode results=root.path("jobs");
    if(!results.isArray())throw new IllegalStateException("Unexpected feed format");
    received+=results.size();
    for(JsonNode item:results) {
     if(imported>=120)break;
     String external=DiscoveryService.trim(item.path("guid").asText(""),200);
     String title=DiscoveryService.trim(item.path("title").asText(""),250);
     String company=DiscoveryService.trim(item.path("companyName").asText(""),180);
     String url=item.path("applicationLink").asText("");
     if(external.isBlank()||title.isBlank()||company.isBlank()||!safeUrl(url))continue;
     // Hide expired listings; dates are epoch milliseconds in the public API.
     long expires=item.path("expiryDate").asLong(0);
     if(expires>0&&expires<Instant.now().getEpochSecond())continue;
     // Focus on entry-level applicants without pretending a senior role is suitable.
     JsonNode levels=item.path("seniority");
     if(levels.isArray()&&levels.size()>0){
      boolean entry=false;
      for(JsonNode level:levels){
       String tag=level.asText("").toLowerCase(Locale.ROOT);
       if(tag.contains("entry")||tag.contains("junior")||tag.contains("intern"))entry=true;
      }
      if(!entry)continue;
     }
     // Preserve existing saved/application-linked records when refreshing.
     JobListing job=jobs.findBySourceAndExternalId("HIMALAYAS",external).orElseGet(JobListing::new);
     job.source="HIMALAYAS";
     job.externalId=external;
     job.title=title;
     job.company=company;
     job.url=url;
     JsonNode countries=item.path("locationRestrictions");
     String location="Remote / India or worldwide";
     if(countries.isArray()&&countries.size()>0) {
      List<String> places=new ArrayList<>();
      for(JsonNode country:countries) {
       String name=country.isTextual()?country.asText(""):country.path("name").asText("");
       if(!name.isBlank()&&places.size()<5)places.add(name);
      }
      if(!places.isEmpty())location="Remote / "+String.join(", ",places);
     }
     job.location=DiscoveryService.trim(location,200);
     String description=item.path("description").asText(item.path("excerpt").asText(""));
     job.description=DiscoveryService.trim(description.replaceAll("<[^>]*>"," ").replaceAll("\\s+"," "),20000);
     job.updatedAt=Instant.now();
     jobs.save(job);imported++;
    }
   }
   lastSuccess=Instant.now();lastImported=imported;lastError=null;
  }catch(InterruptedException e){Thread.currentThread().interrupt();error="Discovery interrupted";}
   catch(Exception e){error=DiscoveryService.trim(e.getMessage()==null?"Discovery unavailable":e.getMessage(),250);}
  lastError=error;
  return new DiscoverResult(received,imported,"Himalayas",lastSuccess,error);
 }
 static List<String> keywords(String roles){
  LinkedHashSet<String> terms=new LinkedHashSet<>();
  if(roles!=null)for(String part:roles.split(",")){
   String term=part.trim();
   if(term.length()>=3&&term.length()<=60&&terms.size()<3)terms.add(term);
  }
  if(terms.isEmpty())terms.addAll(List.of("Java Developer","Software Engineer"));
  return List.copyOf(terms);
 }
 public static boolean safeUrl(String url){
  try {
   URI uri=URI.create(url);
   String host=uri.getHost();
   if(!"https".equalsIgnoreCase(uri.getScheme())||host==null||uri.getUserInfo()!=null)return false;
   String lower=host.toLowerCase(Locale.ROOT);
   if(lower.equals("localhost")||lower.endsWith(".local")||lower.endsWith(".internal")||lower.endsWith(".localhost"))return false;
   // Outbound application links can point to many employer-controlled domains; do not fetch those URLs.
   if(lower.matches("[0-9.]+")||lower.contains(":"))return false;
   return lower.contains(".");
  }catch(Exception e){return false;}
 }
}
