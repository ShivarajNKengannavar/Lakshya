package com.lakshya.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Keeps a free hosted copy awake. Render puts a free service to sleep after 15 minutes without visitors; every
 * 10 minutes this requests the site's own icon through its public address, which arrives as an ordinary visit.
 * <p>
 * On only when a public address is known: LAKSHYA_KEEP_AWAKE_URL, or RENDER_EXTERNAL_URL (set by Render itself).
 * A copy on your own computer has neither, so it never pings. The icon is a static file, so the database is not
 * touched and can still sleep between real use.
 */
@Component
public class KeepAwake {
 private static final Logger log=LoggerFactory.getLogger(KeepAwake.class);
 private final URI target;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();

 public KeepAwake(@Value("${lakshya.keep-awake.url:}") String url){
  this.target=target(url);
  if(target!=null)log.info("Keep-awake is on: the site requests its own icon every 10 minutes.");
 }

 /** The icon address for a public https site address, or null (off) for anything else. */
 static URI target(String url){
  String u=url==null?"":url.strip();
  if(u.isEmpty())return null;
  try{
   URI base=URI.create(u.endsWith("/")?u:u+"/");
   if(!"https".equals(base.getScheme())||base.getHost()==null)return null;
   return base.resolve("favicon.svg");
  }catch(Exception e){return null;}
 }

 @Scheduled(initialDelayString="${lakshya.keep-awake.initial-delay-ms:120000}",fixedDelayString="${lakshya.keep-awake.interval-ms:600000}")
 public void ping(){
  if(target==null)return;
  try{
   HttpResponse<Void> r=http.send(HttpRequest.newBuilder(target).timeout(Duration.ofSeconds(30)).header("User-Agent","Lakshya keep-awake").GET().build(),
     HttpResponse.BodyHandlers.discarding());
   if(r.statusCode()!=200)log.debug("Keep-awake got {}",r.statusCode());
  }catch(InterruptedException e){Thread.currentThread().interrupt();}
   catch(Exception e){log.debug("Keep-awake request failed: {}",e.toString());}
 }

 boolean enabled(){return target!=null;}
}
