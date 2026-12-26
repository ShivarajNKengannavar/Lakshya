package com.lakshya.scheduler;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

/** Scheduled jobs run on one instance at a time (PostgreSQL advisory locks), on real PostgreSQL. */
@SpringBootTest
class SingleRunnerIntegrationTest {
 @Autowired SingleRunner runner;

 @Test void twoInstancesRacingForTheSameJobRunItOnce() throws Exception {
  String job = "test-job-" + UUID.randomUUID();
  AtomicInteger running = new AtomicInteger(), maxRunning = new AtomicInteger(), runs = new AtomicInteger();
  Runnable slow = () -> {
   int now = running.incrementAndGet();
   maxRunning.accumulateAndGet(now, Math::max);
   try { Thread.sleep(600); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
   runs.incrementAndGet();
   running.decrementAndGet();
  };
  CountDownLatch start = new CountDownLatch(1);
  try (var pool = Executors.newFixedThreadPool(2)) {   // two "instances": separate threads, separate connections
   Future<Boolean> a = pool.submit(() -> { start.await(); return runner.runAlone(job, slow); });
   Future<Boolean> b = pool.submit(() -> { start.await(); return runner.runAlone(job, slow); });
   start.countDown();
   boolean ranA = a.get(10, TimeUnit.SECONDS), ranB = b.get(10, TimeUnit.SECONDS);
   assertTrue(ranA ^ ranB, "exactly one instance ran it");
  }
  assertEquals(1, runs.get());
  assertEquals(1, maxRunning.get(), "never at the same time");
  assertTrue(runner.runAlone(job, () -> {}), "the lock is released afterwards");
 }

 @Test void differentJobsDoNotBlockEachOther() throws Exception {
  String one = "job-a-" + UUID.randomUUID(), two = "job-b-" + UUID.randomUUID();
  AtomicInteger inner = new AtomicInteger();
  assertTrue(runner.runAlone(one, () -> { if (runner.runAlone(two, inner::incrementAndGet)) inner.incrementAndGet(); }));
  assertEquals(2, inner.get());
 }

 @Test void aFailingJobStillReleasesTheLock() {
  String job = "test-fail-" + UUID.randomUUID();
  assertThrows(IllegalStateException.class, () -> runner.runAlone(job, () -> { throw new IllegalStateException("boom"); }));
  assertTrue(runner.runAlone(job, () -> {}));
 }
}
