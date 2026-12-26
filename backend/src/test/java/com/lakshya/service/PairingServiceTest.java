package com.lakshya.service;

import com.lakshya.entity.Device;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PairingServiceTest {
 /** A clock the test can move forward. */
 static final class TestClock extends Clock {
  Instant now = Instant.parse("2026-12-26T10:00:00Z");
  @Override public ZoneId getZone() { return ZoneOffset.UTC; }
  @Override public Clock withZone(ZoneId zone) { return this; }
  @Override public Instant instant() { return now; }
 }
 private final DeviceKeyService devices = mock(DeviceKeyService.class);
 private final TestClock clock = new TestClock();
 private final PairingService pairing = new PairingService(devices, clock);

 PairingServiceTest() {
  when(devices.create(any(), any())).thenAnswer(i -> { Device d = new Device(); d.id = 1L; d.name = i.getArgument(0); d.kind = i.getArgument(1); return new DeviceKeyService.Issued(d, "lkd_" + "k".repeat(43)); });
 }
 private String wrong(String code) { return code.equals("000000") ? "111111" : "000000"; }

 @Test void theRightCodeGivesAKeyExactlyOnce() {
  var started = pairing.start("My phone", "ANDROID");
  assertTrue(started.code().matches("\\d{6}"));
  assertEquals("WAITING", pairing.status().state());
  var claimed = pairing.claim(started.code(), "1.2.3.4");
  assertTrue(claimed.key().startsWith("lkd_"));
  assertEquals("My phone", claimed.deviceName());
  assertEquals("PAIRED", pairing.status().state());
  assertEquals("My phone", pairing.status().deviceName());
  var again = assertThrows(PairingService.Refused.class, () -> pairing.claim(started.code(), "1.2.3.4"));
  assertEquals(410, again.status);
  verify(devices, times(1)).create("My phone", "ANDROID");
 }

 @Test void spacesAndDashesAreFine() {
  var code = pairing.start("Phone", null).code();
  assertNotNull(pairing.claim(code.substring(0, 3) + " - " + code.substring(3), "a").key());
 }

 @Test void wrongCodesCountDownAndLockAfterFive() {
  var code = pairing.start("Phone", "ANDROID").code();
  for (int left = 4; left >= 1; left--) {
   var r = assertThrows(PairingService.Refused.class, () -> pairing.claim(wrong(code), "5.6.7.8"));
   assertEquals(400, r.status);
   assertEquals(left, r.triesLeft);
  }
  var last = assertThrows(PairingService.Refused.class, () -> pairing.claim(wrong(code), "5.6.7.8"));
  assertEquals(410, last.status);
  assertEquals("LOCKED", pairing.status().state());
  var evenRight = assertThrows(PairingService.Refused.class, () -> pairing.claim(code, "5.6.7.8"));
  assertEquals(410, evenRight.status, "a locked code stays locked");
  verify(devices, never()).create(any(), any());
 }

 @Test void codesExpireAfterFiveMinutes() {
  var code = pairing.start("Phone", "ANDROID").code();
  clock.now = clock.now.plus(Duration.ofMinutes(5)).plusSeconds(1);
  assertEquals("EXPIRED", pairing.status().state());
  var r = assertThrows(PairingService.Refused.class, () -> pairing.claim(code, "a"));
  assertEquals(410, r.status);
  assertTrue(r.getMessage().contains("expired"));
 }

 @Test void aNewCodeReplacesTheOldOneAndCancelEndsIt() {
  var first = pairing.start("Phone", "ANDROID").code();
  var second = pairing.start("Phone", "ANDROID").code();
  if (!first.equals(second)) assertEquals(400, assertThrows(PairingService.Refused.class, () -> pairing.claim(first, "a")).status);
  pairing.cancel();
  assertEquals("NONE", pairing.status().state());
  assertEquals(410, assertThrows(PairingService.Refused.class, () -> pairing.claim(second, "a")).status);
 }

 @Test void oneNetworkCannotKeepGuessing() {
  for (int round = 0; round < 4; round++) {
   var code = pairing.start("Phone", "ANDROID").code();
   for (int i = 0; i < 5; i++) assertThrows(PairingService.Refused.class, () -> pairing.claim(wrong(code), "9.9.9.9"));
  }
  var code = pairing.start("Phone", "ANDROID").code();
  var r = assertThrows(PairingService.Refused.class, () -> pairing.claim(code, "9.9.9.9"));
  assertEquals(429, r.status, "20 wrong codes from one address in 10 minutes");
  assertNotNull(pairing.claim(code, "10.0.0.1").key(), "another network is not blocked");
 }

 @Test void validatesTheDeviceNameAndKind() {
  assertThrows(IllegalArgumentException.class, () -> pairing.start(" ", "ANDROID"));
  assertThrows(IllegalArgumentException.class, () -> pairing.start("x".repeat(61), "ANDROID"));
  assertThrows(IllegalArgumentException.class, () -> pairing.start("Phone", "TOASTER"));
 }
}
