package com.mlsoft.tgate.domain.audit.dto;

import com.mlsoft.tgate.domain.audit.AuditAction;
import com.mlsoft.tgate.domain.audit.AuditLog;
import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        String deviceId,
        AuditAction action,
        String reason,
        String actorUsername,
        String actorRole,
        LocalDateTime createdAt
) {

    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(log.getId(), log.getDeviceId(), log.getAction(), log.getReason(),
                log.getActorUsername(), log.getActorRole(), log.getCreatedAt());
    }
}
