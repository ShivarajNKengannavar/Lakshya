package com.jobpilot.security;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;
class ApiAccessFilterTest {
 private final GoogleOwnerVerifier disabledGoogle;
 ApiAccessFilterTest() throws Exception { disabledGoogle=new GoogleOwnerVerifier("",""); }
 @Test void refusesMissingCredential()throws Exception{
  var f=new ApiAccessFilter("example-long-random-secret-token-123456789",disabledGoogle);
  var req=new MockHttpServletRequest("GET","/api/profile");
  var res=new MockHttpServletResponse();
  f.doFilter(req,res,(r,s)->fail("Unexpected authorization"));
  assertEquals(401,res.getStatus());
 }
 @Test void acceptsValidCredential()throws Exception{
  var f=new ApiAccessFilter("example-long-random-secret-token-123456789",disabledGoogle);
  var req=new MockHttpServletRequest("GET","/api/profile");
  req.addHeader("Authorization","Bearer example-long-random-secret-token-123456789");
  var res=new MockHttpServletResponse();
  final boolean[] called={false};
  f.doFilter(req,res,(r,s)->called[0]=true);
  assertTrue(called[0]);
 }
 @Test void failsClosedWhenNotConfigured()throws Exception{
  var res=new MockHttpServletResponse();
  new ApiAccessFilter("",disabledGoogle).doFilter(new MockHttpServletRequest("GET","/api/profile"),res,(r,s)->fail());
  assertEquals(503,res.getStatus());
 }
 @Test void explainsSignInModeMismatch()throws Exception{
  String googleLike="eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.c2lnbmF0dXJl";
  var f=new ApiAccessFilter("example-long-random-secret-token-123456789",disabledGoogle);
  var req=new MockHttpServletRequest("GET","/api/profile");
  req.addHeader("Authorization","Bearer "+googleLike);
  var res=new MockHttpServletResponse();
  f.doFilter(req,res,(r,s)->fail("Google token must not pass in access-key mode"));
  assertEquals(401,res.getStatus());
  assertTrue(res.getContentAsString().contains("not set up for Google sign-in"),res.getContentAsString());
  assertEquals("This server uses Google sign-in; access keys are not accepted.",ApiAccessFilter.detail(true,false,"plain-access-key"));
  assertTrue(ApiAccessFilter.detail(true,false,googleLike).contains("not allowed"));
  assertEquals("Authentication required or expired",ApiAccessFilter.detail(false,false,""));
 }
 @Test void rejectsUnverifiedGoogleCredential()throws Exception{
  var google=new GoogleOwnerVerifier("your-client-id.apps.googleusercontent.com","owner@example.com");
  assertFalse(google.allowed("not-a-valid-google-id-token"));
  assertFalse(google.allowed(""));
 }
}
