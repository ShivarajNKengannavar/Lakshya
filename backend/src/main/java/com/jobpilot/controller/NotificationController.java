package com.jobpilot.controller;

import com.jobpilot.entity.Notification;
import com.jobpilot.repository.NotificationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.List;

/** Bell feed: newest 30 notifications plus the unread count. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
 private final NotificationRepository notifications;
 public NotificationController(NotificationRepository notifications){this.notifications=notifications;}
 public record Feed(List<Notification> items,long unread){}

 @GetMapping public Feed feed(){return new Feed(notifications.findTop30ByOrderByCreatedAtDesc(),notifications.countByReadAtIsNull());}
 @PostMapping("/read-all") public ResponseEntity<Void> readAll(){notifications.markAllRead(Instant.now());return ResponseEntity.noContent().build();}
 @PostMapping("/{id}/read") public ResponseEntity<Void> read(@PathVariable Long id){
  Notification n=notifications.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  if(n.readAt==null){n.readAt=Instant.now();notifications.save(n);}
  return ResponseEntity.noContent().build();
 }
}
