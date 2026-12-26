package com.lakshya.queue;

import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;

/**
 * Cross-instance wake-ups with PostgreSQL LISTEN/NOTIFY. When several backend instances share one database (Docker
 * Compose with replicas, Kubernetes), a job queued on instance A must wake a worker long-polling on instance B at once.
 * Every queue change calls {@link WorkQueue#publish}, which sends NOTIFY on {@link WorkQueue#CHANNEL}; this listener
 * receives the other instances' notifications and wakes the local waiters.
 * <p>
 * Off by default (lakshya.queue.notify=false): the listening connection stays open, which would keep a free,
 * auto-suspending database (Neon) awake around the clock. With one instance it is not needed anyway.
 */
@Component
public class QueueNotifier {
 private static final Logger log=LoggerFactory.getLogger(QueueNotifier.class);
 private final DataSource dataSource;
 private final WorkQueue queue;
 private final boolean enabled;
 private volatile boolean listening;
 private volatile boolean stopped;
 private Thread thread;

 public QueueNotifier(DataSource dataSource,WorkQueue queue,@Value("${lakshya.queue.notify:false}") boolean enabled){
  this.dataSource=dataSource;this.queue=queue;this.enabled=enabled;
 }

 @EventListener(ApplicationReadyEvent.class)
 public synchronized void start(){
  if(!enabled||thread!=null)return;
  thread=Thread.ofVirtual().name("queue-notify-listener").start(this::run);
 }

 @jakarta.annotation.PreDestroy
 public void stop(){stopped=true;if(thread!=null)thread.interrupt();}

 /** True while connected and listening (used by tests and health checks). */
 public boolean listening(){return listening;}

 private void run(){
  long backoff=1000;
  while(!stopped){
   try(Connection c=dataSource.getConnection();Statement st=c.createStatement()){
    st.execute("LISTEN "+WorkQueue.CHANNEL);
    PGConnection pg=c.unwrap(PGConnection.class);
    listening=true;backoff=1000;
    log.info("Listening for queue notifications from other instances (instance {}).",WorkQueue.INSTANCE);
    while(!stopped){
     PGNotification[] got=pg.getNotifications(10_000);   // waits up to 10 s; also keeps the connection checked
     if(got==null)continue;
     for(PGNotification n:got)handle(n.getParameter());
    }
   }catch(Exception e){
    listening=false;
    if(stopped)return;
    log.warn("Queue notifications interrupted ({}); reconnecting in {} s.",e.getClass().getSimpleName(),backoff/1000);
    try{Thread.sleep(backoff);}catch(InterruptedException ie){return;}
    backoff=Math.min(backoff*2,60_000);
   }
  }
  listening=false;
 }

 /** Wakes local waiters for a notification from another instance: now, or at the time it carries. */
 void handle(String payload){
  String[] p=WorkQueue.parse(payload);
  if(p==null)return;
  long wake;
  try{wake=Long.parseLong(p[1]);}catch(NumberFormatException e){return;}
  WorkQueue.Signal s=queue.signal(p[0]);
  if(wake<=0)s.bump();else s.wakeAt(Instant.ofEpochMilli(wake));
 }
}
