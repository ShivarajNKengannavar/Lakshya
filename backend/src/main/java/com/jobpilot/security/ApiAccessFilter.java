package com.jobpilot.security;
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
 public ApiAccessFilter(@Value("${jobpilot.auth.access-token:}") String secret,GoogleOwnerVerifier google){
  this.secret=secret;this.google=google;
 }
 @Override protected boolean shouldNotFilter(HttpServletRequest req){
  return !req.getRequestURI().startsWith("/api/") || req.getRequestURI().equals("/api/cron/discover")
   || req.getRequestURI().equals("/api/extension/profile");
 }
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  if("OPTIONS".equalsIgnoreCase(req.getMethod())){chain.doFilter(req,res);return;}
  String header=req.getHeader(HttpHeaders.AUTHORIZATION);
  String provided=header!=null&&header.startsWith("Bearer ")?header.substring(7):"";
  boolean googleMode=google.enabled();
  boolean valid=googleMode ? google.allowed(provided)
    : secret.length()>=32 && !provided.isBlank() && MessageDigest.isEqual(
      secret.getBytes(StandardCharsets.UTF_8),provided.getBytes(StandardCharsets.UTF_8));
  if(!valid){
   boolean misconfigured=googleMode ? !google.configured() : secret.length()<32;
   res.setStatus(misconfigured?503:401);
   res.setHeader("Cache-Control","no-store");
   res.setContentType("application/json");
   res.getWriter().write(misconfigured?"{\"detail\":\"Authentication not configured on the server\"}":"{\"detail\":\"Authentication required or expired\"}");
   return;
  }
  res.setHeader("Cache-Control","no-store");chain.doFilter(req,res);
 }
}
