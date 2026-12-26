package com.lakshya.queue;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.time.Instant;

/**
 * Queue depth as metrics, for dashboards and autoscaling (Prometheus at /actuator/prometheus when
 * LAKSHYA_MANAGEMENT_EXPOSE includes "prometheus"):
 * <pre>
 *   lakshya_queue_items{kind,state}       items by state (READY, RUNNING, DONE, DEAD, CANCELLED)
 *   lakshya_queue_due{kind}               READY and due now: what workers should be picking up
 *   lakshya_queue_scheduled{kind}         READY but waiting for a retry's backoff
 *   lakshya_queue_oldest_due_seconds{kind} how long the oldest due item has waited (0 when none)
 *   lakshya_queue_done_last_hour{kind}    throughput
 * </pre>
 * Values come from one stats query, cached for 10 seconds, so frequent scrapes cost little. Nothing is queried
 * unless something reads the metrics.
 */
@Component
public class QueueMetrics {
 static final Duration CACHE=Duration.ofSeconds(10);
 static final String[] KINDS={"AUTO_APPLY"};
 private final WorkQueue queue;
 private final java.util.Map<String,Cached> cache=new java.util.concurrent.ConcurrentHashMap<>();
 private record Cached(WorkQueue.Stats stats,Instant at){}

 public QueueMetrics(WorkQueue queue,MeterRegistry registry){
  this.queue=queue;
  for(String kind:KINDS){
   for(String state:new String[]{"READY","RUNNING","DONE","DEAD","CANCELLED"})
    Gauge.builder("lakshya.queue.items",()->stats(kind).byState().getOrDefault(state,0L)).tag("kind",kind).tag("state",state)
      .description("Work items by state").register(registry);
   Gauge.builder("lakshya.queue.due",()->stats(kind).dueNow()).tag("kind",kind).description("Items due now").register(registry);
   Gauge.builder("lakshya.queue.scheduled",()->stats(kind).scheduled()).tag("kind",kind).description("Items waiting for a retry's backoff").register(registry);
   Gauge.builder("lakshya.queue.oldest.due.seconds",()->{Long s=stats(kind).oldestDueSeconds();return s==null?0:s;}).tag("kind",kind)
     .description("Age of the oldest due item").baseUnit("seconds").register(registry);
   Gauge.builder("lakshya.queue.done.last.hour",()->stats(kind).doneLastHour()).tag("kind",kind).description("Items finished in the last hour").register(registry);
  }
 }

 WorkQueue.Stats stats(String kind){
  Cached c=cache.get(kind);
  if(c==null||c.at().isBefore(Instant.now().minus(CACHE))){
   c=new Cached(queue.stats(kind),Instant.now());
   cache.put(kind,c);
  }
  return c.stats();
 }
}
