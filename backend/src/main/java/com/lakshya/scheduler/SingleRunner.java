package com.lakshya.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * Runs a scheduled job on one backend instance at a time. With several instances (Docker Compose replicas,
 * Kubernetes), every instance's scheduler fires; the first to take the job's PostgreSQL advisory lock runs it and the
 * others skip this round. With a single instance the lock is always free, so nothing changes.
 * <p>
 * The lock is a session lock held on one pooled connection while the job runs, and released afterwards (or by the
 * database if the instance dies).
 */
@Component
public class SingleRunner {
 private static final Logger log=LoggerFactory.getLogger(SingleRunner.class);
 /** First half of every lock key ("LKSY"), so Lakshya's locks cannot collide with other users of the database. */
 static final int NAMESPACE=0x4C4B5359;
 private final JdbcTemplate db;
 public SingleRunner(JdbcTemplate db){this.db=db;}

 /** Runs the job if no other instance is running it; returns true if it ran here. */
 public boolean runAlone(String job,Runnable task){
  Boolean ran=db.execute((ConnectionCallback<Boolean>)c->{
   boolean locked;
   try(PreparedStatement ps=c.prepareStatement("select pg_try_advisory_lock(?, ?)")){
    ps.setInt(1,NAMESPACE);ps.setInt(2,job.hashCode());
    try(ResultSet rs=ps.executeQuery()){rs.next();locked=rs.getBoolean(1);}
   }
   if(!locked){log.debug("Skipping {}: another instance is running it.",job);return false;}
   try{task.run();return true;}
   finally{
    try(PreparedStatement ps=c.prepareStatement("select pg_advisory_unlock(?, ?)")){
     ps.setInt(1,NAMESPACE);ps.setInt(2,job.hashCode());ps.execute();
    }
   }
  });
  return Boolean.TRUE.equals(ran);
 }
}
