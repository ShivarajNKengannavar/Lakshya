package com.lakshya.security;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class ApiAccessFilter extends OncePerRequestFilter {
 private final String secret;
 private final GoogleOwnerVerifier google;
 private final com.lakshya.service.DeviceKeyService devices;
 @org.springframework.beans.factory.annotation.Autowired
 public ApiAccessFilter(@Value("${lakshya.auth.access-token:}") String secret,GoogleOwnerVerifier google,
   com.lakshya.service.DeviceKeyService devices){
  this.secret=secret;this.google=google;this.devices=devices;
 }
 /** Owner sign-in only (no device keys); used by tests. */
 public ApiAccessFilter(String secret,GoogleOwnerVerifier google){this(secret,google,null);}
 @Override protected boolean shouldNotFilter(HttpServletRequest req){
  return !req.getRequestURI().startsWith("/api/") || req.getRequestURI().equals("/api/cron/discover")
   || req.getRequestURI().equals("/api/extension/profile")
   || req.getRequestURI().equals("/api/pair");   // the single-use pairing code is the credential (PairingService)
 }
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  if("OPTIONS".equalsIgnoreCase(req.getMethod())){chain.doFilter(req,res);return;}
  String header=req.getHeader(HttpHeaders.AUTHORIZATION);
  String provided=header!=null&&header.startsWith("Bearer ")?header.substring(7):"";
  // Paired devices (phone app, extension): long-lived revocable keys, never allowed to manage devices.
  if(com.lakshya.service.DeviceKeyService.looksLikeDeviceKey(provided)){
   if(devices==null||!devices.authenticate(provided)){
    reject(res,401,"This device key is unknown or was revoked. Pair the device again from Settings, Connected devices.");
    return;
   }
   if(req.getRequestURI().startsWith("/api/devices")){
    reject(res,403,"Device keys cannot manage devices. Sign in on the website to do that.");
    return;
   }
   if(req.getRequestURI().startsWith("/api/contacts")){   // people's details stay with the signed-in owner
    reject(res,403,"Recruiter contacts are only available when you sign in on the website.");
    return;
   }
   res.setHeader("Cache-Control","no-store");chain.doFilter(req,res);
   return;
  }
  boolean googleMode=google.enabled();
  boolean valid=googleMode ? google.allowed(provided)
    : secret.length()>=32 && !provided.isBlank() && MessageDigest.isEqual(
      secret.getBytes(StandardCharsets.UTF_8),provided.getBytes(StandardCharsets.UTF_8));
  if(!valid){
   boolean misconfigured=googleMode ? !google.configured() : secret.length()<32;
   res.setStatus(misconfigured?503:401);
   res.setHeader("Cache-Control","no-store");
   res.setContentType("application/json");
   res.getWriter().write("{\"detail\":\""+detail(googleMode,misconfigured,provided)+"\"}");
   return;
  }
  res.setHeader("Cache-Control","no-store");chain.doFilter(req,res);
 }
 private static void reject(HttpServletResponse res,int status,String detail)throws IOException{
  res.setStatus(status);
  res.setHeader("Cache-Control","no-store");
  res.setContentType("application/json");
  res.getWriter().write("{\"detail\":\""+detail+"\"}");
 }
 /** Google ID tokens are JWTs: three base64url segments, header starting with {"alg"... = "eyJ". */
 private static final java.util.regex.Pattern JWT=java.util.regex.Pattern.compile("^eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+$");
 /** Explains a rejection, including the common case of the browser and server using different sign-in modes. */
 static String detail(boolean googleMode,boolean misconfigured,String provided){
  boolean googleToken=JWT.matcher(provided).matches()||GoogleOwnerVerifier.ACCESS_TOKEN.matcher(provided).matches();
  if(!googleMode&&googleToken)
   return "This server is not set up for Google sign-in. Restart it with LAKSHYA_GOOGLE_CLIENT_ID and LAKSHYA_GOOGLE_OWNER_EMAIL (backend/start-backend.ps1 does this).";
  if(misconfigured)return "Authentication not configured on the server";
  if(googleMode&&!provided.isBlank()&&!googleToken)return "This server uses Google sign-in; access keys are not accepted.";
  if(googleMode&&googleToken)return "This Google account is not allowed here, or the sign-in expired. Sign in with the owner account.";
  return "Authentication required or expired";
 }
}
