package com.lakshya.service;

import com.lakshya.entity.*;
import com.lakshya.repository.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Resume versions. The main resume (Profile) plus up to 3 extra versions with short names. For each job the best
 * match is picked by comparing the job's title and your skills with the words in each resume: your own words only,
 * no AI, nothing sent anywhere. The owner can override the pick per job.
 */
@Service
public class ResumeService {
 public static final int MAX_EXTRA=3;
 public static final long MAIN=0L;
 private static final Set<String> STOP=Set.of("and","the","for","with","senior","junior","lead","staff","principal","intern",
   "remote","hybrid","full","time","part","contract","engineer","developer","sr","jr","ii","iii","iv","of","in","at","to");
 public record Candidate(long id,String label,String filename,String text,Instant uploadedAt){}
 public record Choice(long id,String label,boolean auto){}
 public record Download(String filename,String contentType,byte[] data){}

 private final ResumeFileRepository mainFiles;
 private final ResumeVersionRepository versions;
 private final ProfileRepository profiles;
 public ResumeService(ResumeFileRepository mainFiles,ResumeVersionRepository versions,ProfileRepository profiles){
  this.mainFiles=mainFiles;this.versions=versions;this.profiles=profiles;
 }

 /** Text of a PDF, or an error message the owner can act on. */
 public static String pdfText(byte[] bytes){
  if(bytes.length<5||bytes[0]!='%'||bytes[1]!='P'||bytes[2]!='D'||bytes[3]!='F'||bytes[4]!='-')
   throw new IllegalArgumentException("Not a PDF");
  try(var document=Loader.loadPDF(bytes)){
   if(document.isEncrypted()||document.getNumberOfPages()>25)
    throw new IllegalArgumentException("Encrypted PDFs or PDFs longer than 25 pages are unsupported");
   String text=new PDFTextStripper().getText(document);
   if(text.isBlank())throw new IllegalArgumentException("No selectable text in PDF");
   return text;
  }catch(IllegalArgumentException e){throw e;}
   catch(Exception e){throw new IllegalArgumentException("Could not read the PDF");}
 }

 /** The main resume (if uploaded) followed by the extra versions. */
 public List<Candidate> candidates(){
  List<Candidate> out=new ArrayList<>();
  CandidateProfile p=profiles.findById(CandidateProfile.OWNER_ID).orElse(null);
  mainFiles.findById(ResumeFile.ID).ifPresent(f->out.add(new Candidate(MAIN,"Main résumé",f.filename,p==null?"":p.resumeText,f.uploadedAt)));
  for(ResumeVersion v:versions.findAllByOrderByIdAsc())out.add(new Candidate(v.id,v.label,v.filename,v.textContent,v.uploadedAt));
  return out;
 }

 public ResumeVersion add(String label,String filename,byte[] bytes){
  if(!mainFiles.existsById(ResumeFile.ID))throw new IllegalStateException("Upload your main résumé in Profile first.");
  if(versions.count()>=MAX_EXTRA)throw new IllegalStateException("You can keep up to "+(MAX_EXTRA+1)+" résumés. Remove one first.");
  ResumeVersion v=new ResumeVersion();
  v.label=cleanLabel(label);v.filename=cap(filename,200);v.data=bytes;v.textContent=cap(pdfText(bytes),100000);
  return versions.save(v);
 }
 public ResumeVersion rename(long id,String label){
  ResumeVersion v=versions.findById(id).orElseThrow(()->new NoSuchElementException("Résumé not found."));
  v.label=cleanLabel(label);return versions.save(v);
 }
 public void delete(long id){versions.deleteById(id);}
 public boolean exists(long id){return id==MAIN?mainFiles.existsById(ResumeFile.ID):versions.existsById(id);}

 /** The resume to use for this application: the owner's choice if it still exists, otherwise the best match. */
 public Optional<Choice> resolve(ApplicationRecord r,JobListing job,List<Candidate> all,String skills){
  if(all.isEmpty())return Optional.empty();
  if(r.resumeChoice!=null)
   for(Candidate c:all)if(c.id()==r.resumeChoice)return Optional.of(new Choice(c.id(),c.label(),false));
  Candidate best=best(all,job==null?"":job.title,job==null?"":job.description,skills);
  return Optional.of(new Choice(best.id(),best.label(),true));
 }
 public Optional<Choice> resolve(ApplicationRecord r,JobListing job){
  CandidateProfile p=profiles.findById(CandidateProfile.OWNER_ID).orElse(null);
  return resolve(r,job,candidates(),p==null?"":p.skills);
 }
 public Optional<Download> file(long id){
  if(id==MAIN)return mainFiles.findById(ResumeFile.ID).map(f->new Download(f.filename,f.contentType,f.data));
  return versions.findById(id).map(v->new Download(v.filename,v.contentType,v.data));
 }

 /** Highest score wins; ties go to the earlier resume (the main one first). */
 static Candidate best(List<Candidate> all,String title,String description,String skills){
  String jobText=lower(title+" "+description);
  List<String> titleWords=Arrays.stream(lower(title).split("[^a-z0-9+#.]+"))
    .map(w->w.replaceAll("^[.]+|[.]+$","")).filter(w->w.length()>=2&&!STOP.contains(w)).distinct().toList();
  List<String> skillWords=Arrays.stream((skills==null?"":skills).split("[,;/\\n]+"))
    .map(s->lower(s).strip()).filter(s->s.length()>=2).distinct().toList();
  Candidate best=all.get(0);int bestScore=-1;
  for(Candidate c:all){
   String text=lower(c.text()),label=lower(c.label());
   int score=0;
   for(String s:skillWords)if(has(jobText,s)&&has(text,s))score+=2;  // a skill the job wants and this resume shows
   for(String w:titleWords){
    if(has(label,w))score+=3;                                        // "Backend Java" for a backend Java role
    if(has(text,w))score+=1;
   }
   if(score>bestScore){best=c;bestScore=score;}
  }
  return best;
 }
 static boolean has(String haystack,String word){
  return Pattern.compile("(?<![a-z0-9])"+Pattern.quote(word)+"(?![a-z0-9])").matcher(haystack).find();
 }
 private static String lower(String s){return s==null?"":s.toLowerCase(Locale.ROOT);}
 private static String cleanLabel(String label){
  String l=label==null?"":label.strip().replaceAll("\\s+"," ");
  if(l.isEmpty())throw new IllegalArgumentException("Give this résumé a short name, such as \"Backend Java\".");
  return cap(l,60);
 }
 private static String cap(String s,int max){return s==null?"":s.length()>max?s.substring(0,max):s;}
}
