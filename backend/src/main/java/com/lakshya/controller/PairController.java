package com.lakshya.controller;

import com.lakshya.service.PairingService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The phone app exchanges a pairing code for its device key. No sign-in or key is needed here: the short-lived,
 * single-use code is the credential (see PairingService for its limits). Excluded from ApiAccessFilter.
 */
@RestController
public class PairController {
 private final PairingService pairing;
 public PairController(PairingService pairing){this.pairing=pairing;}

 public record PairRequest(String code){}

 @PostMapping("/api/pair") public ResponseEntity<Map<String,Object>> pair(@RequestBody(required=false) PairRequest body,HttpServletRequest req){
  try{
   PairingService.Claimed c=pairing.claim(body==null?null:body.code(),address(req));
   return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("key",c.key(),"deviceName",c.deviceName()));
  }catch(PairingService.Refused r){
   Map<String,Object> out=new LinkedHashMap<>();
   out.put("message",r.getMessage());
   if(r.triesLeft!=null)out.put("triesLeft",r.triesLeft);
   return ResponseEntity.status(r.status).cacheControl(CacheControl.noStore()).body(out);
  }
 }
 /** The caller's address: Render puts the real client first in X-Forwarded-For. */
 static String address(HttpServletRequest req){
  String fwd=req.getHeader("X-Forwarded-For");
  if(fwd!=null&&!fwd.isBlank())return fwd.split(",")[0].strip();
  return req.getRemoteAddr();
 }
}
