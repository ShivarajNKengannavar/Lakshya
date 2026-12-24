package com.lakshya.service;

import com.lakshya.entity.Device;
import com.lakshya.repository.DeviceRepository;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Issues and checks device keys ("lkd_" + 43 url-safe characters; older keys start "jpd_", 256 bits of randomness).
 * Keys are shown once at creation; only their SHA-256 hash is stored, so a database leak does not reveal them.
 */
@Service
public class DeviceKeyService {
 public static final String PREFIX="lkd_";
 public static final String LEGACY_PREFIX="jpd_";   // keys issued before the rename stay valid
 public static final Pattern TOKEN=Pattern.compile("^(lkd|jpd)_[A-Za-z0-9_-]{43}$");
 public static boolean looksLikeDeviceKey(String s){return s!=null&&(s.startsWith(PREFIX)||s.startsWith(LEGACY_PREFIX));}
 public static final Set<String> KINDS=Set.of("ANDROID","EXTENSION","OTHER");
 static final int MAX_ACTIVE=10;
 private static final Duration TOUCH_INTERVAL=Duration.ofMinutes(5);

 private final DeviceRepository devices;
 private final SecureRandom random=new SecureRandom();
 public DeviceKeyService(DeviceRepository devices){this.devices=devices;}

 public record Issued(Device device,String token){}

 public Issued create(String name,String kind){
  String n=name==null?"":name.strip();
  String k=kind==null?"":kind.strip().toUpperCase(Locale.ROOT);
  if(n.isEmpty()||n.length()>60)throw new IllegalArgumentException("Give the device a name of up to 60 characters.");
  if(!KINDS.contains(k))throw new IllegalArgumentException("Device type must be ANDROID, EXTENSION or OTHER.");
  if(devices.countByRevokedAtIsNull()>=MAX_ACTIVE)throw new IllegalStateException("You already have "+MAX_ACTIVE+" active devices. Revoke one first.");
  byte[] bytes=new byte[32];
  random.nextBytes(bytes);
  String token=PREFIX+Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  Device d=new Device();
  d.name=n;d.kind=k;d.tokenHash=hash(token);
  d.tokenHint=token.substring(0,PREFIX.length()+4)+"…"+token.substring(token.length()-4);
  d.createdAt=Instant.now();
  return new Issued(devices.save(d),token);
 }

 /** True if the key belongs to an active device; records "last used" at most every few minutes. */
 public boolean authenticate(String token){
  if(token==null||!TOKEN.matcher(token).matches())return false;
  var found=devices.findByTokenHash(hash(token));
  if(found.isEmpty()||found.get().revokedAt!=null)return false;
  Device d=found.get();
  Instant now=Instant.now();
  if(d.lastUsedAt==null||d.lastUsedAt.isBefore(now.minus(TOUCH_INTERVAL))){d.lastUsedAt=now;devices.save(d);}
  return true;
 }

 public List<Device> list(){return devices.findAllByOrderByCreatedAtDesc();}

 /** Revokes immediately; returns false if no such device. Revoking twice is harmless. */
 public boolean revoke(Long id){
  return devices.findById(id).map(d->{
   if(d.revokedAt==null){d.revokedAt=Instant.now();devices.save(d);}
   return true;
  }).orElse(false);
 }

 static String hash(String token){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}
  catch(Exception e){throw new IllegalStateException(e);}
 }
}
