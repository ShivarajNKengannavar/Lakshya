package com.lakshya.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Accepts the database address the way hosting providers show it. Neon, Supabase, Render and Heroku give
 * "postgresql://user:password@host/db?sslmode=require"; Java needs "jdbc:postgresql://host/db?sslmode=require"
 * with the user and password set separately. Also tolerates stray spaces and quotes from copy and paste.
 * Reads JDBC_DATABASE_URL (or DATABASE_URL). Never logs the password.
 */
public class DatabaseUrlNormalizer implements EnvironmentPostProcessor {
 /** Query parameters understood by libpq tools but not by the Java driver under that name. */
 private static final Set<String> DROPPED=Set.of("channel_binding");
 public record Normalized(String url,String username,String password){}

 @Override public void postProcessEnvironment(ConfigurableEnvironment env,SpringApplication app){
  String raw=env.getProperty("JDBC_DATABASE_URL");
  if(raw==null||raw.isBlank())raw=env.getProperty("DATABASE_URL");
  if(raw==null||raw.isBlank())return;
  Normalized n=normalize(raw);
  if(n==null)return;
  Map<String,Object> props=new HashMap<>();
  props.put("spring.datasource.url",n.url());
  if(n.username()!=null&&isBlank(env.getProperty("DB_USERNAME")))props.put("spring.datasource.username",n.username());
  if(n.password()!=null&&isBlank(env.getProperty("DB_PASSWORD"))&&isBlank(env.getProperty("LAKSHYA_DB_PASSWORD"))
     &&isBlank(env.getProperty("JOBPILOT_DB_PASSWORD")))props.put("spring.datasource.password",n.password());
  env.getPropertySources().addFirst(new MapPropertySource("lakshyaDatabaseUrl",props));
 }

 /** Returns the cleaned address, or null if it is not a PostgreSQL address this class understands. */
 public static Normalized normalize(String raw){
  String s=raw.strip();
  while(s.length()>1&&((s.startsWith("\"")&&s.endsWith("\""))||(s.startsWith("'")&&s.endsWith("'"))))s=s.substring(1,s.length()-1).strip();
  if(s.startsWith("jdbc:"))return new Normalized(s,null,null);
  if(!s.startsWith("postgres://")&&!s.startsWith("postgresql://"))return null;
  URI uri;
  try{uri=URI.create(s);}catch(IllegalArgumentException e){return null;}
  if(uri.getHost()==null)return null;
  String user=null,pass=null;
  String info=uri.getRawUserInfo();
  if(info!=null&&!info.isEmpty()){
   int c=info.indexOf(':');
   user=decode(c<0?info:info.substring(0,c));
   if(c>=0)pass=decode(info.substring(c+1));
  }
  StringBuilder url=new StringBuilder("jdbc:postgresql://").append(uri.getHost());
  if(uri.getPort()>0)url.append(':').append(uri.getPort());
  url.append(uri.getRawPath()==null||uri.getRawPath().isEmpty()?"/":uri.getRawPath());
  String query=uri.getRawQuery();
  if(query!=null&&!query.isEmpty()){
   StringJoiner kept=new StringJoiner("&");
   for(String part:query.split("&")){
    String key=part.contains("=")?part.substring(0,part.indexOf('=')):part;
    if(!part.isEmpty()&&!DROPPED.contains(key))kept.add(part);
   }
   if(kept.length()>0)url.append('?').append(kept);
  }
  return new Normalized(url.toString(),user,pass);
 }
 private static String decode(String v){return URLDecoder.decode(v,StandardCharsets.UTF_8);}
 private static boolean isBlank(String v){return v==null||v.isBlank();}
}
