package com.jobpilot.controller;
import com.jobpilot.service.AutomaticDiscoveryService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auto-discovery")
public class AutomaticDiscoveryController {
 private final AutomaticDiscoveryService discovery;
 public AutomaticDiscoveryController(AutomaticDiscoveryService discovery){this.discovery=discovery;}
 @GetMapping("/status") public AutomaticDiscoveryService.DiscoveryStatus status(){return discovery.status();}
 @PostMapping("/refresh") public AutomaticDiscoveryService.DiscoverResult refresh(){return discovery.refresh();}
}
