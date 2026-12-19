package com.jobpilot.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Admits exactly one Google account (the owner) and accepts two Google credential types:
 * <ul>
 *  <li>ID tokens (JWT, from the Google Identity button): signature, audience, issuer and expiry are verified locally.</li>
 *  <li>OAuth access tokens ("ya29...", from the custom-styled button via the token client): verified with Google's
 *      tokeninfo endpoint, which must report our client ID as audience, a verified email equal to the owner, and a
 *      remaining lifetime. Verified tokens are cached by SHA-256 hash until they expire (at most one hour).</li>
 * </ul>
 */
@Component
public class GoogleOwnerVerifier {
 static final Pattern ACCESS_TOKEN=Pattern.compile("^ya29\\.[\\w.\\-]{20,4000}$");
 private static final URI TOKENINFO=URI.create("https://oauth2.googleapis.com/tokeninfo");
 private static final int CACHE_LIMIT=200;

 private final String clientId;
 private final String ownerEmail;
 private final GoogleIdTokenVerifier verifier;
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
   .followRedirects(HttpClient.Redirect.NEVER).build();
 private final ObjectMapper mapper=new ObjectMapper();
 private final Map<String,Instant> verifiedAccessTokens=new ConcurrentHashMap<>();

 public GoogleOwnerVerifier(
   @Value("${jobpilot.google.client-id:}") String clientId,
   @Value("${jobpilot.google.owner-email:}") String ownerEmail) throws Exception {
  this.clientId=clientId.trim();
  this.ownerEmail=ownerEmail.trim().toLowerCase(Locale.ROOT);
  this.verifier=this.clientId.isBlank()?null:new GoogleIdTokenVerifier.Builder(
    GoogleNetHttpTransport.newTrustedTransport(),GsonFactory.getDefaultInstance())
    .setAudience(Collections.singletonList(this.clientId)).build();
 }
 public boolean enabled(){return !clientId.isBlank();}
 public boolean configured(){return !clientId.isBlank() && !ownerEmail.isBlank();}

 public boolean allowed(String token){
  if(!configured()||token==null||token.isBlank()||token.length()>12000)return false;
  if(ACCESS_TOKEN.matcher(token).matches())return allowedAccessToken(token);
  try {
   GoogleIdToken idToken=verifier.verify(token);
   if(idToken==null)return false;
   GoogleIdToken.Payload payload=idToken.getPayload();
   return Boolean.TRUE.equals(payload.getEmailVerified())
      &&payload.getSubject()!=null&&!payload.getSubject().isBlank()
      &&ownerEmail.equals(payload.getEmail().toLowerCase(Locale.ROOT));
  }catch(Exception ignored){return false;}
 }

 private boolean allowedAccessToken(String token){
  String key=sha256(token);
  Instant now=Instant.now();
  Instant until=verifiedAccessTokens.get(key);
  if(until!=null){
   if(until.isAfter(now))return true;
   verifiedAccessTokens.remove(key);
  }
  try {
   HttpRequest request=HttpRequest.newBuilder(URI.create(TOKENINFO+"?access_token="+URLEncoder.encode(token,StandardCharsets.UTF_8)))
     .timeout(Duration.ofSeconds(8)).header("Accept","application/json").GET().build();
   HttpResponse<String> response=http.send(request,HttpResponse.BodyHandlers.ofString());
   if(response.statusCode()!=200||response.body().length()>20_000)return false;
   Instant expires=validTokenInfo(mapper.readTree(response.body()),clientId,ownerEmail,now);
   if(expires==null)return false;
   if(verifiedAccessTokens.size()>=CACHE_LIMIT)verifiedAccessTokens.entrySet().removeIf(e->!e.getValue().isAfter(now));
   if(verifiedAccessTokens.size()<CACHE_LIMIT)verifiedAccessTokens.put(key,expires);
   return true;
  }catch(InterruptedException e){Thread.currentThread().interrupt();return false;}
   catch(Exception e){return false;}
 }

 /** Returns when the verified token expires, or null unless it was issued to our client for the verified owner. */
 static Instant validTokenInfo(JsonNode info,String clientId,String ownerEmail,Instant now){
  boolean ourClient=clientId.equals(info.path("aud").asText(""))||clientId.equals(info.path("azp").asText(""));
  JsonNode verified=info.path("email_verified");
  boolean emailVerified=verified.isBoolean()?verified.asBoolean():"true".equalsIgnoreCase(verified.asText(""));
  String email=info.path("email").asText("").toLowerCase(Locale.ROOT);
  long expiresIn=info.path("expires_in").asLong(0);
  if(!ourClient||!emailVerified||email.isBlank()||!email.equals(ownerEmail)
     ||info.path("sub").asText("").isBlank()||expiresIn<=0)return null;
  return now.plusSeconds(Math.min(expiresIn,3600));
 }

 private static String sha256(String value){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
  catch(Exception e){throw new IllegalStateException(e);}
 }
}
