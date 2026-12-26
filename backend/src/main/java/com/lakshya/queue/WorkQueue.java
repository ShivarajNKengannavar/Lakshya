package com.lakshya.queue;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A work queue in PostgreSQL (table work_item, migration V13).
 * <ul>
 *  <li><b>Claim</b>: {@code FOR UPDATE SKIP LOCKED}, so any number of workers (and backend instances) can claim at the
 *      same time and each item goes to exactly one of them.</li>
 *  <li><b>Lease</b>: a claimed item belongs to its worker until the lease ends; {@link #heartbeat} extends it. An expired
 *      lease (crashed worker) is claimed again, or dead-lettered if that was the last attempt.</li>
 *  <li><b>Retry</b>: {@link #fail} schedules the next attempt with exponential backoff and jitter; after
 *      max_attempts the item becomes DEAD (the dead-letter queue).</li>
 *  <li><b>Idempotent enqueue</b>: a partial unique index allows one live (READY or RUNNING) item per kind and ref_id.</li>
 * </ul>
 * All times come from the database clock, so workers and backend instances agree.
 */
@Component
public class WorkQueue {
 public static final Duration BACKOFF_BASE=Duration.ofMinutes(1), BACKOFF_MAX=Duration.ofMinutes(30);
 /** PostgreSQL channel used to tell other backend instances that work may be due (see QueueNotifier). */
 public static final String CHANNEL="lakshya_queue";
 /** This process, so an instance can ignore its own notifications. */
 public static final String INSTANCE=java.util.UUID.randomUUID().toString().substring(0,8);
 private final JdbcTemplate db;
 private final boolean notify;
 private final Map<String,Signal> signals=new java.util.concurrent.ConcurrentHashMap<>();
 public WorkQueue(JdbcTemplate db){this(db,false);}
 @org.springframework.beans.factory.annotation.Autowired
 public WorkQueue(JdbcTemplate db,@org.springframework.beans.factory.annotation.Value("${lakshya.queue.notify:false}") boolean notify){this.db=db;this.notify=notify;}

 /**
  * Work may be due: wake this process's waiters (now, or at the given time) and, with lakshya.queue.notify on, every
  * other backend instance through PostgreSQL NOTIFY (delivered when the surrounding transaction commits).
  */
 public void publish(String kind,Instant wakeAt){
  if(wakeAt==null)signal(kind).bump();else signal(kind).wakeAt(wakeAt);
  if(notify){
   try{db.queryForObject("select pg_notify(?, ?)",Object.class,CHANNEL,kind+";"+(wakeAt==null?0:wakeAt.toEpochMilli())+";"+INSTANCE);}
   catch(Exception e){/* other instances fall back to their periodic check */}
  }
 }
 /** Parses a notification payload "kind;wakeMillis;instance" from another instance; null if it is our own or malformed. */
 public static String[] parse(String payload){
  if(payload==null)return null;
  String[] p=payload.split(";");
  if(p.length!=3||p[0].isBlank()||INSTANCE.equals(p[2]))return null;
  return p;
 }

 /**
  * In-memory wake-up for workers waiting on a long poll, so a waiting worker costs no database queries. It is bumped
  * whenever work may have become due (enqueue, requeue, a mode change), and remembers future times when something
  * becomes due by itself (a retry's backoff ends, a lease expires). One per queue kind, inside this process; with
  * several backend instances, waiters fall back to a periodic check (LISTEN/NOTIFY would make that instant).
  */
 public static final class Signal {
  private final Object lock=new Object();
  private long version;
  private final java.util.concurrent.ConcurrentSkipListSet<Instant> wakes=new java.util.concurrent.ConcurrentSkipListSet<>();
  public void bump(){synchronized(lock){version++;lock.notifyAll();}}
  public void wakeAt(Instant at){if(at==null)return;wakes.add(at);synchronized(lock){lock.notifyAll();}}
  public long version(){synchronized(lock){return version;}}
  /** True when a remembered time has come (and forgets those times). */
  public boolean due(Instant now){
   boolean any=false;
   while(!wakes.isEmpty()&&!wakes.first().isAfter(now)){wakes.pollFirst();any=true;}
   return any;
  }
  /** The next remembered time, or null. */
  public Instant nextWake(){return wakes.isEmpty()?null:wakes.first();}
  /** Waits until the version moves past seen, or until the given time (whichever is first). */
  public void await(long seen,Instant until) throws InterruptedException {
   synchronized(lock){
    while(version==seen){
     long ms=Duration.between(Instant.now(),until).toMillis();
     Instant w=nextWake();
     if(w!=null)ms=Math.min(ms,Duration.between(Instant.now(),w).toMillis());
     if(ms<=0)return;
     lock.wait(ms);
    }
   }
  }
 }
 public Signal signal(String kind){return signals.computeIfAbsent(kind,k->new Signal());}

 /** A claimed item. attempts includes this one. */
 public record Claim(long id,long refId,int attempts,int maxAttempts){}
 public record Item(long id,String kind,long refId,String state,int attempts,int maxAttempts,Instant runAfter,
   String leaseOwner,Instant leaseUntil,String lastError,Instant createdAt,Instant startedAt,Instant finishedAt){}
 /** scheduled: waiting for a retry's backoff to end. */
 public record Stats(Map<String,Long> byState,long dueNow,long scheduled,Long oldestDueSeconds,long doneLastHour,long failedLastHour,Double avgSeconds){}

 /** Adds an item unless one is already live for this kind and ref. Returns true when a new item was added. */
 public boolean enqueue(String kind,long refId,int priority,int maxAttempts,int attemptsSoFar){
  boolean added=insert(kind,refId,priority,maxAttempts,attemptsSoFar);
  if(added)publish(kind,null);
  return added;
 }
 private boolean insert(String kind,long refId,int priority,int maxAttempts,int attemptsSoFar){
  return db.update("""
    insert into work_item (kind, ref_id, state, priority, attempts, max_attempts, run_after)
    values (?, ?, 'READY', ?, ?, ?, now())
    on conflict (kind, ref_id) where state in ('READY','RUNNING') do nothing
    """,kind,refId,priority,Math.max(0,attemptsSoFar),Math.max(1,maxAttempts))==1;
 }

 /**
  * Claims the next due item of this kind for owner, for the lease. Before claiming, expired leases on items that have
  * used their last attempt are dead-lettered.
  */
 @Transactional
 public Optional<Claim> claim(String kind,String owner,Duration lease){
  db.update("""
    update work_item set state='DEAD', finished_at=now(), updated_at=now(), lease_owner=null, lease_until=null,
      last_error=coalesce(last_error||' ','')||'The worker stopped responding on the last attempt.'
    where kind=? and state='RUNNING' and lease_until < now() and attempts >= max_attempts
    """,kind);
  List<Claim> got=db.query("""
    update work_item set state='RUNNING', lease_owner=?, lease_until=now() + (? * interval '1 second'),
      attempts=attempts+1, started_at=now(), updated_at=now()
    where id = (
      select id from work_item
      where kind=? and attempts < max_attempts
        and ((state='READY' and run_after <= now()) or (state='RUNNING' and lease_until < now()))
      order by priority desc, run_after, id
      for update skip locked
      limit 1)
    returning id, ref_id, attempts, max_attempts
    """,(rs,n)->new Claim(rs.getLong(1),rs.getLong(2),rs.getInt(3),rs.getInt(4)),clip(owner,80),lease.toSeconds(),kind);
  if(!got.isEmpty())publish(kind,Instant.now().plus(lease).plusSeconds(1));   // if this worker vanishes, others take over
  return got.stream().findFirst();
 }

 /** The RUNNING item for this ref, if any. */
 public Optional<Long> running(String kind,long refId){
  return db.query("select id from work_item where kind=? and ref_id=? and state='RUNNING'",(rs,n)->rs.getLong(1),kind,refId).stream().findFirst();
 }

 /** Extends the lease of the running item for this ref. Returns false when there is none (the lease was lost). */
 public boolean heartbeat(String kind,long refId,Duration lease){
  publish(kind,Instant.now().plus(lease).plusSeconds(1));
  return db.update("update work_item set lease_until=now() + (? * interval '1 second'), updated_at=now() where kind=? and ref_id=? and state='RUNNING'",
    lease.toSeconds(),kind,refId)>0;
 }

 public void complete(long id){
  db.update("update work_item set state='DONE', finished_at=now(), updated_at=now(), lease_owner=null, lease_until=null where id=? and state='RUNNING'",id);
 }

 /** Records a failure: READY again after a backoff, or DEAD after the last attempt. Returns the new state. */
 @Transactional
 public String fail(long id,String error){
  List<int[]> row=db.query("select attempts, max_attempts from work_item where id=? and state='RUNNING' for update",
    (rs,n)->new int[]{rs.getInt(1),rs.getInt(2)},id);
  if(row.isEmpty())return "GONE";
  int attempts=row.get(0)[0],max=row.get(0)[1];
  boolean dead=attempts>=max;
  Duration wait=dead?Duration.ZERO:backoff(attempts);
  db.update("""
    update work_item set state=?, run_after=now() + (? * interval '1 second'), lease_owner=null, lease_until=null,
      last_error=?, updated_at=now(), finished_at=case when ? then now() else null end
    where id=?
    """,dead?"DEAD":"READY",wait.toSeconds(),clip(error,1000),dead,id);
  if(!dead)kindOf(id).ifPresent(k->publish(k,Instant.now().plus(wait)));
  return dead?"DEAD":"READY";
 }

 /** No longer needed (e.g. the owner skipped the job or applied by hand). */
 public int cancel(String kind,long refId,String reason){
  return db.update("update work_item set state='CANCELLED', finished_at=now(), updated_at=now(), lease_owner=null, lease_until=null, last_error=? where kind=? and ref_id=? and state in ('READY','RUNNING')",
    clip(reason,1000),kind,refId);
 }
 public void cancelItem(long id,String reason){
  db.update("update work_item set state='CANCELLED', finished_at=now(), updated_at=now(), lease_owner=null, lease_until=null, last_error=? where id=? and state in ('READY','RUNNING')",clip(reason,1000),id);
 }

 /** Starts over: any live item is cancelled and a fresh one (no attempts used) is queued. */
 @Transactional
 public void requeue(String kind,long refId,int priority,int maxAttempts){
  cancel(kind,refId,"Replaced by a manual retry.");
  enqueue(kind,refId,priority,maxAttempts,0);
 }
 private Optional<String> kindOf(long id){
  return db.query("select kind from work_item where id=?",(rs,n)->rs.getString(1),id).stream().findFirst();
 }

 /** Exponential backoff with jitter: about 1, 2, 4, 8 ... minutes (plus or minus 20%), at most 30 minutes. */
 public static Duration backoff(int attempt){
  long base=BACKOFF_BASE.toSeconds()*(1L<<Math.min(Math.max(attempt-1,0),10));
  long capped=Math.min(base,BACKOFF_MAX.toSeconds());
  double jitter=0.8+ThreadLocalRandom.current().nextDouble()*0.4;
  return Duration.ofSeconds(Math.max(1,Math.round(capped*jitter)));
 }

 public Stats stats(String kind){
  Map<String,Long> byState=new TreeMap<>();
  for(String s:List.of("READY","RUNNING","DONE","DEAD","CANCELLED"))byState.put(s,0L);
  db.query("select state, count(*) from work_item where kind=? group by state",rs->{byState.put(rs.getString(1),rs.getLong(2));},kind);
  Map<String,Object> m=db.queryForMap("""
    select
      count(*) filter (where state='READY' and run_after <= now()) as due,
      count(*) filter (where state='READY' and run_after > now()) as scheduled,
      extract(epoch from now() - min(run_after) filter (where state='READY' and run_after <= now())) as oldest,
      count(*) filter (where state='DONE' and finished_at > now() - interval '1 hour') as done_hour,
      count(*) filter (where last_error is not null and updated_at > now() - interval '1 hour' and state in ('READY','DEAD')) as failed_hour,
      (select avg(extract(epoch from finished_at - started_at)) from
        (select finished_at, started_at from work_item where kind=? and state='DONE' and started_at is not null order by finished_at desc limit 50) recent) as avg_seconds
    from work_item where kind=?
    """,kind,kind);
  Number oldest=(Number)m.get("oldest"), avg=(Number)m.get("avg_seconds");
  return new Stats(byState,((Number)m.get("due")).longValue(),((Number)m.get("scheduled")).longValue(),oldest==null?null:Math.round(oldest.doubleValue()),
    ((Number)m.get("done_hour")).longValue(),((Number)m.get("failed_hour")).longValue(),avg==null?null:Math.round(avg.doubleValue()*10)/10.0);
 }

 /** Most recent items of this kind, optionally in one state, newest first. */
 public List<Item> recent(String kind,String state,int limit){
  String sql="select id, kind, ref_id, state, attempts, max_attempts, run_after, lease_owner, lease_until, last_error, created_at, started_at, finished_at "
    +"from work_item where kind=?"+(state==null?"":" and state=?")+" order by updated_at desc, id desc limit ?";
  Object[] args=state==null?new Object[]{kind,Math.clamp(limit,1,200)}:new Object[]{kind,state,Math.clamp(limit,1,200)};
  return db.query(sql,(rs,n)->new Item(rs.getLong(1),rs.getString(2),rs.getLong(3),rs.getString(4),rs.getInt(5),rs.getInt(6),
    t(rs.getTimestamp(7)),rs.getString(8),t(rs.getTimestamp(9)),rs.getString(10),t(rs.getTimestamp(11)),t(rs.getTimestamp(12)),t(rs.getTimestamp(13))),args);
 }
 /** Makes a waiting item due now (used by the owner's "retry now" and by tests). */
 public void runNow(long id){
  if(db.update("update work_item set run_after=now(), updated_at=now() where id=? and state='READY'",id)>0)kindOf(id).ifPresent(k->publish(k,null));
 }

 private static Instant t(Timestamp ts){return ts==null?null:ts.toInstant();}
 private static String clip(String s,int max){return s==null?null:s.length()<=max?s:s.substring(0,max);}
}
