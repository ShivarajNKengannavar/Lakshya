package com.lakshya.controller;

import com.lakshya.entity.CandidateProfile;
import com.lakshya.repository.ProfileRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Read-only endpoint for the Assisted Apply browser extension.
 * Uses its own long-lived key (independent of Google sign-in or the workspace access key)
 * and returns only the four fields the extension fills; never resume text or notes.
 */
@RestController
@RequestMapping("/api/extension")
public class ExtensionController {
 public static final String HEADER="X-Lakshya-Extension-Key";
 public static final String LEGACY_HEADER="X-JobPilot-Extension-Key";   // old name, still accepted
 private final ProfileRepository profiles;
 private final String secret;
 public ExtensionController(ProfileRepository profiles,@Value("${lakshya.extension.key:}") String secret){
  this.profiles=profiles;this.secret=secret;
 }
 public record FillProfile(String name,String email,String phone,String location){}

 @GetMapping("/profile")
 public ResponseEntity<?> profile(@RequestHeader(value=HEADER,required=false) String key,
   @RequestHeader(value=LEGACY_HEADER,required=false) String legacyKey){
  if(key==null||key.isBlank())key=legacyKey;
  if(secret.length()<32)return error(HttpStatus.SERVICE_UNAVAILABLE,"Extension key not configured on the server");
  if(key==null||key.isBlank()||!MessageDigest.isEqual(
    secret.getBytes(StandardCharsets.UTF_8),key.getBytes(StandardCharsets.UTF_8)))
   return error(HttpStatus.UNAUTHORIZED,"Invalid extension key");
  CandidateProfile p=profiles.findById(CandidateProfile.OWNER_ID).orElseGet(CandidateProfile::new);
  return ResponseEntity.ok().cacheControl(CacheControl.noStore())
    .body(new FillProfile(p.name,p.email,p.phone,p.location));
 }
 private static ResponseEntity<?> error(HttpStatus status,String detail){
  return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(java.util.Map.of("detail",detail));
 }
}
