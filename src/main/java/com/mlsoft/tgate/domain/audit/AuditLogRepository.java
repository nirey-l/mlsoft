package com.mlsoft.tgate.domain.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Append-Only: 저장(save)과 조회만 사용한다. 수정·삭제 API 는 제공하지 않는다.
 */
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /** WHERE device_id = ? ORDER BY created_at DESC → idx_audit_logs_device_created */
    Page<AuditLog> findByDeviceId(String deviceId, Pageable pageable);

    long countByDeviceId(String deviceId);
}
