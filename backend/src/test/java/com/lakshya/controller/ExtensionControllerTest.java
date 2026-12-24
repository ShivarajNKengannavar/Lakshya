package com.lakshya.controller;
import com.lakshya.entity.CandidateProfile;
import com.lakshya.repository.ProfileRepository;
import com.lakshya.security.ApiAccessFilter;
import com.lakshya.security.CorsSecurityConfig;
import com.lakshya.security.GoogleOwnerVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.*;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ExtensionControllerTest {
 static final String KEY="extension-only-secret-that-is-at-least-32-chars";
 @Test void returnsOnlyFillFieldsWithValidKey(){
  var repo=mock(ProfileRepository.class);
  var p=new CandidateProfile();p.name="Asha Rao";p.email="a@example.com";p.resumeText="private resume";
  when(repo.findById(1L)).thenReturn(Optional.of(p));
  var res=new ExtensionController(repo,KEY).profile(KEY,null);
  assertEquals(HttpStatus.OK,res.getStatusCode());
  var body=(ExtensionController.FillProfile)res.getBody();
  assertEquals("Asha Rao",body.name());
  assertFalse(body.toString().contains("private resume"));
 }
 @Test void rejectsWrongOrMissingKey(){
  var repo=mock(ProfileRepository.class);
  var api=new ExtensionController(repo,KEY);
  assertEquals(HttpStatus.UNAUTHORIZED,api.profile(null,null).getStatusCode());
  assertEquals(HttpStatus.UNAUTHORIZED,api.profile("wrong",null).getStatusCode());
  verifyNoInteractions(repo);
 }
 @Test void acceptsTheOldHeaderName(){
  var repo=mock(ProfileRepository.class);
  when(repo.findById(1L)).thenReturn(Optional.of(new CandidateProfile()));
  assertEquals(HttpStatus.OK,new ExtensionController(repo,KEY).profile(null,KEY).getStatusCode());
 }
 @Test void failsClosedWhenUnconfigured(){
  assertEquals(HttpStatus.SERVICE_UNAVAILABLE,new ExtensionController(mock(ProfileRepository.class),"short").profile("short",null).getStatusCode());
 }
 @Test void bypassesWorkspaceAuthEvenInGoogleMode()throws Exception{
  var google=new GoogleOwnerVerifier("client.apps.googleusercontent.com","owner@example.com");
  var filter=new ApiAccessFilter("",google);
  boolean[] called={false};
  filter.doFilter(new MockHttpServletRequest("GET","/api/extension/profile"),new MockHttpServletResponse(),(r,s)->called[0]=true);
  assertTrue(called[0]);
  var res=new MockHttpServletResponse();
  filter.doFilter(new MockHttpServletRequest("GET","/api/profile"),res,(r,s)->fail());
  assertEquals(401,res.getStatus());
 }
 @Test void corsAllowsExtensionOriginOnlyOnExtensionPath()throws Exception{
  var cors=new CorsSecurityConfig().apiCors("https://app.example.com").getFilter();
  var ok=new MockHttpServletRequest("GET","/api/extension/profile");
  ok.addHeader("Origin","chrome-extension://abcdefghijklmnop");
  var okRes=new MockHttpServletResponse();
  cors.doFilter(ok,okRes,new MockFilterChain());
  assertEquals("chrome-extension://abcdefghijklmnop",okRes.getHeader("Access-Control-Allow-Origin"));
  var other=new MockHttpServletRequest("GET","/api/profile");
  other.addHeader("Origin","chrome-extension://abcdefghijklmnop");
  var otherRes=new MockHttpServletResponse();
  cors.doFilter(other,otherRes,new MockFilterChain());
  assertEquals(403,otherRes.getStatus());
 }
}
