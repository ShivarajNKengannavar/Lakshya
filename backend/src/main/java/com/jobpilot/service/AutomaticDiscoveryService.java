package com.jobpilot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpilot.entity.CandidateProfile;
import com.jobpilot.entity.DiscoveryState;
import com.jobpilot.entity.JobListing;
import com.jobpilot.repository.DiscoveryStateRepository;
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
 private final DiscoveryStateRepository states;
 public AutomaticDiscoveryService(JobRepository jobs,ProfileRepository profiles,DiscoveryStateRepository states) {
  this.jobs=jobs;this.profiles=profiles;this.states=states;
 }
 /** skipped=true means no request was made because the same search already ran recently; not an error. */
 public record DiscoverResult(int received,int imported,String provider,Instant refreshedAt,String error,boolean skipped,String message) {
  public static DiscoverResult skipped(Instant at){
   return new DiscoverResult(0,0,"Himalayas",at,null,true,"Already refreshed today for these target roles; showing saved listings.");
  }
 }
 public record DiscoveryStatus(Instant lastSuccess,int lastImported,String lastError,String provider) {}
 private DiscoveryState state(){return states.findById(1L).orElseGet(DiscoveryState::new);}
 public DiscoveryStatus status(){
  DiscoveryState s=state();
  return new DiscoveryStatus(s.lastSuccess,s.lastImported,s.lastError,"Himalayas (public remote jobs)");
 }
 /** Respect the provider's daily cache, but re-query immediately if the user changed their target roles. */
 static boolean shouldSkip(DiscoveryState s,String query,Instant now){
  return s.lastSuccess!=null && query.equals(s.lastQuery)
    && Duration.between(s.lastSuccess,now).toHours()<23;
 }
 public synchronized DiscoverResult refresh(){
  CandidateProfile profile=profiles.findById(CandidateProfile.OWNER_ID).orElseGet(CandidateProfile::new);
  List<String> terms=keywords(profile.roles);
  if(terms.isEmpty())return new DiscoverResult(0,0,"Himalayas",null,null,true,"Add your target roles in Profile so JobPilot knows what to search for.");
  String country=country(profile.discoveryCountry);
  String level=level(profile.experienceLevel);
  // Any change to roles, country or level re-queries immediately.
  String searchKey=DiscoveryService.trim((String.join("|",terms)+"|"+country+"|"+level).toLowerCase(Locale.ROOT),250);
  DiscoveryState state=state();
  if(shouldSkip(state,searchKey,Instant.now()))return DiscoverResult.skipped(state.lastSuccess);
  int received=0,imported=0;
  String error=null;
  // The same listing often matches several target roles; import and count it once per run.
  Set<String> seen=new HashSet<>();
  try {
   for(String term:terms) {
    String query=URLEncoder.encode(term,StandardCharsets.UTF_8);
    URI uri=URI.create("https://himalayas.app/jobs/api/search?q="+query+(country.isEmpty()?"":"&country="+country)+"&sort=recent&page=1");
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
    imported+=importItems(results,level,seen,MAX_IMPORT_PER_RUN-imported);
   }
   state.lastSuccess=Instant.now();state.lastImported=imported;state.lastQuery=searchKey;
  }catch(InterruptedException e){Thread.currentThread().interrupt();error="Discovery interrupted";}
   catch(Exception e){error=DiscoveryService.trim(e.getMessage()==null?"Discovery unavailable":e.getMessage(),250);}
  state.lastError=error;
  states.save(state);
  return new DiscoverResult(received,imported,"Himalayas",state.lastSuccess,error,false,
    error==null?"Imported "+imported+" listings.":null);
 }
 static final int MAX_IMPORT_PER_RUN=120;
 /**
  * Saves feed items that pass the filters and were not already handled in this run (tracked in {@code seen}).
  * Returns how many distinct listings were saved, never more than {@code budget}.
  */
 int importItems(JsonNode results,String level,Set<String> seen,int budget){
  int saved=0;
  for(JsonNode item:results) {
   if(saved>=budget)break;
   String external=DiscoveryService.trim(item.path("guid").asText(""),200);
   String title=DiscoveryService.trim(TextCleaner.inline(item.path("title").asText("")),250);
   String company=DiscoveryService.trim(TextCleaner.inline(item.path("companyName").asText("")),180);
   String url=item.path("applicationLink").asText("");
   if(external.isBlank()||title.isBlank()||company.isBlank()||!safeUrl(url))continue;
   // Hide expired listings; expiryDate is a Unix timestamp in seconds.
   long expires=item.path("expiryDate").asLong(0);
   if(expires>0&&expires<Instant.now().getEpochSecond())continue;
   // Keep listings that match the owner's experience level (untagged listings are kept).
   List<String> tags=new ArrayList<>();
   for(JsonNode tag:item.path("seniority"))tags.add(tag.asText(""));
   if(!levelMatches(level,tags))continue;
   if(!seen.add(external))continue;
   // Preserve existing saved/application-linked records when refreshing.
   JobListing job=jobs.findBySourceAndExternalId("HIMALAYAS",external).orElseGet(JobListing::new);
   job.source="HIMALAYAS";
   job.externalId=external;
   job.title=title;
   job.company=company;
   job.url=url;
   JsonNode countries=item.path("locationRestrictions");
   String location="Remote";
   if(countries.isArray()&&countries.size()>0) {
    List<String> places=new ArrayList<>();
    for(JsonNode place:countries) {
     String name=place.isTextual()?place.asText(""):place.path("name").asText("");
     if(!name.isBlank()&&places.size()<5)places.add(name);
    }
    if(!places.isEmpty())location="Remote / "+String.join(", ",places);
   }
   job.location=DiscoveryService.trim(location,200);
   job.description=DiscoveryService.trim(TextCleaner.html(item.path("description").asText(item.path("excerpt").asText(""))),20000);
   job.updatedAt=Instant.now();
   jobs.save(job);saved++;
  }
  return saved;
 }
 /** Up to three target roles from the profile; empty when the owner has not set any. */
 static List<String> keywords(String roles){
  LinkedHashSet<String> terms=new LinkedHashSet<>();
  if(roles!=null)for(String part:roles.split(",")){
   String term=part.trim();
   if(term.length()>=3&&term.length()<=60&&terms.size()<3)terms.add(term);
  }
  return List.copyOf(terms);
 }
 /** Upper-case ISO alpha-2 code, or "" for worldwide. */
 static String country(String value){
  String c=value==null?"":value.strip().toUpperCase(Locale.ROOT);
  return c.matches("[A-Z]{2}")?c:"";
 }
 static String level(String value){
  String l=value==null?"":value.strip().toUpperCase(Locale.ROOT);
  return Set.of("ENTRY","MID","SENIOR","ANY").contains(l)?l:"ENTRY";
 }
 /** Provider seniority tags, e.g. "Entry-level", "Mid-level", "Senior", "Manager". */
 static boolean levelMatches(String level,List<String> tags){
  if("ANY".equals(level)||tags.isEmpty())return true;
  for(String raw:tags){
   String tag=raw.toLowerCase(Locale.ROOT);
   boolean hit=switch(level){
    case "ENTRY" -> tag.contains("entry")||tag.contains("junior")||tag.contains("intern")||tag.contains("graduate");
    case "MID" -> tag.contains("mid")||tag.contains("intermediate");
    case "SENIOR" -> tag.contains("senior")||tag.contains("lead")||tag.contains("staff")||tag.contains("principal")
      ||tag.contains("manager")||tag.contains("director")||tag.contains("executive");
    default -> true;
   };
   if(hit)return true;
  }
  return false;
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
