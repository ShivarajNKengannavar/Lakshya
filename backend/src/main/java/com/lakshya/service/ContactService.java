package com.lakshya.service;

import com.lakshya.entity.*;
import com.lakshya.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Recruiter contacts from the owner's own list (a CSV export, e.g. from Google Sheets).
 * <ul>
 *  <li>Import keeps only what outreach needs: name, title, work email, LinkedIn, city and company.
 *      Phone numbers and personal emails are never stored.</li>
 *  <li>Each company is checked once for a public Greenhouse, Lever or Ashby board (the website gives the board name:
 *      acko.com gives "acko"); boards found are added as job sources, so their role-matching jobs arrive daily.</li>
 *  <li>Jobs at a listed company show its contacts, so the owner can write to the right person themselves.</li>
 * </ul>
 * Nothing is ever sent to these people by Lakshya.
 */
@Service
public class ContactService {
 static final int MAX_ROWS=10_000, MAX_CONTACTS=20_000, CHECK_THREADS=12;
 static final List<String> BOARD_PROVIDERS=List.of("GREENHOUSE","LEVER","ASHBY");
 private static final Logger log=LoggerFactory.getLogger(ContactService.class);
 private static final Pattern EMAIL=Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]{2,}$");
 /** A board counts as the company's when one of its jobs is in India or remote (the list is of Indian companies),
  *  or when the board name is the company's own website name and long enough not to be a common word. */
 private static final List<String> INDIA=List.of("india","bengaluru","bangalore","mumbai","delhi","gurgaon","gurugram","noida",
   "hyderabad","pune","chennai","kolkata","ahmedabad","jaipur","kochi","chandigarh","indore","coimbatore","remote");

 private final TargetCompanyRepository companies;
 private final RecruiterContactRepository contacts;
 private final SourceRepository sources;
 private final JobRepository jobs;
 private final ProfileRepository profiles;
 private final DiscoveryService boards;
 private final AtomicBoolean checking=new AtomicBoolean();
 private final AtomicInteger checkDone=new AtomicInteger();
 private volatile int checkTotal;
 private volatile Instant lastCheck;

 public ContactService(TargetCompanyRepository companies,RecruiterContactRepository contacts,SourceRepository sources,
   JobRepository jobs,ProfileRepository profiles,DiscoveryService boards){
  this.companies=companies;this.contacts=contacts;this.sources=sources;this.jobs=jobs;this.profiles=profiles;this.boards=boards;
 }

 public record ImportResult(int rows,int added,int duplicates,int skipped,int companies,int newCompanies){}
 public record Summary(long contacts,long contacted,long companies,long checked,long boardsFound,boolean checking,int progress,int total,Instant lastCheck){}
 public record ContactView(Long id,String fullName,String firstName,String title,String email,String linkedinUrl,String city,String company,Instant contactedAt){}

 /* ---------------- import ---------------- */

 @Transactional
 public ImportResult importCsv(String text){
  List<List<String>> rows=parseCsv(text==null?"":text);
  if(rows.isEmpty())throw new IllegalArgumentException("The file is empty.");
  Map<String,Integer> col=columns(rows.get(0));
  if(!col.containsKey("company")||!(col.containsKey("full")||col.containsKey("first")))
   throw new IllegalArgumentException("The file needs at least a company column and a name column (for example \"Company Name\" and \"Full Name\").");
  if(rows.size()-1>MAX_ROWS)throw new IllegalArgumentException("Up to "+MAX_ROWS+" rows at a time, please split the file.");
  if(contacts.count()+rows.size()-1>MAX_CONTACTS)throw new IllegalArgumentException("Lakshya keeps at most "+MAX_CONTACTS+" contacts.");
  Set<String> emails=new HashSet<>(contacts.allEmails()), links=new HashSet<>(contacts.allLinkedin());
  Map<String,TargetCompany> byDomain=new HashMap<>();
  int added=0,duplicates=0,skipped=0,newCompanies=0;
  List<RecruiterContact> batch=new ArrayList<>();
  for(List<String> r:rows.subList(1,rows.size())){
   String company=clip(cell(r,col,"company"),160);
   String first=clip(cell(r,col,"first"),80), last=cell(r,col,"last");
   String full=clip(cell(r,col,"full"),160);
   if(full.isBlank())full=clip((first+" "+last).strip(),160);
   String email=cell(r,col,"email").toLowerCase(Locale.ROOT);
   if(!EMAIL.matcher(email).matches()||email.length()>200)email="";
   String linkedin=linkedin(cell(r,col,"linkedin"));
   if(company.isBlank()||full.isBlank()||(email.isBlank()&&linkedin.isBlank())){skipped++;continue;}
   if((!email.isBlank()&&emails.contains(email))||(!linkedin.isBlank()&&links.contains(linkedin.toLowerCase(Locale.ROOT)))){duplicates++;continue;}
   String domain=domain(cell(r,col,"website"),company);
   TargetCompany c=byDomain.get(domain);
   if(c==null){
    c=companies.findByDomain(domain).orElse(null);
    if(c==null){c=companies.save(new TargetCompany(company,domain));newCompanies++;}
    byDomain.put(domain,c);
   }
   RecruiterContact p=new RecruiterContact();
   p.companyId=c.id;p.fullName=full;p.firstName=first.isBlank()?full.split("\\s+")[0]:first;
   p.title=clip(cell(r,col,"title"),200);p.email=email.isBlank()?null:email;
   p.linkedinUrl=linkedin.isBlank()?null:linkedin;p.city=clip(cell(r,col,"city"),100);
   batch.add(p);added++;
   if(!email.isBlank())emails.add(email);
   if(!linkedin.isBlank())links.add(linkedin.toLowerCase(Locale.ROOT));
  }
  contacts.saveAll(batch);
  return new ImportResult(rows.size()-1,added,duplicates,skipped,byDomain.size(),newCompanies);
 }

 /** RFC 4180 CSV: quoted fields, doubled quotes, commas and line breaks inside quotes; a leading BOM is ignored. */
 static List<List<String>> parseCsv(String text){
  List<List<String>> rows=new ArrayList<>();
  List<String> row=new ArrayList<>();
  StringBuilder cell=new StringBuilder();
  boolean quoted=false;
  int i=text.startsWith("\uFEFF")?1:0;
  for(;i<text.length();i++){
   char ch=text.charAt(i);
   if(quoted){
    if(ch=='"'){
     if(i+1<text.length()&&text.charAt(i+1)=='"'){cell.append('"');i++;}else quoted=false;
    }else cell.append(ch);
   }else if(ch=='"')quoted=true;
   else if(ch==','){row.add(cell.toString());cell.setLength(0);}
   else if(ch=='\n'||ch=='\r'){
    if(ch=='\r'&&i+1<text.length()&&text.charAt(i+1)=='\n')i++;
    row.add(cell.toString());cell.setLength(0);
    if(row.stream().anyMatch(s->!s.isBlank()))rows.add(row);
    row=new ArrayList<>();
   }else cell.append(ch);
  }
  row.add(cell.toString());
  if(row.stream().anyMatch(s->!s.isBlank()))rows.add(row);
  return rows;
 }

 /** Which column holds what, from common header names (Apollo, LinkedIn Sales Navigator, hand-made sheets). */
 static Map<String,Integer> columns(List<String> header){
  Map<String,List<String>> names=Map.of(
   "full",List.of("full name","name","contact name"),
   "first",List.of("first name","firstname"),
   "last",List.of("last name","lastname","surname"),
   "email",List.of("email","work email","email address","business email"),
   "company",List.of("company name","company","organization","organisation","account name"),
   "title",List.of("title","job title","designation","position"),
   "linkedin",List.of("linkedin link","linkedin","linkedin url","person linkedin url","linkedin profile"),
   "city",List.of("lead city","city","location"),
   "website",List.of("company website short","company website full","company website","website","domain","company domain"));
  Map<String,Integer> out=new HashMap<>();
  for(Map.Entry<String,List<String>> e:names.entrySet())
   for(String candidate:e.getValue()){
    int at=-1;
    for(int k=0;k<header.size();k++)if(header.get(k).strip().toLowerCase(Locale.ROOT).equals(candidate)){at=k;break;}
    if(at>=0){out.put(e.getKey(),at);break;}
   }
  return out;
 }
 private static String cell(List<String> row,Map<String,Integer> col,String key){
  Integer k=col.get(key);
  return k==null||k>=row.size()?"":TextCleaner.inline(row.get(k)).strip();
 }
 private static String clip(String s,int max){return s==null?"":s.length()<=max?s:s.substring(0,max);}
 /** A LinkedIn profile address over https, or "" when it is not one. */
 static String linkedin(String value){
  String v=value==null?"":value.strip();
  if(v.isEmpty())return "";
  if(!v.startsWith("http"))v="https://"+v;
  try{
   URI u=URI.create(v.replace("http://","https://"));
   if(u.getHost()==null||!(u.getHost().equals("linkedin.com")||u.getHost().endsWith(".linkedin.com")))return "";
   String s=u.toString();
   return s.length()<=300?s:"";
  }catch(Exception e){return "";}
 }
 /** The website's host without "www." (acko.com), or "name:" plus the normalised company name when there is none. */
 static String domain(String website,String company){
  String w=website==null?"":website.strip().toLowerCase(Locale.ROOT);
  if(!w.isEmpty()){
   try{
    String host=URI.create(w.contains("://")?w:"https://"+w).getHost();
    if(host!=null&&host.contains(".")){
     host=host.startsWith("www.")?host.substring(4):host;
     if(host.matches("[a-z0-9.-]{3,160}"))return host;
    }
   }catch(Exception ignored){/* fall back to the name */}
  }
  return clip("name:"+norm(company),160);
 }

 /* ---------------- matching jobs to companies ---------------- */

 private static final Set<String> SUFFIXES=Set.of("inc","llc","ltd","limited","pvt","private","corp","corporation","co","plc",
   "gmbh","technologies","technology","tech","labs","india","solutions","services","the");
 /** The name's words in lower case, legal suffixes dropped: "ACKO General Insurance Pvt Ltd" gives [acko, general, insurance]. */
 static List<String> words(String company){
  if(company==null)return List.of();
  List<String> out=new ArrayList<>();
  for(String w:company.toLowerCase(Locale.ROOT).replace("&"," ").split("[^a-z0-9]+"))if(!w.isEmpty()&&!SUFFIXES.contains(w))out.add(w);
  return out;
 }
 static String norm(String company){return String.join("",words(company));}
 /** The company's own name in its website: acko.com gives "acko"; "name:acko" gives "acko". */
 static String stem(String domain){
  if(domain==null)return "";
  if(domain.startsWith("name:"))return domain.substring(5);
  return domain.split("\\.")[0].replaceAll("[^a-z0-9]","");
 }
 private static boolean startsWithWords(List<String> longer,List<String> shorter){
  return !shorter.isEmpty()&&longer.size()>=shorter.size()&&longer.subList(0,shorter.size()).equals(shorter);
 }
 /**
  * Does this job's company name mean this listed company? Whole words only, so "Matterport" is not "Matter" and
  * "OpenAI" is not "Open": same name, same website name, or one name is the other plus more words.
  */
 static boolean sameCompany(String jobCompany,TargetCompany c){
  List<String> job=words(jobCompany), listed=words(c.name);
  if(job.isEmpty())return false;
  String n=String.join("",job), name=String.join("",listed), s=stem(c.domain);
  if(n.equals(name)||n.equals(s))return true;
  if(startsWithWords(job,listed)&&name.length()>=3)return true;   // "ACKO General Insurance" and "Acko"
  if(startsWithWords(listed,job)&&n.length()>=4)return true;      // "Acko" and "ACKO General Insurance"
  return s.length()>=4&&job.get(0).equals(s);                      // "Open Financial" and open.money
 }

 @Transactional(readOnly=true)
 public List<ContactView> forJob(Long jobId){
  JobListing job=jobs.findById(jobId).orElseThrow(()->new NoSuchElementException("Job not found"));
  Map<Long,TargetCompany> hits=new HashMap<>();
  for(TargetCompany c:companies.findAll())if(sameCompany(job.company,c))hits.put(c.id,c);
  if(hits.isEmpty())return List.of();
  return contacts.findByCompanyIdIn(hits.keySet()).stream()
    .sorted(Comparator.comparing((RecruiterContact p)->p.contactedAt!=null).thenComparing(p->-hiringScore(p.title)).thenComparing(p->p.fullName))
    .limit(12).map(p->view(p,hits.get(p.companyId))).toList();
 }
 /** People who hire first: recruiters and HR before everyone else. */
 static int hiringScore(String title){
  String t=title==null?"":title.toLowerCase(Locale.ROOT);
  if(t.matches(".*(talent|recruit|hiring|acquisition).*"))return 3;
  if(t.matches(".*(\\bhr\\b|human resource|people|hrbp).*"))return 2;
  if(t.matches(".*(founder|ceo|cto|head|director|vp|manager|lead).*"))return 1;
  return 0;
 }
 public ContactView view(RecruiterContact p,TargetCompany c){
  return new ContactView(p.id,p.fullName,p.firstName,p.title,p.email,p.linkedinUrl,p.city,c==null?"":c.name,p.contactedAt);
 }
 @Transactional
 public ContactView markContacted(Long id,boolean contacted){
  RecruiterContact p=contacts.findById(id).orElseThrow(()->new NoSuchElementException("Contact not found"));
  p.contactedAt=contacted?Instant.now():null;
  contacts.save(p);
  return view(p,companies.findById(p.companyId).orElse(null));
 }
 public Optional<RecruiterContact> contact(Long id){return contacts.findById(id);}
 public Optional<TargetCompany> company(Long id){return companies.findById(id);}

 @Transactional
 public void deleteAll(){contacts.deleteAllInBatch();companies.deleteAllInBatch();}

 public Summary summary(){
  return new Summary(contacts.count(),contacts.countByContactedAtIsNotNull(),companies.count(),companies.countByCheckedAtIsNotNull(),
    companies.countByBoardSlugIsNotNull(),checking.get(),checkDone.get(),checkTotal,lastCheck);
 }

 /* ---------------- company job boards ---------------- */

 /** Starts checking companies in the background (new ones, or all with recheck); returns at once. */
 public Summary findBoards(boolean recheck){
  if(!checking.compareAndSet(false,true))return summary();
  List<TargetCompany> todo=recheck?companies.findAll():companies.findByCheckedAtIsNull();
  checkTotal=todo.size();checkDone.set(0);
  Thread.ofVirtual().name("company-boards").start(()->{
   try{runCheck(todo);}
   catch(Exception e){log.warn("Company board check stopped: {}",e.toString());}
   finally{lastCheck=Instant.now();checking.set(false);}
  });
  return summary();
 }
 private void runCheck(List<TargetCompany> todo) throws InterruptedException {
  List<String> roles=AutomaticDiscoveryService.keywords(profiles.findById(CandidateProfile.OWNER_ID).map(p->p.roles).orElse(""));
  Semaphore gate=new Semaphore(CHECK_THREADS);
  try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
   List<Future<?>> all=new ArrayList<>();
   for(TargetCompany c:todo)all.add(pool.submit(()->{
    gate.acquire();
    try{check(c,roles);}finally{gate.release();checkDone.incrementAndGet();}
    return null;
   }));
   for(Future<?> f:all){
    try{f.get(3,TimeUnit.MINUTES);}catch(ExecutionException|TimeoutException e){f.cancel(true);}
   }
  }
 }
 private void check(TargetCompany c,List<String> roles){
  Optional<AtsLinks.Board> board=findBoard(c);
  c.checkedAt=Instant.now();
  c.boardProvider=board.map(AtsLinks.Board::provider).orElse(null);
  c.boardSlug=board.map(AtsLinks.Board::slug).orElse(null);
  c.checkNote=board.isPresent()?null:"No public Greenhouse, Lever or Ashby board found";
  companies.save(c);
  if(board.isEmpty())return;
  JobSource source;
  synchronized(this){
   source=sources.findByProviderAndSlug(c.boardProvider,c.boardSlug).orElseGet(()->{
    JobSource s=new JobSource(c.boardProvider,c.boardSlug,clip(c.name,160));
    s.autoAdded=true;s.fromContacts=true;   // only jobs matching the owner's roles are imported from it
    return sources.save(s);
   });
  }
  if(!roles.isEmpty()){
   try{boards.sync(source);}catch(Exception e){/* read again at the next 6-hourly board sync */}
  }
 }
 /** The company's board, trying the website name first (acko.com: "acko"), then names made from the company name. */
 Optional<AtsLinks.Board> findBoard(TargetCompany c){
  for(String slug:candidateSlugs(c))for(String provider:BOARD_PROVIDERS){
   if(Thread.currentThread().isInterrupted())return Optional.empty();
   if(!AtsLinks.validSlug(provider,slug))continue;
   try{
    List<DiscoveryService.Posting> postings=boards.fetch(new JobSource(provider,slug,c.name),List.of());
    if(!postings.isEmpty()&&belongs(postings,slug,c))return Optional.of(new AtsLinks.Board(provider,slug));
   }catch(InterruptedException e){Thread.currentThread().interrupt();return Optional.empty();}
    catch(Exception e){/* no board by that name on this provider */}
  }
  return Optional.empty();
 }
 static List<String> candidateSlugs(TargetCompany c){
  LinkedHashSet<String> out=new LinkedHashSet<>();
  String s=stem(c.domain);
  if(s.length()>=3&&!c.domain.startsWith("name:"))out.add(s);
  out.addAll(AutomaticDiscoveryService.slugs(c.name));
  return out.stream().limit(3).toList();
 }
 static boolean belongs(List<DiscoveryService.Posting> postings,String slug,TargetCompany c){
  boolean ownName=slug.equals(stem(c.domain))&&slug.length()>=5;
  boolean inIndia=postings.stream().anyMatch(p->{
   String l=(p.location()==null?"":p.location()).toLowerCase(Locale.ROOT);
   return INDIA.stream().anyMatch(l::contains);
  });
  return ownName||inIndia;
 }
}
