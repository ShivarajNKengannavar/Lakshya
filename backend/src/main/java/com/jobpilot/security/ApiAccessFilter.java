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
 public ApiAccessFilter(@Value("${jobpilot.auth.access-token:}") String secret){this.secret=secret;}
 @Override protected boolean shouldNotFilter(HttpServletRequest req){return !req.getRequestURI().startsWith("/api/");}
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  if("OPTIONS".equalsIgnoreCase(req.getMethod())){chain.doFilter(req,res);return;}
  String header=req.getHeader(HttpHeaders.AUTHORIZATION);
  String provided=header!=null&&header.startsWith("Bearer ")?header.substring(7):"";
  if(secret.length()<32||provided.isBlank()||!MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),provided.getBytes(StandardCharsets.UTF_8))){
   res.setStatus(secret.length()<32?503:401);res.setHeader("Cache-Control","no-store");res.setContentType("application/json");
   res.getWriter().write(secret.length()<32?"{\"detail\":\"Configure an access key of at least 32 characters\"}":"{\"detail\":\"Invalid access key\"}");
   return;
  }
  res.setHeader("Cache-Control","no-store");chain.doFilter(req,res);
 }
}