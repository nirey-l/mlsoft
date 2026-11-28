package com.mlsoft.tgate.domain.agent.dto;

import java.time.LocalDateTime;

/**
 * 상태 보고 처리 결과. blocked 로 현재 차단 상태를 에이전트에 알려 단말 측 네트워크 격리에 사용한다.
 */
public record AgentStatusResponse(
        String deviceId,
        boolean blocked,
        LocalDateTime serverReceivedAt
) {
}
