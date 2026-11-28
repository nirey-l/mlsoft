package com.mlsoft.tgate.domain.device.dto;

import java.time.LocalDateTime;

public record DeviceBlockResponse(
        String deviceId,
        boolean blocked,
        Long auditLogId,
        LocalDateTime changedAt
) {
}
