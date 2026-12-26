package com.lakshya.service;

import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pairing the phone app with a short code instead of a long key.
 * <p>
 * The signed-in owner asks for a code; the website shows it (e.g. 482 961). The phone sends that code to
 * {@code POST /api/pair} and receives its own device key. A six-digit code is short, so it is fenced in:
 * <ul>
 *  <li>one active code at a time, valid for {@value #LIFETIME_MINUTES} minutes, usable once;</li>
 *  <li>{@value #MAX_TRIES} wrong codes lock it (a guess has at most a 5 in a million chance);</li>
 *  <li>wrong codes are also limited per network address ({@value #ADDRESS_LIMIT} per 10 minutes);</li>
 *  <li>only a hash of the code is kept, in memory (a restart simply invalidates it).</li>
 * </ul>
 */
@Service
public class PairingService {
 static final int LIFETIME_MINUTES=5, MAX_TRIES=5, ADDRESS_LIMIT=20, DIGITS=6;
 static final Duration LIFETIME=Duration.ofMinutes(LIFETIME_MINUTES), ADDRESS_WINDOW=Duration.ofMinutes(10);
 private final DeviceKeyService devices;
 private final SecureRandom random=new SecureRandom();
 private final Map<String,Deque<Instant>> failures=new ConcurrentHashMap<>();
 private final java.time.Clock clock;
 private Pending active;
 @org.springframework.beans.factory.annotation.Autowired
 public PairingService(DeviceKeyService devices){this(devices,java.time.Clock.systemUTC());}
 PairingService(DeviceKeyService devices,java.time.Clock clock){this.devices=devices;this.clock=clock;}

 private static final class Pending {
  final String codeHash,name,kind;final Instant expiresAt;
  int tries;String pairedName;Instant pairedAt;boolean cancelled;
  Pending(String codeHash,String name,String kind,Instant expiresAt){this.codeHash=codeHash;this.name=name;this.kind=kind;this.expiresAt=expiresAt;}
 }
 public record Started(String code,Instant expiresAt){}
 /** state: NONE, WAITING, PAIRED, EXPIRED or LOCKED. */
 public record Status(String state,Instant expiresAt,String deviceName,int triesLeft){}
 public record Claimed(String key,String deviceName){}
 /** A refused code: status is the HTTP status to answer with; triesLeft is set for a wrong code. */
 public static final class Refused extends RuntimeException {
  public final int status;public final Integer triesLeft;
  Refused(int status,String message,Integer triesLeft){super(message);this.status=status;this.triesLeft=triesLeft;}
 }

 /** A new code for a device with this name and kind (replaces any earlier code). */
 public synchronized Started start(String name,String kind){
  String n=name==null?"":name.strip();
  String k=kind==null||kind.isBlank()?"ANDROID":kind.strip().toUpperCase(Locale.ROOT);
  if(n.isEmpty()||n.length()>60)throw new IllegalArgumentException("Give the device a name of up to 60 characters.");
  if(!DeviceKeyService.KINDS.contains(k))throw new IllegalArgumentException("Device type must be ANDROID, EXTENSION or OTHER.");
  String code=String.format("%0"+DIGITS+"d",random.nextInt((int)Math.pow(10,DIGITS)));
  Instant expires=Instant.now(clock).plus(LIFETIME);
  active=new Pending(hash(code),n,k,expires);
  return new Started(code,expires);
 }

 public synchronized Status status(){
  Pending p=active;
  if(p==null||p.cancelled)return new Status("NONE",null,null,0);
  if(p.pairedName!=null)return new Status("PAIRED",p.expiresAt,p.pairedName,0);
  if(p.tries>=MAX_TRIES)return new Status("LOCKED",p.expiresAt,null,0);
  if(Instant.now(clock).isAfter(p.expiresAt))return new Status("EXPIRED",p.expiresAt,null,0);
  return new Status("WAITING",p.expiresAt,null,MAX_TRIES-p.tries);
 }

 public synchronized void cancel(){if(active!=null)active.cancelled=true;}

 /** Exchanges the code for a new device key. Throws {@link Refused} with a plain message. */
 public synchronized Claimed claim(String code,String address){
  String addr=address==null||address.isBlank()?"unknown":address;
  Instant now=Instant.now(clock);
  Deque<Instant> mine=failures.computeIfAbsent(addr,a->new ArrayDeque<>());
  while(!mine.isEmpty()&&mine.peekFirst().isBefore(now.minus(ADDRESS_WINDOW)))mine.pollFirst();
  if(mine.size()>=ADDRESS_LIMIT)throw new Refused(429,"Too many tries from this network. Wait a few minutes and try again.",null);
  Pending p=active;
  if(p==null||p.cancelled)throw new Refused(410,"No pairing code is active. In Lakshya, open Settings, Connected devices, and choose Pair with a code.",null);
  if(p.pairedName!=null)throw new Refused(410,"This code was already used. Create a new one in Lakshya.",null);
  if(p.tries>=MAX_TRIES)throw new Refused(410,"Too many wrong codes. Create a new one in Lakshya.",null);
  if(now.isAfter(p.expiresAt))throw new Refused(410,"This code has expired. Create a new one in Lakshya.",null);
  String digits=code==null?"":code.replaceAll("[^0-9]","");
  if(digits.length()!=DIGITS||!MessageDigest.isEqual(hash(digits).getBytes(StandardCharsets.US_ASCII),p.codeHash.getBytes(StandardCharsets.US_ASCII))){
   p.tries++;mine.addLast(now);
   int left=MAX_TRIES-p.tries;
   if(left<=0)throw new Refused(410,"Too many wrong codes. Create a new one in Lakshya.",0);
   throw new Refused(400,"Incorrect code",left);
  }
  DeviceKeyService.Issued issued;
  try{issued=devices.create(p.name,p.kind);}
  catch(IllegalStateException|IllegalArgumentException e){throw new Refused(409,e.getMessage(),null);}
  p.pairedName=issued.device().name;p.pairedAt=now;
  return new Claimed(issued.token(),issued.device().name);
 }

 static String hash(String code){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(("lakshya-pairing:"+code).getBytes(StandardCharsets.UTF_8)));}
  catch(Exception e){throw new IllegalStateException(e);}
 }
}
