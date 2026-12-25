package com.lakshya.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lakshya.entity.CandidateProfile;
import com.lakshya.entity.DiscoveryState;
import com.lakshya.entity.JobListing;
import com.lakshya.entity.JobSource;
import com.lakshya.repository.DiscoveryStateRepository;
import com.lakshya.repository.JobRepository;
import com.lakshya.repository.ProfileRepository;
import com.lakshya.repository.SourceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Daily job search across public job feeds, through their official APIs (no HTML scraping, no logins, no bypassing
 * protections), with each source's attribution kept (their job links point back to them):
 *   Himalayas, Remotive, RemoteOK, Arbeitnow (no key needed); Adzuna and Jooble (free API keys, optional).
 * Feed listings link to the feed's own page, so they are "Apply yourself" jobs. When a listing links to a company's
 * application system (Greenhouse, Lever, Ashby, Workable, SmartRecruiters, Recruitee), that company's public board is
 * added automatically, so its matching jobs arrive with direct application links that auto-apply can fill.
 * LinkedIn, Naukri, Indeed and similar sites are not searched: their terms forbid automated access.
 */
@Service
public class AutomaticDiscoveryService {
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final DiscoveryStateRepository states;
 private final SourceRepository sources;      // null in unit tests: no board finding
 private final DiscoveryService boards;       // null in unit tests
 private final String adzunaId,adzunaKey,joobleKey;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
   .followRedirects(HttpClient.Redirect.NEVER).build();
 private final ObjectMapper mapper=new ObjectMapper();

 @Autowired
 public AutomaticDiscoveryService(JobRepository jobs,ProfileRepository profiles,DiscoveryStateRepository states,
   SourceRepository sources,DiscoveryService boards,
   @Value("${lakshya.adzuna.app-id:}") String adzunaId,@Value("${lakshya.adzuna.app-key:}") String adzunaKey,
   @Value("${lakshya.jooble.key:}") String joobleKey) {
  this.jobs=jobs;this.profiles=profiles;this.states=states;this.sources=sources;this.boards=boards;
  this.adzunaId=clean(adzunaId);this.adzunaKey=clean(adzunaKey);this.joobleKey=clean(joobleKey);
 }
 /** Feeds only (unit tests). */
 public AutomaticDiscoveryService(JobRepository jobs,ProfileRepository profiles,DiscoveryStateRepository states) {
  this(jobs,profiles,states,null,null,"","","");
 }
 private static String clean(String v){return v==null?"":v.strip();}
 private boolean adzuna(){return !adzunaId.isEmpty()&&!adzunaKey.isEmpty();}
 private boolean jooble(){return joobleKey.matches("[A-Za-z0-9-]{8,80}");}

 /** skipped=true means no request was made because the same search already ran recently; not an error. */
 public record DiscoverResult(int received,int imported,String provider,Instant refreshedAt,String error,boolean skipped,String message) {
  public static DiscoverResult skipped(Instant at,String provider){
   return new DiscoverResult(0,0,provider,at,null,true,"Already refreshed today for these target roles; showing saved listings.");
  }
 }
 public record DiscoveryStatus(Instant lastSuccess,int lastImported,String lastError,String provider) {}
 private DiscoveryState state(){return states.findById(1L).orElseGet(DiscoveryState::new);}
 /** The feeds searched, e.g. "Himalayas, Remotive, RemoteOK, Arbeitnow, Adzuna". */
 public String providers(){
  return "Himalayas, Remotive, RemoteOK, Arbeitnow"+(adzuna()?", Adzuna":"")+(jooble()?", Jooble":"");
 }
 public DiscoveryStatus status(){
  DiscoveryState s=state();
  return new DiscoveryStatus(s.lastSuccess,s.lastImported,s.lastError,providers()+" + company boards");
 }
 /** Respect the providers' daily caches, but re-query immediately if the user changed their target roles. */
 static boolean shouldSkip(DiscoveryState s,String query,Instant now){
  return s.lastSuccess!=null && query.equals(s.lastQuery)
    && Duration.between(s.lastSuccess,now).toHours()<23;
 }

