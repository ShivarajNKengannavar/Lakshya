package com.lakshya.controller;

import com.lakshya.entity.ResumeVersion;
import com.lakshya.service.ResumeService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;

/** Résumé versions: list, add, rename, remove. The main résumé is managed under /api/profile/resume. */
@RestController
@RequestMapping("/api/resumes")
public class ResumeController {
 private final ResumeService resumes;
 public ResumeController(ResumeService resumes){this.resumes=resumes;}
 public record Item(long id,String label,String filename,boolean main,Instant uploadedAt){}
 public record Rename(String label){}

 @GetMapping public List<Item> list(){
  return resumes.candidates().stream().map(c->new Item(c.id(),c.label(),c.filename(),c.id()==ResumeService.MAIN,c.uploadedAt())).toList();
 }
 @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 public Item add(@RequestParam("file") MultipartFile file,@RequestParam("label") String label){
  String name=Optional.ofNullable(file.getOriginalFilename()).orElse("");
  if(file.isEmpty()||file.getSize()>10_000_000||!name.toLowerCase(Locale.ROOT).endsWith(".pdf"))
   throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Provide a PDF smaller than 10 MB");
  try{
   ResumeVersion v=resumes.add(label,name,file.getBytes());
   return new Item(v.id,v.label,v.filename,false,v.uploadedAt);
  }catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
   catch(IllegalStateException e){throw new ResponseStatusException(HttpStatus.CONFLICT,e.getMessage());}
   catch(java.io.IOException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Could not read the upload");}
 }
 @PatchMapping("/{id}") public Item rename(@PathVariable long id,@RequestBody Rename body){
  try{ResumeVersion v=resumes.rename(id,body.label());return new Item(v.id,v.label,v.filename,false,v.uploadedAt);}
  catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
  catch(NoSuchElementException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,e.getMessage());}
 }
 @DeleteMapping("/{id}") public ResponseEntity<Void> delete(@PathVariable long id){
  if(id==ResumeService.MAIN)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Remove the main résumé in Profile.");
  resumes.delete(id);
  return ResponseEntity.noContent().build();
 }
}
