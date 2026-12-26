package com.lakshya.queue;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.sql.DataSource;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.time.Instant;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Several backend instances: queue changes travel through PostgreSQL LISTEN/NOTIFY, and queue depth is published
 * for Prometheus. Real PostgreSQL; notify and the prometheus endpoint switched on for this context only.
 */
@org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics   // tests switch metrics export off by default
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
  properties = {"lakshya.queue.notify=true", "management.endpoints.web.exposure.include=health,prometheus"})
class QueueNotifyIntegrationTest {
 @Autowired WorkQueue queue;
 @Autowired QueueNotifier notifier;
 @Autowired JdbcTemplate db;
 @Autowired DataSource dataSource;
 @Autowired MeterRegistry registry;
 @LocalServerPort int port;
 private final String kind = "TEST-" + UUID.randomUUID().toString().substring(0, 8);

 @AfterEach void clean() { db.update("delete from work_item where kind=?", kind); }

 private void awaitListening() throws InterruptedException {
  for (int i = 0; i < 100 && !notifier.listening(); i++) Thread.sleep(100);
  assertTrue(notifier.listening(), "the listener connects at startup");
 }
 private void notifyAsOtherInstance(String payload) {
  db.queryForObject("select pg_notify(?, ?)", Object.class, WorkQueue.CHANNEL, payload);
 }

 @Test void aNotificationFromAnotherInstanceWakesLocalWaiters() throws Exception {
  awaitListening();
  var signal = queue.signal(kind);
  long before = signal.version();
  notifyAsOtherInstance(kind + ";0;other-instance");
  for (int i = 0; i < 50 && signal.version() == before; i++) Thread.sleep(100);
  assertTrue(signal.version() > before, "woken within 5 s by another instance's NOTIFY");
 }

 @Test void aWakeTimeFromAnotherInstanceIsRemembered() throws Exception {
  awaitListening();
  long at = Instant.now().plusSeconds(90).toEpochMilli();
  notifyAsOtherInstance(kind + ";" + at + ";other-instance");
  var signal = queue.signal(kind);
  for (int i = 0; i < 50 && signal.nextWake() == null; i++) Thread.sleep(100);
  assertEquals(at, signal.nextWake().toEpochMilli(), "e.g. another instance's retry backoff ends then");
 }

 @Test void ourOwnNotificationsAreIgnored() {
  assertNull(WorkQueue.parse(kind + ";0;" + WorkQueue.INSTANCE));
  assertNull(WorkQueue.parse("garbage"));
  assertNotNull(WorkQueue.parse(kind + ";0;someone-else"));
 }

 @Test void enqueueingSendsANotify() throws Exception {
  try (Connection c = dataSource.getConnection()) {
   c.createStatement().execute("LISTEN " + WorkQueue.CHANNEL);
   PGConnection pg = c.unwrap(PGConnection.class);
   pg.getNotifications(100);   // drain anything earlier
   queue.enqueue(kind, 1, 0, 3, 0);
   String seen = null;
   for (int i = 0; i < 30 && seen == null; i++) {
    PGNotification[] got = pg.getNotifications(200);
    if (got != null) for (PGNotification n : got) if (n.getParameter().startsWith(kind + ";")) seen = n.getParameter();
   }
   assertEquals(kind + ";0;" + WorkQueue.INSTANCE, seen);
  }
 }

 @Test void queueDepthIsPublishedForPrometheus() throws Exception {
  double due = registry.get("lakshya.queue.due").tag("kind", "AUTO_APPLY").gauge().value();
  assertEquals(queue.stats("AUTO_APPLY").dueNow(), (long) due);
  var res = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/prometheus")).build(),
    HttpResponse.BodyHandlers.ofString());
  assertEquals(200, res.statusCode());
  assertTrue(res.body().contains("lakshya_queue_due{kind=\"AUTO_APPLY\"}"), "metric present");
  assertTrue(res.body().contains("lakshya_queue_items{kind=\"AUTO_APPLY\",state=\"DEAD\"}"));
 }
}