 static final int MAX_IMPORT_PER_RUN=120;   // per feed
 static final int MAX_AUTO_BOARDS=60, NEW_BOARDS_PER_RUN=8;

 /** One search run: everything found is counted once, wherever it came from. */
 private static final class Run {
  final Set<String> seen=new HashSet<>();
  final Map<String,String> atsLinks=new LinkedHashMap<>();   // link -> company, for board finding
  final Map<String,Set<String>> titles=new LinkedHashMap<>(); // company -> job titles seen in feeds, for board probing
  final List<String> problems=new ArrayList<>();
  final List<String> ok=new ArrayList<>();
  int received,imported;
  void link(String url,String company){if(url!=null&&company!=null&&!company.isBlank()&&atsLinks.size()<400)atsLinks.putIfAbsent(url,company);}
  void title(String company,String title){if(titles.size()<300||titles.containsKey(company))titles.computeIfAbsent(company,c->new LinkedHashSet<>()).add(title);}
 }

 public synchronized DiscoverResult refresh(){
  CandidateProfile profile=profiles.findById(CandidateProfile.OWNER_ID).orElseGet(CandidateProfile::new);
  List<String> terms=keywords(profile.roles);
  if(terms.isEmpty())return new DiscoverResult(0,0,providers(),null,null,true,"Add your target roles in Profile so Lakshya knows what to search for.");
  String country=country(profile.discoveryCountry);
  String level=level(profile.experienceLevel);
  // Any change to roles, country or level re-queries immediately.
  String searchKey=DiscoveryService.trim((String.join("|",terms)+"|"+country+"|"+level).toLowerCase(Locale.ROOT),250);
  DiscoveryState state=state();
  if(shouldSkip(state,searchKey,Instant.now()))return DiscoverResult.skipped(state.lastSuccess,providers());

  Run run=new Run();
  feed(run,"Himalayas",()->himalayas(run,terms,country,level));
  feed(run,"Remotive",()->remotive(run,terms));
  feed(run,"RemoteOK",()->remoteOk(run,terms));
  feed(run,"Arbeitnow",()->arbeitnow(run,terms,country));
  if(adzuna())feed(run,"Adzuna",()->adzunaSearch(run,terms,country));
  if(jooble())feed(run,"Jooble",()->joobleSearch(run,terms,country));
  int newBoards=findBoards(run,terms);

  String error=run.ok.isEmpty()?DiscoveryService.trim(String.join("; ",run.problems),250):null;
  if(error==null){state.lastSuccess=Instant.now();state.lastImported=run.imported;state.lastQuery=searchKey;}
  state.lastError=error;
  states.save(state);
  String message=null;
  if(error==null){
   message="Imported "+run.imported+" listings from "+String.join(", ",run.ok)+"."
     +(newBoards>0?" Found "+newBoards+" new company board"+(newBoards==1?"":"s")+" to search directly.":"")
     +(run.problems.isEmpty()?"":" Not reachable this time: "+String.join("; ",run.problems)+".");
   message=DiscoveryService.trim(message,600);
  }
  return new DiscoverResult(run.received,run.imported,providers(),state.lastSuccess,error,false,message);
 }

 interface FeedCall{void run() throws Exception;}
 /** A failing feed never stops the others. */
 private void feed(Run run,String name,FeedCall call){
  try{call.run();run.ok.add(name);}
  catch(InterruptedException e){Thread.currentThread().interrupt();run.problems.add(name+": interrupted");}
  catch(Exception e){run.problems.add(name+": "+DiscoveryService.trim(e.getMessage()==null?"unavailable":e.getMessage(),120));}
 }

