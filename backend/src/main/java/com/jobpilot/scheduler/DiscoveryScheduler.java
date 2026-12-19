package com.jobpilot.scheduler;
import com.jobpilot.service.DiscoveryService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
@Component
public class DiscoveryScheduler {
 private final DiscoveryService discovery;
 private final com.jobpilot.service.AutomaticDiscoveryService automatic;
 private final com.jobpilot.service.ShortlistService shortlist;
 public DiscoveryScheduler(DiscoveryService discovery, com.jobpilot.service.AutomaticDiscoveryService automatic, com.jobpilot.service.ShortlistService shortlist){
  this.discovery=discovery;this.automatic=automatic;this.shortlist=shortlist;
 }
 @Scheduled(initialDelayString="${jobpilot.discovery.initial-delay-ms:60000}",fixedDelayString="${jobpilot.discovery.interval-ms:21600000}")
 public void refresh(){discovery.syncAll();}
 @Scheduled(initialDelayString="${jobpilot.auto-discovery.initial-delay-ms:120000}",fixedDelayString="${jobpilot.auto-discovery.interval-ms:86400000}")
 public void refreshAutomatic(){automatic.refresh();}
 /** Autopilot: shortlist newly discovered listings for approval (whatever source imported them). */
 @Scheduled(initialDelayString="${jobpilot.autopilot.initial-delay-ms:90000}",fixedDelayString="${jobpilot.autopilot.scan-interval-ms:300000}")
 public void shortlistNewJobs(){shortlist.scan(false);}
}
