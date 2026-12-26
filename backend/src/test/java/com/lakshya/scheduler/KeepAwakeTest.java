package com.lakshya.scheduler;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class KeepAwakeTest {
 @Test void offOnYourOwnComputer() {
  assertFalse(new KeepAwake("").enabled());
  assertFalse(new KeepAwake(null).enabled());
  assertNull(KeepAwake.target("http://localhost:8080"), "only a public https address");
  assertNull(KeepAwake.target("not a url"));
 }
 @Test void onWhenHostedRequestingTheIcon() {
  assertEquals("https://lakshya-example.onrender.com/favicon.svg", KeepAwake.target("https://lakshya-example.onrender.com").toString());
  assertEquals("https://lakshya-example.onrender.com/favicon.svg", KeepAwake.target("https://lakshya-example.onrender.com/").toString());
  assertTrue(new KeepAwake("https://lakshya-example.onrender.com").enabled());
 }
}
