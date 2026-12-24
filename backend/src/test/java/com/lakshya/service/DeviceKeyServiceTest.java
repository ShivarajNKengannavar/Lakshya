package com.lakshya.service;

import com.lakshya.entity.Device;
import com.lakshya.repository.DeviceRepository;
import com.lakshya.security.ApiAccessFilter;
import com.lakshya.security.GoogleOwnerVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DeviceKeyServiceTest {
 private final DeviceRepository repo=mock(DeviceRepository.class);
 private final DeviceKeyService service=new DeviceKeyService(repo);
 private final Map<String,Device> byHash=new HashMap<>();

 DeviceKeyServiceTest(){
  when(repo.save(any())).thenAnswer(i->{Device d=i.getArgument(0);if(d.id==null)d.id=(long)(byHash.size()+1);byHash.put(d.tokenHash,d);return d;});
  when(repo.findByTokenHash(anyString())).thenAnswer(i->Optional.ofNullable(byHash.get(i.<String>getArgument(0))));
 }

 @Test void issuesStrongKeyAndStoresOnlyItsHash(){
  var issued=service.create("  My phone ","android");
  assertTrue(DeviceKeyService.TOKEN.matcher(issued.token()).matches(),issued.token());
  Device d=issued.device();
  assertEquals("My phone",d.name);
  assertEquals("ANDROID",d.kind);
  assertEquals(64,d.tokenHash.length());
  assertNotEquals(issued.token(),d.tokenHash);
  assertFalse(d.tokenHash.contains(issued.token().substring(4,20)),"hash must not contain the key");
  assertTrue(d.tokenHint.startsWith("lkd_")&&d.tokenHint.contains("…")&&d.tokenHint.length()<=24,d.tokenHint);
  assertNotEquals(issued.token(),service.create("Laptop","EXTENSION").token(),"keys are unique");
 }
 @Test void validatesNameKindAndActiveLimit(){
  assertThrows(IllegalArgumentException.class,()->service.create(" ","ANDROID"));
  assertThrows(IllegalArgumentException.class,()->service.create("x".repeat(61),"ANDROID"));
  assertThrows(IllegalArgumentException.class,()->service.create("Phone","TOASTER"));
  when(repo.countByRevokedAtIsNull()).thenReturn((long)DeviceKeyService.MAX_ACTIVE);
  assertThrows(IllegalStateException.class,()->service.create("Phone","ANDROID"));
 }
 @Test void authenticatesActiveKeysOnly(){
  String token=service.create("Phone","ANDROID").token();
  assertTrue(service.authenticate(token));
  assertFalse(service.authenticate(token.substring(0,token.length()-1)+(token.endsWith("A")?"B":"A")),"altered key");
  assertFalse(service.authenticate("jpd_short"));
  assertFalse(service.authenticate(null));
  Device d=byHash.values().iterator().next();
  when(repo.findById(d.id)).thenReturn(Optional.of(d));
  assertTrue(service.revoke(d.id));
  assertFalse(service.authenticate(token),"revoked key");
  assertTrue(service.revoke(d.id),"revoking twice is harmless");
  assertFalse(service.revoke(999L));
 }
 @Test void recordsLastUsedWithoutWritingOnEveryRequest(){
  String token=service.create("Phone","ANDROID").token();
  clearInvocations(repo);
  service.authenticate(token);
  service.authenticate(token);
  verify(repo,times(1)).save(any());
  byHash.values().iterator().next().lastUsedAt=Instant.now().minus(Duration.ofMinutes(10));
  service.authenticate(token);
  verify(repo,times(2)).save(any());
 }

 // ---------- filter integration ----------
 private MockHttpServletResponse call(ApiAccessFilter filter,String path,String token,boolean[] passed)throws Exception{
  var req=new MockHttpServletRequest("GET",path);
  req.addHeader("Authorization","Bearer "+token);
  var res=new MockHttpServletResponse();
  filter.doFilter(req,res,(r,s)->passed[0]=true);
  return res;
 }
 @Test void filterAcceptsDeviceKeysButNotForDeviceManagement()throws Exception{
  var google=new GoogleOwnerVerifier("client.apps.googleusercontent.com","owner@example.com");
  var filter=new ApiAccessFilter("",google,service);
  String token=service.create("Phone","ANDROID").token();

  boolean[] ok={false};
  assertEquals(200,call(filter,"/api/approvals",token,ok).getStatus());
  assertTrue(ok[0],"device key works in Google mode too");

  boolean[] blocked={false};
  var res=call(filter,"/api/devices",token,blocked);
  assertEquals(403,res.getStatus());
  assertFalse(blocked[0]);
  assertTrue(res.getContentAsString().contains("cannot manage devices"));

  Device d=byHash.values().iterator().next();
  when(repo.findById(d.id)).thenReturn(Optional.of(d));
  service.revoke(d.id);
  boolean[] revoked={false};
  var gone=call(filter,"/api/approvals",token,revoked);
  assertEquals(401,gone.getStatus());
  assertFalse(revoked[0]);
  assertTrue(gone.getContentAsString().contains("revoked"));
 }
 @Test void keysIssuedBeforeTheRenameStillLookValid(){
  String body="A".repeat(43);
  assertTrue(DeviceKeyService.TOKEN.matcher("lkd_"+body).matches()&&DeviceKeyService.TOKEN.matcher("jpd_"+body).matches());
  assertTrue(DeviceKeyService.looksLikeDeviceKey("jpd_x")&&DeviceKeyService.looksLikeDeviceKey("lkd_x"));
  assertFalse(DeviceKeyService.looksLikeDeviceKey("ya29.token"));
 }
}
