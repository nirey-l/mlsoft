package com.mlsoft.tgate.domain.device.dto;

import com.mlsoft.tgate.domain.device.Device;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 미보고 단말 목록 항목. (secretKey 는 포함하지 않는다)
 *
 * @param elapsedSeconds 마지막 서버 수신 시각으로부터 경과한 초
 */
public record UnreportedDeviceResponse(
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
        boolean blocked
) {

    public static UnreportedDeviceResponse of(Device device, LocalDateTime now) {
        return new UnreportedDeviceResponse(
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
                device.isBlocked()
        );
    }
}
