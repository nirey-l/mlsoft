package com.mlsoft.tgate.domain.agent.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 에이전트 상태 보고 본문.
 * <pre>
 * {
 *   "deviceId": "PC-000123",
 *   "ip": "10.1.2.33",
 *   "mac": "00:1A:2B:3C:4D:5E",
 *   "os": "Windows 11 23H2",
 *   "agentVersion": "6.0.3",
 *   "antivirus": { "running": true, "updatedAt": "2026-11-25" },
 *   "reportedAt": "2026-11-26T10:15:30+09:00"
 * }
 * </pre>
 */
public record AgentStatusRequest(
        @NotBlank @Size(max = 20)
        String deviceId,

        @NotBlank @Size(max = 45)
        @Pattern(regexp = "^[0-9A-Fa-f:.]+$", message = "IP 주소 형식이 올바르지 않습니다.")
        String ip,

        @NotBlank
        @Pattern(regexp = "^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$", message = "MAC 주소 형식이 올바르지 않습니다.")
        String mac,

        @NotBlank @Size(max = 100)
        String os,

        @NotBlank @Size(max = 20)
        String agentVersion,

        @NotNull @Valid
        Antivirus antivirus,

        /** 단말 로컬 시각 (오프셋 포함 ISO-8601). 참고용으로만 저장한다. */
        @NotNull
        OffsetDateTime reportedAt
) {

    public record Antivirus(
            @NotNull Boolean running,
            /** 백신 엔진 업데이트 일자 (yyyy-MM-dd) */
            @NotNull LocalDate updatedAt
    ) {
    }
}