 private JsonNode get(String name,String url) throws Exception {return send(name,HttpRequest.newBuilder(URI.create(url)).GET());}
 private JsonNode send(String name,HttpRequest.Builder builder) throws Exception {
  HttpRequest request=builder.timeout(Duration.ofSeconds(22))
    .header("Accept","application/json").header("User-Agent","Lakshya/0.5 (personal job search)").build();
  HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());
  if(response.statusCode()==429)throw new IllegalStateException("rate limit reached; retry tomorrow");
  if(response.statusCode()==401||response.statusCode()==403)throw new IllegalStateException("access refused (check the API key)");
  if(response.statusCode()!=200)throw new IllegalStateException(name+" returned HTTP "+response.statusCode());
  if(response.body().length()>9_000_000)throw new IllegalStateException("response exceeded size limit");
  return mapper.readTree(response.body());
 }

 // ---- Himalayas: remote jobs, direct application links -------------------------------------------------------------
 private void himalayas(Run run,List<String> terms,String country,String level) throws Exception {
  for(String term:terms){
   String q=URLEncoder.encode(term,StandardCharsets.UTF_8);
   JsonNode results=get("Himalayas","https://himalayas.app/jobs/api/search?q="+q+(country.isEmpty()?"":"&country="+country)+"&sort=recent&page=1").path("jobs");
   if(!results.isArray())throw new IllegalStateException("unexpected feed format");
   run.received+=results.size();
   run.imported+=importItems(results,level,run.seen,MAX_IMPORT_PER_RUN,run);
  }
 }
 /**
  * Saves Himalayas items that pass the filters and were not already handled in this run (tracked in {@code seen}).
  * Returns how many distinct listings were saved, never more than {@code budget}.
  */
 int importItems(JsonNode results,String level,Set<String> seen,int budget){return importItems(results,level,seen,budget,null);}
 private int importItems(JsonNode results,String level,Set<String> seen,int budget,Run run){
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
   String description=item.path("description").asText(item.path("excerpt").asText(""));
   store("HIMALAYAS",external,title,company,location,url,description);
   if(run!=null){run.link(url,company);links(run,description,company);run.title(company,title);}
   saved++;
  }
  return saved;
 }

 // ---- Remotive: remote jobs; links go to Remotive (their terms ask for that) --------------------------------------
 private void remotive(Run run,List<String> terms) throws Exception {
  for(String term:terms){
   JsonNode list=get("Remotive","https://remotive.com/api/remote-jobs?limit=50&search="+URLEncoder.encode(term,StandardCharsets.UTF_8)).path("jobs");
   if(!list.isArray())throw new IllegalStateException("unexpected feed format");
   run.received+=list.size();
   int saved=0;
   for(JsonNode n:list){
    if(saved>=MAX_IMPORT_PER_RUN)break;
    String where=n.path("candidate_required_location").asText("");
    if(put(run,"REMOTIVE",n.path("id").asText(""),n.path("title").asText(""),n.path("company_name").asText(""),
      where.isBlank()?"Remote":"Remote / "+where,n.path("url").asText(""),n.path("description").asText("")))saved++;
   }
   run.imported+=saved;
  }
 }

 // ---- RemoteOK: one list of recent remote jobs, filtered here by role; links go to RemoteOK -----------------------
 private void remoteOk(Run run,List<String> terms) throws Exception {
  JsonNode list=get("RemoteOK","https://remoteok.com/api");
  if(!list.isArray())throw new IllegalStateException("unexpected feed format");
  int saved=0;
  for(JsonNode n:list){
   if(!n.has("position"))continue;   // the first element is the API's legal notice
   run.received++;
   if(saved>=MAX_IMPORT_PER_RUN||!DiscoveryService.roleMatches(n.path("position").asText(""),terms))continue;
   String where=n.path("location").asText("");
   if(put(run,"REMOTEOK",n.path("id").asText(""),n.path("position").asText(""),n.path("company").asText(""),
     where.isBlank()?"Remote":"Remote / "+where,n.path("url").asText(""),n.path("description").asText("")))saved++;
  }
  run.imported+=saved;
 }

 // ---- Arbeitnow: European jobs (mostly Germany); outside Germany only remote ones are kept ------------------------
 private void arbeitnow(Run run,List<String> terms,String country) throws Exception {
  JsonNode list=get("Arbeitnow","https://www.arbeitnow.com/api/job-board-api?page=1").path("data");
  if(!list.isArray())throw new IllegalStateException("unexpected feed format");
  run.received+=list.size();
  boolean remoteOnly=!country.isEmpty()&&!country.equals("DE");
  int saved=0;
  for(JsonNode n:list){
   if(saved>=MAX_IMPORT_PER_RUN)break;
   boolean remote=n.path("remote").asBoolean(false);
   if(remoteOnly&&!remote)continue;
   if(!DiscoveryService.roleMatches(n.path("title").asText(""),terms))continue;
   String where=n.path("location").asText("");
   if(put(run,"ARBEITNOW",n.path("slug").asText(""),n.path("title").asText(""),n.path("company_name").asText(""),
     remote?(where.isBlank()?"Remote":"Remote / "+where):where,n.path("url").asText(""),n.path("description").asText("")))saved++;
  }
  run.imported+=saved;
 }

 // ---- Adzuna (free key): national job search incl. India; links go through Adzuna ---------------------------------
 static final Set<String> ADZUNA_COUNTRIES=Set.of("at","au","be","br","ca","ch","de","es","fr","gb","in","it","mx","nl","nz","pl","sg","us","za");
 private void adzunaSearch(Run run,List<String> terms,String country) throws Exception {
  String cc=country.isEmpty()?"in":country.toLowerCase(Locale.ROOT);
  if(cc.equals("uk"))cc="gb";
  if(!ADZUNA_COUNTRIES.contains(cc))throw new IllegalStateException("not available for this country");
  for(String term:terms){
   JsonNode list=get("Adzuna","https://api.adzuna.com/v1/api/jobs/"+cc+"/search/1?results_per_page=50&max_days_old=21"
     +"&app_id="+URLEncoder.encode(adzunaId,StandardCharsets.UTF_8)+"&app_key="+URLEncoder.encode(adzunaKey,StandardCharsets.UTF_8)
     +"&what="+URLEncoder.encode(term,StandardCharsets.UTF_8)).path("results");
   if(!list.isArray())throw new IllegalStateException("unexpected feed format");
   run.received+=list.size();
   int saved=0;
   for(JsonNode n:list){
    if(saved>=MAX_IMPORT_PER_RUN)break;
    if(put(run,"ADZUNA",n.path("id").asText(""),n.path("title").asText(""),n.path("company").path("display_name").asText(""),
      n.path("location").path("display_name").asText(""),n.path("redirect_url").asText(""),n.path("description").asText("")))saved++;
   }
   run.imported+=saved;
  }
 }

 // ---- Jooble (free key): aggregated national job search; links go to Jooble --------------------------------------
 private void joobleSearch(Run run,List<String> terms,String country) throws Exception {
  String where=country.isEmpty()?"":Locale.of("",country).getDisplayCountry(Locale.ENGLISH);
  for(String term:terms){
   String body=mapper.createObjectNode().put("keywords",term).put("location",where).put("page","1").toString();
   JsonNode list=send("Jooble",HttpRequest.newBuilder(URI.create("https://jooble.org/api/"+joobleKey))
     .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body))).path("jobs");
   if(!list.isArray())throw new IllegalStateException("unexpected feed format");
   run.received+=list.size();
   int saved=0;
   for(JsonNode n:list){
    if(saved>=MAX_IMPORT_PER_RUN)break;
    if(put(run,"JOOBLE",n.path("id").asText(""),n.path("title").asText(""),n.path("company").asText(""),
      n.path("location").asText(""),n.path("link").asText(""),n.path("snippet").asText("")))saved++;
   }
   run.imported+=saved;
  }
 }

 /** Validates and saves one feed listing once per run; also notes company application links it mentions. */
 private boolean put(Run run,String source,String id,String rawTitle,String rawCompany,String location,String url,String description){
  String external=DiscoveryService.trim(id,200);
  String title=DiscoveryService.trim(TextCleaner.inline(rawTitle),250);
  String company=DiscoveryService.trim(TextCleaner.inline(rawCompany),180);
  if(external.isBlank()||title.isBlank()||company.isBlank()||!safeUrl(url))return false;
  if(!run.seen.add(source+":"+external))return false;
  store(source,external,title,company,location,url,description);
  links(run,description,company);
  run.title(company,title);
  return true;
 }
 private void store(String source,String external,String title,String company,String location,String url,String description){
  // Preserve existing saved/application-linked records when refreshing.
  JobListing job=jobs.findBySourceAndExternalId(source,external).orElseGet(JobListing::new);
  job.source=source;job.externalId=external;job.title=title;job.company=company;job.url=url;
  job.location=DiscoveryService.trim(location==null||location.isBlank()?"Not specified":TextCleaner.inline(location),200);
  job.description=DiscoveryService.trim(TextCleaner.html(description),20000);
  job.updatedAt=Instant.now();
  jobs.save(job);
 }

 private static final Pattern LINK=Pattern.compile("https://[A-Za-z0-9.-]+/[^\\s\"'<>)\\]]*");
 /** Company application-system links mentioned in a job description (e.g. "apply at jobs.lever.co/acme/..."). */
 private static void links(Run run,String description,String company){
  if(description==null||description.isEmpty())return;
  Matcher m=LINK.matcher(description.length()>40000?description.substring(0,40000):description);
  for(int i=0;m.find()&&i<20;i++){
   String url=m.group().replace("&amp;","&");
   if(AtsLinks.supported(url))run.link(url,company);
  }
 }

 static final int PROBES_PER_RUN=30;
 static final List<String> PROBE_PROVIDERS=List.of("GREENHOUSE","LEVER","ASHBY");

 /**
  * Adds company boards (at most {@value #NEW_BOARDS_PER_RUN} per run and {@value #MAX_AUTO_BOARDS} in total) and reads
  * them straight away, so their matching jobs arrive with direct application links. Two ways, both through the
  * providers' official public APIs:
  *  1. application links seen in this run (a job or its description links to e.g. jobs.lever.co/acme/...);
  *  2. for companies the feeds show hiring for the owner's roles, ask Greenhouse, Lever and Ashby whether the company
  *     has a public board, and add it only if that board lists the same job title (so "Acme" is the right Acme).
  * Returns how many boards were added.
  */
 private int findBoards(Run run,List<String> roles){
  if(sources==null||boards==null)return 0;
  long existing=sources.countByAutoAddedTrueAndFromContactsFalse();
  List<JobSource> added=new ArrayList<>();
  java.util.function.Predicate<AtsLinks.Board> known=b->sources.findByProviderAndSlug(b.provider(),b.slug()).isPresent()
    ||added.stream().anyMatch(s->s.provider.equals(b.provider())&&s.slug.equals(b.slug()));
  java.util.function.BooleanSupplier full=()->added.size()>=NEW_BOARDS_PER_RUN||existing+added.size()>=MAX_AUTO_BOARDS;
  Set<String> companiesWithBoard=new HashSet<>();
  for(Map.Entry<String,String> e:run.atsLinks.entrySet()){
   if(full.getAsBoolean())break;
   Optional<AtsLinks.Board> board=AtsLinks.board(e.getKey());
   if(board.isEmpty())continue;
   companiesWithBoard.add(e.getValue());
   if(known.test(board.get()))continue;
   added.add(addBoard(board.get(),e.getValue()));
  }
  // Probe companies in parallel (each provider answers "found" or "not found" quickly); add sequentially.
  List<Map.Entry<String,Set<String>>> toProbe=run.titles.entrySet().stream()
    .filter(e->!companiesWithBoard.contains(e.getKey())&&e.getValue().stream().anyMatch(t->DiscoveryService.roleMatches(t,roles)))
    .limit(PROBES_PER_RUN).toList();
  if(!toProbe.isEmpty()&&!full.getAsBoolean()){
   long deadline=System.nanoTime()+Duration.ofSeconds(45).toNanos();
   try(var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()){
    List<java.util.concurrent.Future<Optional<AtsLinks.Board>>> found=new ArrayList<>();
    for(Map.Entry<String,Set<String>> e:toProbe)found.add(pool.submit(()->probe(e.getValue(),e.getKey(),roles)));
    for(int k=0;k<found.size();k++){
     Optional<AtsLinks.Board> board;
     try{board=found.get(k).get(Math.max(1,deadline-System.nanoTime()),java.util.concurrent.TimeUnit.NANOSECONDS);}
     catch(InterruptedException ex){Thread.currentThread().interrupt();break;}
     catch(Exception ex){found.get(k).cancel(true);continue;}   // too slow or failed: try again on another day
     if(board.isPresent()&&!full.getAsBoolean()&&!known.test(board.get()))added.add(addBoard(board.get(),toProbe.get(k).getKey()));
    }
    found.forEach(f->f.cancel(true));
   }
  }
  long started=System.nanoTime();
  for(JobSource s:added){
   if(Duration.ofNanos(System.nanoTime()-started).toSeconds()>75)break;   // the rest are read at the next 6-hourly board sync
   DiscoveryService.SyncReport r=boards.sync(s);
   run.imported+=r.saved();
  }
  return added.size();
 }
 private JobSource addBoard(AtsLinks.Board b,String company){
  JobSource s=new JobSource(b.provider(),b.slug(),DiscoveryService.trim(TextCleaner.inline(company),160));
  s.autoAdded=true;
  return sources.save(s);
 }
 /** The company's board on Greenhouse, Lever or Ashby, if one exists and lists one of the titles seen in the feeds. */
 private Optional<AtsLinks.Board> probe(Set<String> titles,String company,List<String> roles){
  for(String slug:slugs(company))for(String provider:PROBE_PROVIDERS){
   if(Thread.currentThread().isInterrupted())return Optional.empty();
   if(!AtsLinks.validSlug(provider,slug))continue;
   try{
    List<DiscoveryService.Posting> postings=boards.fetch(new JobSource(provider,slug,company),roles);
    if(postings.stream().anyMatch(p->titles.stream().anyMatch(t->sameTitle(t,p.title()))))return Optional.of(new AtsLinks.Board(provider,slug));
   }catch(InterruptedException ex){Thread.currentThread().interrupt();return Optional.empty();}
    catch(Exception ex){/* no such board on this provider */}
  }
  return Optional.empty();
 }
 /** Likely board names for a company: "Velocix R&D Ltd" gives "velocixrd" and "velocix-rd" (legal suffixes dropped). */
 static List<String> slugs(String company){
  String base=company.toLowerCase(Locale.ROOT).replace("&","").replaceAll("\\(.*?\\)"," ")
    .replaceAll("\\b(inc|llc|ltd|limited|gmbh|corp|corporation|co|plc|pvt|private|s\\.?a|b\\.?v|ag|technologies|labs|hq)\\b\\.?"," ")
    .replaceAll("[^a-z0-9 ]+"," ").strip().replaceAll("\\s+"," ");
  if(base.isEmpty())return List.of();
  LinkedHashSet<String> out=new LinkedHashSet<>();
  out.add(base.replace(" ",""));
  if(base.contains(" "))out.add(base.replace(" ","-"));
  return out.stream().filter(x->x.length()>=2&&x.length()<=60).limit(2).toList();
 }
 /** Same job, allowing small differences ("Senior Java Engineer (Remote)" vs "Senior Java Engineer"). */
 static boolean sameTitle(String a,String b){
  Set<String> x=titleWords(a),y=titleWords(b);
  if(x.isEmpty()||y.isEmpty())return false;
  Set<String> both=new HashSet<>(x);both.retainAll(y);
  Set<String> any=new HashSet<>(x);any.addAll(y);
  return both.size()*10>=any.size()*7;   // at least 70% of the words in common
 }
 private static Set<String> titleWords(String s){
  Set<String> out=new HashSet<>();
  for(String w:(s==null?"":s).toLowerCase(Locale.ROOT).split("[^a-z0-9+#]+"))
   if(w.length()>1&&!Set.of("remote","hybrid","onsite","full","time","fulltime","contract","the","and","of","in","for","m","f","w","d").contains(w))out.add(w);
  return out;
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
