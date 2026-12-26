package com.lakshya.queue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The work queue against real PostgreSQL (V13). Not transactional on purpose: the concurrency test needs real
 * competing transactions. Each test uses its own queue kind and removes its rows afterwards.
 */
@SpringBootTest
class WorkQueueIntegrationTest {
 @Autowired WorkQueue queue;
 @Autowired JdbcTemplate db;
 private final String kind = "TEST-" + UUID.randomUUID().toString().substring(0, 8);

 @AfterEach void clean() { db.update("delete from work_item where kind=?", kind); }

 private String state(long id) { return db.queryForObject("select state from work_item where id=?", String.class, id); }
 private void expireLease(long id) { db.update("update work_item set lease_until=now() - interval '1 second' where id=?", id); }

 @Test void enqueueIsIdempotentWhileAnItemIsLive() {
  assertTrue(queue.enqueue(kind, 1, 0, 3, 0));
  assertFalse(queue.enqueue(kind, 1, 0, 3, 0), "one live item per ref");
  var c = queue.claim(kind, "w1", Duration.ofMinutes(5)).orElseThrow();
  assertFalse(queue.enqueue(kind, 1, 0, 3, 0), "still live while running");
  queue.complete(c.id());
  assertTrue(queue.enqueue(kind, 1, 0, 3, 0), "a finished item does not block new work");
 }

 @Test void concurrentWorkersEachGetDifferentItems() throws Exception {
  int items = 30, workers = 8;
  for (int i = 1; i <= items; i++) queue.enqueue(kind, i, 0, 3, 0);
  Set<Long> claimed = ConcurrentHashMap.newKeySet();
  List<Long> duplicates = Collections.synchronizedList(new ArrayList<>());
  CountDownLatch start = new CountDownLatch(1);
  try (var pool = Executors.newFixedThreadPool(workers)) {
   List<Future<?>> all = new ArrayList<>();
   for (int w = 0; w < workers; w++) {
    String name = "worker-" + w;
    all.add(pool.submit(() -> {
     start.await();
     while (true) {
      Optional<WorkQueue.Claim> c = queue.claim(kind, name, Duration.ofMinutes(5));
      if (c.isEmpty()) return null;
      if (!claimed.add(c.get().refId())) duplicates.add(c.get().refId());
     }
    }));
   }
   start.countDown();
   for (Future<?> f : all) f.get(60, TimeUnit.SECONDS);
  }
  assertEquals(items, claimed.size(), "every item was claimed");
  assertTrue(duplicates.isEmpty(), "no item was claimed twice: " + duplicates);
  assertEquals(items, db.queryForObject("select count(*) from work_item where kind=? and state='RUNNING'", Integer.class, kind));
 }

 @Test void higherPriorityGoesFirst() {
  queue.enqueue(kind, 1, 0, 3, 0);
  queue.enqueue(kind, 2, 5, 3, 0);
  assertEquals(2, queue.claim(kind, "w", Duration.ofMinutes(5)).orElseThrow().refId());
 }

 @Test void failureWaitsForTheBackoffThenRetriesThenDeadLetters() {
  queue.enqueue(kind, 7, 0, 2, 0);
  var first = queue.claim(kind, "w", Duration.ofMinutes(5)).orElseThrow();
  assertEquals(1, first.attempts());
  assertEquals("READY", queue.fail(first.id(), "Page took too long"));
  assertEquals(1, queue.stats(kind).scheduled(), "waiting for its backoff");
  assertEquals(0, queue.stats(kind).dueNow());
  assertTrue(queue.claim(kind, "w", Duration.ofMinutes(5)).isEmpty(), "not claimable before the backoff ends");
  Integer waitSeconds = db.queryForObject("select extract(epoch from run_after - now())::int from work_item where id=?", Integer.class, first.id());
  assertTrue(waitSeconds >= 40 && waitSeconds <= 80, "about a minute of backoff, got " + waitSeconds);
  queue.runNow(first.id());
  var second = queue.claim(kind, "w", Duration.ofMinutes(5)).orElseThrow();
  assertEquals(first.id(), second.id());
  assertEquals(2, second.attempts());
  assertEquals("DEAD", queue.fail(second.id(), "Still failing"));
  assertEquals("DEAD", state(second.id()));
  assertTrue(queue.claim(kind, "w", Duration.ofMinutes(5)).isEmpty(), "dead items are never claimed");
  assertEquals("Still failing", db.queryForObject("select last_error from work_item where id=?", String.class, second.id()));
 }

