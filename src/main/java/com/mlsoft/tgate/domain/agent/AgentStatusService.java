package com.mlsoft.tgate.domain.agent;

import com.mlsoft.tgate.domain.agent.dto.AgentStatusRequest;
import com.mlsoft.tgate.domain.agent.dto.AgentStatusResponse;
import com.mlsoft.tgate.domain.device.Device;
import com.mlsoft.tgate.domain.device.DeviceRepository;
import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 에이전트 상태 보고 처리.
 * <p>
 * 검증 순서 (앞 단계에서 실패하면 즉시 거부):
 * <ol>
 *   <li>X-Timestamp 형식 (400)</li>
 *   <li>X-Timestamp 가 서버 시각 ±허용 오차 이내인지 (403) — DB 조회 전에 오래된/재전송 요청을 걸러낸다</li>
 *   <li>사전 등록된 단말인지 (404)</li>
 *   <li>단말 secretKey 기반 HMAC 서명 일치 (403)</li>
 *   <li>등록된 MAC 주소 일치 (403)</li>
 * </ol>
 * 통과하면 last_reported_at 을 단말 시각(reportedAt)이 아닌 서버 수신 시각으로 갱신한다.
 */
@Slf4j
@Service
public class AgentStatusService {

    private final DeviceRepository deviceRepository;
    private final AgentSignatureVerifier signatureVerifier;
    private final Clock clock;
    private final long toleranceSeconds;

    public AgentStatusService(DeviceRepository deviceRepository,
                              AgentSignatureVerifier signatureVerifier,
                              Clock clock,
                              @Value("${app.agent.timestamp-tolerance-seconds:60}") long toleranceSeconds) {
        this.deviceRepository = deviceRepository;
        this.signatureVerifier = signatureVerifier;
        this.clock = clock;
        this.toleranceSeconds = toleranceSeconds;
    }

    @Transactional
    public AgentStatusResponse report(AgentStatusRequest request, byte[] rawBody, String timestamp, String signature) {
        verifyTimestamp(parseEpochSeconds(timestamp), request.deviceId());

        Device device = deviceRepository.findByDeviceId(request.deviceId())
                .orElseThrow(() -> reject(ErrorCode.DEVICE_NOT_FOUND, request.deviceId()));

        if (!signatureVerifier.verify(device.getSecretKey(), timestamp, rawBody, signature)) {
            throw reject(ErrorCode.INVALID_SIGNATURE, request.deviceId());
        }
        if (!device.hasMac(request.mac())) {
            throw reject(ErrorCode.MAC_MISMATCH, request.deviceId());
        }

        LocalDateTime serverReceivedAt = LocalDateTime.now(clock);
        LocalDateTime clientReportedAt = request.reportedAt()
                .atZoneSameInstant(clock.getZone())
                .toLocalDateTime();

        device.updateStatus(
                request.ip(),
                request.os(),
                request.agentVersion(),
                request.antivirus().running(),
                request.antivirus().updatedAt(),
                clientReportedAt,
                serverReceivedAt
        );
        return new AgentStatusResponse(device.getDeviceId(), device.isBlocked(), serverReceivedAt);
    }

    private long parseEpochSeconds(String timestamp) {
        try {
            return Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "X-Timestamp 는 Unix epoch 초 단위 정수여야 합니다.");
        }
    }

    private void verifyTimestamp(long requestEpochSeconds, String deviceId) {
        long serverEpochSeconds = clock.instant().getEpochSecond();
        if (Math.abs(serverEpochSeconds - requestEpochSeconds) > toleranceSeconds) {
            throw reject(ErrorCode.TIMESTAMP_EXPIRED, deviceId);
        }
    }

    /** 거부 사유를 보안 모니터링용으로 남긴다. (서명·비밀키 값은 기록하지 않음) */
    private BusinessException reject(ErrorCode errorCode, String deviceId) {
        log.warn("[Agent] 상태 보고 거부: deviceId={}, reason={}", deviceId, errorCode.name());
        return new BusinessException(errorCode);
    }
}
