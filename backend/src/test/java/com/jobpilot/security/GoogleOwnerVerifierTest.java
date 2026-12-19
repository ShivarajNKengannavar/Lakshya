package com.jobpilot.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

/** Access-token rules for the custom Google button. tokeninfo responses below are synthetic. */
class GoogleOwnerVerifierTest {
 private static final String CLIENT="client-123.apps.googleusercontent.com";
 private static final String OWNER="owner@example.com";
 private static final Instant NOW=Instant.parse("2026-12-19T10:00:00Z");
 private final ObjectMapper json=new ObjectMapper();

 private Instant check(String body) throws Exception {
  return GoogleOwnerVerifier.validTokenInfo(json.readTree(body),CLIENT,OWNER,NOW);
 }

 @Test void acceptsOwnerTokenIssuedToOurClient() throws Exception {
  Instant until=check("{\"aud\":\""+CLIENT+"\",\"azp\":\""+CLIENT+"\",\"sub\":\"1\",\"email\":\"Owner@Example.com\",\"email_verified\":\"true\",\"expires_in\":\"3599\"}");
  assertEquals(NOW.plusSeconds(3599),until);
 }
 @Test void capsCacheLifetimeAtOneHour() throws Exception {
  assertEquals(NOW.plusSeconds(3600),check("{\"aud\":\""+CLIENT+"\",\"sub\":\"1\",\"email\":\""+OWNER+"\",\"email_verified\":true,\"expires_in\":99999}"));
 }
 @Test void rejectsTokenForAnotherApp() throws Exception {
  assertNull(check("{\"aud\":\"someone-else.apps.googleusercontent.com\",\"azp\":\"someone-else.apps.googleusercontent.com\",\"sub\":\"1\",\"email\":\""+OWNER+"\",\"email_verified\":\"true\",\"expires_in\":\"3599\"}"));
 }
 @Test void rejectsOtherAccountsUnverifiedEmailsAndExpiredTokens() throws Exception {
  String base="{\"aud\":\""+CLIENT+"\",\"sub\":\"1\",";
  assertNull(check(base+"\"email\":\"intruder@example.com\",\"email_verified\":\"true\",\"expires_in\":\"3599\"}"),"other account");
  assertNull(check(base+"\"email\":\""+OWNER+"\",\"email_verified\":\"false\",\"expires_in\":\"3599\"}"),"unverified email");
  assertNull(check(base+"\"email\":\""+OWNER+"\",\"email_verified\":\"true\",\"expires_in\":\"0\"}"),"expired");
  assertNull(check(base+"\"email_verified\":\"true\",\"expires_in\":\"3599\"}"),"no email (email scope missing)");
  assertNull(check("{\"aud\":\""+CLIENT+"\",\"email\":\""+OWNER+"\",\"email_verified\":\"true\",\"expires_in\":\"3599\"}"),"no subject");
 }
 @Test void rejectsMalformedTokensWithoutCallingGoogle() throws Exception {
  var verifier=new GoogleOwnerVerifier(CLIENT,OWNER);
  assertFalse(verifier.allowed("ya29.short"),"too short to be an access token, and not a JWT");
  assertFalse(verifier.allowed("ya29."+"a".repeat(30)+" ; drop"),"illegal characters");
  assertFalse(verifier.allowed(""));
  assertFalse(new GoogleOwnerVerifier("",OWNER).allowed("ya29."+"a".repeat(40)),"Google mode not configured");
 }
}