 @Test void expiredLeasesAreReclaimedAndDeadLetteredOnTheLastAttempt() {
  queue.enqueue(kind, 9, 0, 2, 0);
  var a = queue.claim(kind, "crashed", Duration.ofMinutes(5)).orElseThrow();
  assertTrue(queue.claim(kind, "other", Duration.ofMinutes(5)).isEmpty(), "an active lease is respected");
  expireLease(a.id());
  var b = queue.claim(kind, "other", Duration.ofMinutes(5)).orElseThrow();
  assertEquals(a.id(), b.id());
  assertEquals(2, b.attempts());
  assertEquals("other", db.queryForObject("select lease_owner from work_item where id=?", String.class, b.id()));
  expireLease(b.id());
  assertTrue(queue.claim(kind, "third", Duration.ofMinutes(5)).isEmpty());
  assertEquals("DEAD", state(b.id()), "the last attempt's worker stopped responding");
 }

 @Test void heartbeatExtendsTheLeaseAndCancelStopsWork() {
  queue.enqueue(kind, 11, 0, 3, 0);
  var c = queue.claim(kind, "w", Duration.ofSeconds(30)).orElseThrow();
  assertTrue(queue.heartbeat(kind, 11, Duration.ofMinutes(10)));
  Integer left = db.queryForObject("select extract(epoch from lease_until - now())::int from work_item where id=?", Integer.class, c.id());
  assertTrue(left > 500, "lease extended to about 10 minutes, got " + left);
  assertEquals(1, queue.cancel(kind, 11, "Skipped by the owner"));
  assertEquals("CANCELLED", state(c.id()));
  assertFalse(queue.heartbeat(kind, 11, Duration.ofMinutes(10)), "a cancelled item has no lease to extend");
 }

 @Test void requeueStartsOverWithNoAttemptsUsed() {
  queue.enqueue(kind, 12, 0, 1, 0);
  var c = queue.claim(kind, "w", Duration.ofMinutes(5)).orElseThrow();
  assertEquals("DEAD", queue.fail(c.id(), "x"));
  queue.requeue(kind, 12, 0, 3);
  var again = queue.claim(kind, "w", Duration.ofMinutes(5)).orElseThrow();
  assertNotEquals(c.id(), again.id());
  assertEquals(1, again.attempts());
 }

 @Test void statsCountByStateAndThroughput() {
  for (int i = 1; i <= 3; i++) queue.enqueue(kind, i, 0, 3, 0);
  var c = queue.claim(kind, "w", Duration.ofMinutes(5)).orElseThrow();
  queue.complete(c.id());
  queue.claim(kind, "w", Duration.ofMinutes(5)).orElseThrow();
  var s = queue.stats(kind);
  assertEquals(1, s.byState().get("DONE"));
  assertEquals(1, s.byState().get("RUNNING"));
  assertEquals(1, s.byState().get("READY"));
  assertEquals(1, s.dueNow());
  assertEquals(1, s.doneLastHour());
  assertEquals(3, queue.recent(kind, null, 10).size());
  assertEquals(1, queue.recent(kind, "DONE", 10).size());
 }

 @Test void enqueueWakesWaitersAndFailuresScheduleAWake() {
  var sig = queue.signal(kind);
  long v = sig.version();
  queue.enqueue(kind, 21, 0, 3, 0);
  assertTrue(sig.version() > v, "enqueue bumps the signal");
  long v2 = sig.version();
  assertFalse(queue.enqueue(kind, 21, 0, 3, 0));
  assertEquals(v2, sig.version(), "a duplicate enqueue does not wake anyone");
  var c = queue.claim(kind, "w", Duration.ofMinutes(5)).orElseThrow();
  queue.fail(c.id(), "x");
  var wake = sig.nextWake();
  assertNotNull(wake, "the retry time is remembered");
  long inSeconds = Duration.between(java.time.Instant.now(), wake).toSeconds();
  assertTrue(inSeconds >= 40 && inSeconds <= 80, "wakes when the backoff ends, in " + inSeconds + " s");
 }

 @Test void backoffGrowsExponentiallyWithJitterAndACap() {
  for (int i = 0; i < 50; i++) {
   long b1 = WorkQueue.backoff(1).toSeconds(), b3 = WorkQueue.backoff(3).toSeconds(), b20 = WorkQueue.backoff(20).toSeconds();
   assertTrue(b1 >= 48 && b1 <= 72, "1 minute +-20%: " + b1);
   assertTrue(b3 >= 192 && b3 <= 288, "4 minutes +-20%: " + b3);
   assertTrue(b20 <= 30 * 60 * 1.2 + 1, "capped at about 30 minutes: " + b20);
  }
 }
}
