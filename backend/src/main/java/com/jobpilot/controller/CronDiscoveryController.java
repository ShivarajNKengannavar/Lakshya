package com.jobpilot.controller;

import com.jobpilot.service.AutomaticDiscoveryService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Dedicated machine-to-machine endpoint; never accepts Google browser tokens.
 * A separate high-entropy cron secret is required. Safe to call after Render cold starts.
 */
@RestController
@RequestMapping("/api/cron")
public class CronDiscoveryController {
 private final AutomaticDiscoveryService discovery;
 private final String secret;
 public CronDiscoveryController(AutomaticDiscoveryService discovery,
  @Value("${jobpilot.cron.secret:}") String secret){this.discovery=discovery;this.secret=secret;}

 @PostMapping("/discover")
 public ResponseEntity<?> discover(@RequestHeader(value="X-JobPilot-Cron-Key",required=false) String key){
  if(secret.length()<32)return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Cron secret not configured");
  if(key==null||key.isBlank()||!MessageDigest.isEqual(
    secret.getBytes(StandardCharsets.UTF_8),key.getBytes(StandardCharsets.UTF_8))){
   return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Not authorized");
  }
  AutomaticDiscoveryService.DiscoverResult result=discovery.refresh();
  if(result.error()!=null && !result.error().startsWith("Already refreshed"))
   return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(result);
  return ResponseEntity.ok(result);
 }
}
