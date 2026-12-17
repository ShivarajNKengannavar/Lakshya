package com.jobpilot.security;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.Collections;
import java.util.Locale;

/** Server-side verification: signature, audience, issuer, expiry and verified account email. */
@Component
public class GoogleOwnerVerifier {
 private final String clientId;
 private final String ownerEmail;
 private final GoogleIdTokenVerifier verifier;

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
 public boolean allowed(String idToken){
  if(!configured()||idToken==null||idToken.isBlank()||idToken.length()>12000)return false;
  try {
   GoogleIdToken token=verifier.verify(idToken);
   if(token==null)return false;
   GoogleIdToken.Payload payload=token.getPayload();
   return Boolean.TRUE.equals(payload.getEmailVerified())
      &&payload.getSubject()!=null&&!payload.getSubject().isBlank()
      &&ownerEmail.equals(payload.getEmail().toLowerCase(Locale.ROOT));
  }catch(Exception ignored){return false;}
 }
}
