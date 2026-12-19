package com.jobpilot.repository;
import com.jobpilot.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
public interface NotificationRepository extends JpaRepository<Notification,Long>{
 List<Notification> findTop30ByOrderByCreatedAtDesc();
 long countByReadAtIsNull();
 @Modifying @Transactional
 @Query("update Notification n set n.readAt = :now where n.readAt is null")
 int markAllRead(@Param("now") Instant now);
}
