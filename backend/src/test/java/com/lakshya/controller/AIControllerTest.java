package com.lakshya.controller;

import com.lakshya.entity.CandidateProfile;
import com.lakshya.entity.JobListing;
import com.lakshya.repository.JobRepository;
import com.lakshya.repository.ProfileRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** The OpenAI-compatible path (Groq and similar), against a small fake server on this machine. */
class AIControllerTest {
 private HttpServer server;
 private String base;
 private final AtomicReference<String> lastPath = new AtomicReference<>(), lastAuth = new AtomicReference<>(), lastBody = new AtomicReference<>();
 private final Map<String, Object[]> replies = new HashMap<>();   // path -> {status, body}
 private JobRepository jobs;
 private ProfileRepository profiles;

 @BeforeEach void start() throws Exception {
  server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
  server.createContext("/", ex -> {
   lastPath.set(ex.getRequestURI().getPath());
   lastAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
   lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
   Object[] r = replies.getOrDefault(ex.getRequestURI().getPath(), new Object[]{404, "{}"});
   byte[] out = ((String) r[1]).getBytes(StandardCharsets.UTF_8);
   ex.getResponseHeaders().add("Content-Type", "application/json");
   ex.sendResponseHeaders((int) r[0], out.length);
   ex.getResponseBody().write(out); ex.close();
  });
  server.start();
  base = "http://127.0.0.1:" + server.getAddress().getPort() + "/openai/v1";
  jobs = mock(JobRepository.class); profiles = mock(ProfileRepository.class);
  JobListing job = new JobListing(); job.title = "Backend Engineer"; job.company = "Acme"; job.description = "Java, Spring, PostgreSQL";
  when(jobs.findById(7L)).thenReturn(Optional.of(job));
  CandidateProfile me = new CandidateProfile(); me.skills = "Java, Spring Boot"; me.resumeText = "Built REST services";
  when(profiles.findById(CandidateProfile.OWNER_ID)).thenReturn(Optional.of(me));
 }
 @AfterEach void stop() { server.stop(0); }

 private AIController ai(String model) { return new AIController(jobs, profiles, base, model, "gsk_test_key", 30, "auto"); }

 @Test void addressEndingInV1UsesTheOpenAiProtocolAndNamesTheProvider() {
  replies.put("/openai/v1/models", new Object[]{200, "{\"data\":[{\"id\":\"llama-3.3-70b-versatile\"},{\"id\":\"llama-3.1-8b-instant\"}]}"});
  var h = ai("llama-3.3-70b-versatile").health();
  assertTrue(h.connected()); assertFalse(h.local()); assertNull(h.problem());
  assertEquals("/openai/v1/models", lastPath.get());
  assertEquals("Bearer gsk_test_key", lastAuth.get());
  var groq = new AIController(jobs, profiles, "https://api.groq.com/openai/v1/", "m", "", 30, "auto");
  assertEquals("Groq", groq.health().provider());
 }

 @Test void healthSaysWhenTheModelIsNotOffered() {
  replies.put("/openai/v1/models", new Object[]{200, "{\"data\":[{\"id\":\"llama-3.1-8b-instant\"}]}"});
  var h = ai("no-such-model").health();
  assertFalse(h.connected());
  assertTrue(h.problem().contains("no-such-model"));
 }

 @Test void healthExplainsARejectedKey() {
  replies.put("/openai/v1/models", new Object[]{401, "{\"error\":{\"message\":\"Invalid API Key\"}}"});
  var h = ai("llama-3.3-70b-versatile").health();
  assertFalse(h.connected());
  assertTrue(h.problem().contains("LAKSHYA_AI_API_KEY"));
 }

 @Test void matchSendsAChatRequestAndReturnsTheAnswer() {
  replies.put("/openai/v1/chat/completions", new Object[]{200,
   "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"  Strengths: Java and Spring.  \"}}]}"});
  var a = ai("llama-3.3-70b-versatile").match(7L);
  assertEquals("Strengths: Java and Spring.", a.result());
  assertTrue(a.aiGenerated()); assertEquals("Backend Engineer", a.jobTitle());
  assertEquals("/openai/v1/chat/completions", lastPath.get());
  assertEquals("Bearer gsk_test_key", lastAuth.get());
  String body = lastBody.get();
  assertTrue(body.contains("\"model\":\"llama-3.3-70b-versatile\""), body);
  assertTrue(body.contains("\"role\":\"system\"") && body.contains("\"role\":\"user\""), body);
  assertTrue(body.contains("Built REST services") && body.contains("Java, Spring, PostgreSQL"), body);
 }

 @Test void matchTurnsTheRateLimitIntoAPlainMessage() {
  replies.put("/openai/v1/chat/completions", new Object[]{429, "{\"error\":{\"message\":\"Rate limit\"}}"});
  var e = assertThrows(ResponseStatusException.class, () -> ai("llama-3.3-70b-versatile").match(7L));
  assertEquals(HttpStatus.SERVICE_UNAVAILABLE, e.getStatusCode());
  assertTrue(e.getReason().contains("free limit"), e.getReason());
 }

 @Test void reasoningModelsThinkBrieflyAndGetRoomToAnswer() {
  var gptOss = ai("openai/gpt-oss-120b").chatBody("sys", "user", 320, 0.2);
  assertEquals("low", gptOss.get("reasoning_effort"));
  assertEquals(1500, gptOss.get("max_tokens"));
  var plain = ai("llama-3.1-8b-instant").chatBody("sys", "user", 320, 0.2);
  assertFalse(plain.containsKey("reasoning_effort"));
  assertEquals(320, plain.get("max_tokens"));
  assertTrue(AIController.reasoning("o4-mini"));
  assertFalse(AIController.reasoning("gemini-2.5-flash"));
 }

 @Test void localhostStaysOnOllama() {
  var local = new AIController(jobs, profiles, "http://127.0.0.1:1", "qwen2.5:1.5b", "", 30, "auto");
  var h = local.health();
  assertEquals("Ollama", h.provider()); assertTrue(h.local()); assertFalse(h.connected());
 }

 @Test void providerSettingForcesTheProtocol() {
  replies.put("/models", new Object[]{200, "{\"data\":[]}"});
  String noV1 = "http://127.0.0.1:" + server.getAddress().getPort();
  var h = new AIController(jobs, profiles, noV1, "any", "k", 30, "openai").health();
  assertTrue(h.connected());
  assertEquals("/models", lastPath.get());
 }
}
