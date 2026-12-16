package com.jobpilot.scheduler;
import com.jobpilot.service.DiscoveryService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
@Component
public class DiscoveryScheduler {
 private final DiscoveryService discovery;
 public DiscoveryScheduler(DiscoveryService discovery){this.discovery=discovery;}
 @Scheduled(initialDelayString="${jobpilot.discovery.initial-delay-ms:60000}",fixedDelayString="${jobpilot.discovery.interval-ms:21600000}")
 public void refresh(){discovery.syncAll();}
}
