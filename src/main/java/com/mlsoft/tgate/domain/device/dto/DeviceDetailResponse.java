package com.mlsoft.tgate.domain.device.dto;

import com.mlsoft.tgate.domain.device.Device;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 단말 상세. (secretKey 는 포함하지 않는다) */
public record DeviceDetailResponse(
        String deviceId,
        String departmentId,
        String ip,
        String mac,
        String os,
        String agentVersion,
        Boolean avRunning,
        LocalDate avUpdatedAt,
        LocalDateTime lastReportedAt,
        LocalDateTime clientReportedAt,
        long elapsedSeconds,
        boolean unreported,
        boolean blocked,
        LocalDateTime updatedAt
) {

    public static DeviceDetailResponse of(Device device, LocalDateTime now) {
        return new DeviceDetailResponse(
                device.getDeviceId(),
                device.getDepartmentId(),
                device.getIp(),
                device.getMac(),
                device.getOs(),
                device.getAgentVersion(),
                device.getAvRunning(),
                device.getAvUpdatedAt(),
                device.getLastReportedAt(),
                device.getClientReportedAt(),
                Duration.between(device.getLastReportedAt(), now).toSeconds(),
                device.isUnreported(now),
                device.isBlocked(),
                device.getUpdatedAt()
        );
    }
}
