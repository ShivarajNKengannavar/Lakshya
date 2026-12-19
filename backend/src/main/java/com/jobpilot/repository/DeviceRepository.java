package com.jobpilot.repository;
import com.jobpilot.entity.Device;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface DeviceRepository extends JpaRepository<Device,Long>{
 Optional<Device> findByTokenHash(String tokenHash);
 long countByRevokedAtIsNull();
 List<Device> findAllByOrderByCreatedAtDesc();
}
