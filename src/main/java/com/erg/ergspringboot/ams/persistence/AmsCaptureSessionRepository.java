package com.erg.ergspringboot.ams.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AmsCaptureSessionRepository extends JpaRepository<AmsCaptureSession, String> {

    Optional<AmsCaptureSession> findByIdAndTenantId(String id, String tenantId);

    boolean existsByTenantIdAndRoomId(String tenantId, String roomId);
}
