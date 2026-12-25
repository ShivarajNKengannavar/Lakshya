package com.lakshya.service;

import java.net.URI;
import java.util.*;

/**
 * Company application systems ("ATS") that Lakshya can read public job boards from and auto-apply on.
 * They host employers' own careers pages with public, login-free application forms, which is why applying there
 * is allowed. Job boards that forbid automation (LinkedIn, Naukri, Indeed...) are deliberately not here.
 * The browser extension and the cloud worker keep the same host list (extension/background.js, worker.mjs).
 */
public final class AtsLinks {
 private AtsLinks(){}

 public static final List<String> PROVIDERS=List.of("GREENHOUSE","LEVER","ASHBY","WORKABLE","SMARTRECRUITERS","RECRUITEE");
 private static final Set<String> HOSTS=Set.of(
   "boards.greenhouse.io","job-boards.greenhouse.io",
   "jobs.lever.co","jobs.eu.lever.co",
   "jobs.ashbyhq.com",
   "apply.workable.com");
 /**
  * Boards Lakshya reads but whose forms auto-apply leaves to you: SmartRecruiters puts a bot check (DataDome) in
  * front of its application form for automated browsers, and Lakshya never bypasses those.
  */
 private static final Set<String> READ_ONLY_HOSTS=Set.of("jobs.smartrecruiters.com");
 /** Board names as the providers' public APIs accept them (all case-insensitive except Workable, so stored lower-case). */
 private static final String SLUG="[a-z0-9][a-z0-9._-]{0,79}";

 public record Board(String provider,String slug){}

 /** Lower-case host of an https URL without user info or a custom port, or null. */
 static String host(String url){
  try{
   URI u=URI.create(url.strip());
   if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getPort()!=-1)return null;
   return u.getHost().toLowerCase(Locale.ROOT);
  }catch(Exception e){return null;}
 }
 private static boolean recruitee(String host){
  if(host==null||!host.endsWith(".recruitee.com"))return false;
  String sub=host.substring(0,host.length()-".recruitee.com".length());
  return sub.matches("[a-z0-9][a-z0-9-]{0,62}")&&!sub.equals("www")&&!sub.equals("app")&&!sub.equals("api");
 }

 /** True when auto-apply can fill this job's application form. */
 public static boolean supported(String url){
  String h=url==null?null:host(url);
  return h!=null&&(HOSTS.contains(h)||recruitee(h));
 }
 /** True for job links from any board Lakshya reads (auto-apply capable or not). */
 public static boolean known(String url){
  String h=url==null?null:host(url);
  return h!=null&&(HOSTS.contains(h)||READ_ONLY_HOSTS.contains(h)||recruitee(h));
 }

 public static boolean validSlug(String provider,String slug){
  return PROVIDERS.contains(provider)&&slug!=null&&slug.matches(SLUG);
 }

 /** The company board a job link belongs to, e.g. https://jobs.lever.co/acme/123 gives LEVER "acme". */
 public static Optional<Board> board(String url){
  String h=url==null?null:host(url);
  if(h==null)return Optional.empty();
  if(recruitee(h))return make("RECRUITEE",h.substring(0,h.indexOf('.')));
  List<String> seg;
  String query;
  try{
   URI u=URI.create(url.strip());
   seg=Arrays.stream(Optional.ofNullable(u.getPath()).orElse("").split("/")).filter(s->!s.isBlank()).toList();
   query=Optional.ofNullable(u.getQuery()).orElse("");
  }catch(Exception e){return Optional.empty();}
  String first=seg.isEmpty()?"":seg.get(0);
  return switch(h){
   case "boards.greenhouse.io","job-boards.greenhouse.io" -> {
    // embedded form: /embed/job_app?for=acme&token=123
    if(first.equals("embed")){
     for(String p:query.split("&"))if(p.startsWith("for="))yield make("GREENHOUSE",p.substring(4));
     yield Optional.empty();
    }
    yield make("GREENHOUSE",first);
   }
   case "jobs.lever.co","jobs.eu.lever.co" -> make("LEVER",first);
   case "jobs.ashbyhq.com" -> make("ASHBY",first);
   case "apply.workable.com" -> first.equals("j")||first.equals("api")?Optional.empty():make("WORKABLE",first);
   case "jobs.smartrecruiters.com" -> first.equals("oneclick-ui")?Optional.empty():make("SMARTRECRUITERS",first);
   default -> Optional.empty();
  };
 }
 private static Optional<Board> make(String provider,String slug){
  String s=slug==null?"":slug.strip().toLowerCase(Locale.ROOT);
  return validSlug(provider,s)?Optional.of(new Board(provider,s)):Optional.empty();
 }
}
