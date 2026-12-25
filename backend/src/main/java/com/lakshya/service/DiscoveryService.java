package com.lakshya.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lakshya.entity.*;
import com.lakshya.repository.*;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

/**
 * Reads companies' public job boards on the application systems in {@link AtsLinks}: Greenhouse, Lever, Ashby,
 * Workable, SmartRecruiters and Recruitee. Official public posting APIs only (no HTML scraping, no logins).
 * Boards Lakshya found by itself ({@link JobSource#autoAdded}) import only jobs matching the owner's target roles.
 */
@Service
public class DiscoveryService {
 private final SourceRepository sources;
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final ObjectMapper mapper=new ObjectMapper();
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build();
 public DiscoveryService(SourceRepository s,JobRepository j,ProfileRepository p){sources=s;jobs=j;profiles=p;}
 public record SyncReport(Long sourceId,int received,int saved,String error){}
 public static String trim(String s,int length){if(s==null)return "";s=s.strip();return s.length()>length?s.substring(0,length):s;}
 /** Job links imported from company boards must point at a supported application form. */
 public static boolean allowedApplyUrl(String value){return AtsLinks.supported(value);}

 /** One posting in a provider-neutral shape. */
 public record Posting(String externalId,String title,String location,String url,String description){}

 private static final int MAX_PER_BOARD=500;

 public SyncReport sync(JobSource source) {
  if(!source.enabled)return new SyncReport(source.id,0,0,"Disabled source");
  int received=0,saved=0;String failure=null;
  try {
   List<String> roles=AutomaticDiscoveryService.keywords(profiles.findById(CandidateProfile.OWNER_ID).map(p->p.roles).orElse(""));
   List<Posting> postings=fetch(source,roles);
   received=postings.size();
   String sourceKey=source.provider+":"+source.slug;
   String company=trim(TextCleaner.inline(source.label==null||source.label.isBlank()?source.slug:source.label),180);
   for(Posting p:postings){
    if(saved>=MAX_PER_BOARD)break;
    String title=trim(TextCleaner.inline(p.title()),250);
    if(p.externalId().isBlank()||title.isBlank()||!allowedApplyUrl(p.url()))continue;
    // Boards found automatically can be large (thousands of jobs): keep only the owner's target roles.
    if(source.autoAdded&&!roles.isEmpty()&&!roleMatches(title,roles))continue;
    JobListing job=jobs.findBySourceAndExternalId(sourceKey,trim(p.externalId(),200)).orElseGet(JobListing::new);
    job.source=sourceKey;job.externalId=trim(p.externalId(),200);job.title=title;job.company=company;
    job.location=trim(p.location().isBlank()?"Not specified":p.location(),200);
    job.url=p.url();
    job.description=trim(TextCleaner.html(p.description()),20000);
    job.updatedAt=Instant.now();
    jobs.save(job);saved++;
   }
   source.lastSync=Instant.now();
  }catch(InterruptedException e){Thread.currentThread().interrupt();failure="Request interrupted";}
   catch(Exception e){failure=trim(e.getMessage()==null?"Unable to reach provider":e.getMessage(),290);}
  source.lastError=failure;sources.save(source);
  return new SyncReport(source.id,received,saved,failure);
 }

