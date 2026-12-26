package com.lakshya.scheduler;
import com.lakshya.service.DiscoveryService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
/** Background jobs. Each runs on one backend instance at a time when several share the database (SingleRunner). */
@Component
public class DiscoveryScheduler {
 private final DiscoveryService discovery;
 private final com.lakshya.service.AutomaticDiscoveryService automatic;
 private final com.lakshya.service.ShortlistService shortlist;
 private final SingleRunner runner;
 public DiscoveryScheduler(DiscoveryService discovery, com.lakshya.service.AutomaticDiscoveryService automatic, com.lakshya.service.ShortlistService shortlist, SingleRunner runner){
  this.discovery=discovery;this.automatic=automatic;this.shortlist=shortlist;this.runner=runner;
 }
 @Scheduled(initialDelayString="${lakshya.discovery.initial-delay-ms:60000}",fixedDelayString="${lakshya.discovery.interval-ms:21600000}")
 public void refresh(){runner.runAlone("board-sync",discovery::syncAll);}
 @Scheduled(initialDelayString="${lakshya.auto-discovery.initial-delay-ms:120000}",fixedDelayString="${lakshya.auto-discovery.interval-ms:86400000}")
 public void refreshAutomatic(){runner.runAlone("auto-discovery",automatic::refresh);}
 /** Autopilot: shortlist newly discovered listings for approval (whatever source imported them). */
 @Scheduled(initialDelayString="${lakshya.autopilot.initial-delay-ms:90000}",fixedDelayString="#{${lakshya.autopilot.scan-interval-minutes:5} * 60000}")
 public void shortlistNewJobs(){runner.runAlone("shortlist-scan",()->shortlist.scan(false));}
}
