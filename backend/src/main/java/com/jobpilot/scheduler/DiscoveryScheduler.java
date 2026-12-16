package com.jobpilot.scheduler;
import com.jobpilot.service.DiscoveryService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
@Component
public class DiscoveryScheduler {
 private final DiscoveryService discovery;
 private final com.jobpilot.service.AutomaticDiscoveryService automatic;
 public DiscoveryScheduler(DiscoveryService discovery, com.jobpilot.service.AutomaticDiscoveryService automatic){this.discovery=discovery;this.automatic=automatic;}
 @Scheduled(initialDelayString="${jobpilot.discovery.initial-delay-ms:60000}",fixedDelayString="${jobpilot.discovery.interval-ms:21600000}")
 public void refresh(){discovery.syncAll();}
 @Scheduled(initialDelayString="${jobpilot.auto-discovery.initial-delay-ms:120000}",fixedDelayString="${jobpilot.auto-discovery.interval-ms:86400000}")
 public void refreshAutomatic(){automatic.refresh();}
}