 private JsonNode get(String endpoint) throws Exception {
  HttpRequest req=HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(20))
    .header("Accept","application/json").header("User-Agent","Lakshya/0.5 (+personal job discovery)").GET().build();
  HttpResponse<String> res=http.send(req,HttpResponse.BodyHandlers.ofString());
  if(res.statusCode()==404)throw new IllegalStateException("Board not found: check the company's board name");
  if(res.statusCode()!=200)throw new IllegalStateException("Provider returned HTTP "+res.statusCode());
  if(res.body().length()>9_000_000)throw new IllegalStateException("Provider response exceeds limit");
  return mapper.readTree(res.body());
 }
 private static JsonNode array(JsonNode node){
  if(!node.isArray())throw new IllegalStateException("Unexpected provider response");
  return node;
 }
 private static String join(String... parts){
  return String.join(", ",Arrays.stream(parts).filter(s->s!=null&&!s.isBlank()&&!s.equals("null")).distinct().toList());
 }

 List<Posting> fetch(JobSource source,List<String> roles) throws Exception {
  String slug=source.slug;
  List<Posting> out=new ArrayList<>();
  switch(source.provider){
   case "GREENHOUSE" -> {
    for(JsonNode n:array(get("https://boards-api.greenhouse.io/v1/boards/"+slug+"/jobs?content=true").path("jobs")))
     out.add(new Posting(n.path("id").asText(""),n.path("title").asText(""),n.path("location").path("name").asText(""),
       n.path("absolute_url").asText(""),n.path("content").asText("")));
   }
   case "LEVER" -> {
    for(JsonNode n:array(get("https://api.lever.co/v0/postings/"+slug+"?mode=json")))
     out.add(new Posting(n.path("id").asText(""),n.path("text").asText(n.path("title").asText("")),
       n.path("categories").path("location").asText(""),n.path("hostedUrl").asText(""),n.path("descriptionPlain").asText("")));
   }
   case "ASHBY" -> {
    for(JsonNode n:array(get("https://api.ashbyhq.com/posting-api/job-board/"+slug).path("jobs"))){
     if(n.has("isListed")&&!n.path("isListed").asBoolean(true))continue;
     String where=join(n.path("location").asText(""),n.path("isRemote").asBoolean(false)?"Remote":"");
     out.add(new Posting(n.path("id").asText(""),n.path("title").asText(""),where,n.path("jobUrl").asText(""),
       n.path("descriptionPlain").asText(n.path("descriptionHtml").asText(""))));
    }
   }
   case "WORKABLE" -> {
    for(JsonNode n:array(get("https://apply.workable.com/api/v1/widget/accounts/"+slug+"?details=true").path("jobs"))){
     String where=join(n.path("city").asText(""),n.path("country").asText(""),n.path("telecommuting").asBoolean(false)?"Remote":"");
     out.add(new Posting(n.path("shortcode").asText(""),n.path("title").asText(""),where,n.path("url").asText(""),
       n.path("description").asText("")));
    }
   }
   case "SMARTRECRUITERS" -> {
    // Big employers list thousands of jobs: ask the API for the owner's target roles when known (up to 3 queries).
    List<String> queries=roles.isEmpty()?List.of(""):roles;
    Set<String> seen=new HashSet<>();
    for(String q:queries){
     String endpoint="https://api.smartrecruiters.com/v1/companies/"+slug+"/postings?limit=100"
       +(q.isBlank()?"":"&q="+URLEncoder.encode(q,StandardCharsets.UTF_8));
     for(JsonNode n:array(get(endpoint).path("content"))){
      String id=n.path("id").asText("");
      if(id.isBlank()||!seen.add(id))continue;
      String company=n.path("company").path("identifier").asText(slug);
      if(!company.matches("[A-Za-z0-9._-]{1,80}"))company=slug;
      JsonNode loc=n.path("location");
      String where=join(loc.path("city").asText(""),loc.path("country").asText("").toUpperCase(Locale.ROOT),
        loc.path("remote").asBoolean(false)?"Remote":"");
      // The list has no job text; these labels give the matcher something to work with.
      String about=join(n.path("function").path("label").asText(""),n.path("experienceLevel").path("label").asText(""),
        n.path("typeOfEmployment").path("label").asText(""),n.path("industry").path("label").asText(""));
      out.add(new Posting(id,n.path("name").asText(""),where,"https://jobs.smartrecruiters.com/"+company+"/"+id,about));
     }
    }
   }
   case "RECRUITEE" -> {
    for(JsonNode n:array(get("https://"+slug+".recruitee.com/api/offers/").path("offers"))){
     String offer=n.path("slug").asText("");
     if(offer.isBlank()||!offer.matches("[A-Za-z0-9._-]{1,200}"))continue;
     String where=join(n.path("location").asText(""),n.path("remote").asBoolean(false)?"Remote":"");
     out.add(new Posting(n.path("id").asText(""),n.path("title").asText(""),where,
       "https://"+slug+".recruitee.com/o/"+offer,n.path("description").asText("")+" "+n.path("requirements").asText("")));
    }
   }
   default -> throw new IllegalArgumentException("Unsupported provider");
  }
  return out;
 }

 /** Words that say nothing about which job it is. "Developer" and "engineer" count as the same word. */
 private static final Set<String> GENERIC=Set.of("engineer","software","senior","junior","sr","jr","lead","intern","internship",
   "trainee","associate","i","ii","iii","of","and","the","for","staff","principal","specialist","remote","fresher","entry","level");
 private static List<String> words(String s){
  List<String> out=new ArrayList<>();
  for(String w:s.toLowerCase(Locale.ROOT).split("[^a-z0-9+#.]+")){
   w=w.replaceAll("^\\.+|\\.+$","");
   if(w.isEmpty())continue;
   out.add(w.equals("developer")||w.equals("dev")||w.equals("developers")||w.equals("engineers")?"engineer":w);
  }
  return out;
 }
 /**
  * True when a job title fits one of the target roles: shares a distinctive word ("Java Developer" fits
  * "Senior Java Engineer"), or, for generic roles like "Software Engineer", contains all of its words.
  */
 public static boolean roleMatches(String title,List<String> roles){
  Set<String> have=new HashSet<>(words(title));
  for(String role:roles){
   List<String> all=words(role);
   if(all.isEmpty())continue;
   List<String> distinctive=all.stream().filter(w->!GENERIC.contains(w)).toList();
   if(distinctive.isEmpty()?have.containsAll(all):distinctive.stream().anyMatch(have::contains))return true;
  }
  return false;
 }

 public List<SyncReport> syncAll(){
  List<SyncReport> reports=new ArrayList<>();
  for(JobSource s:sources.findAllByEnabledTrue())reports.add(sync(s));
  return reports;
 }
}
