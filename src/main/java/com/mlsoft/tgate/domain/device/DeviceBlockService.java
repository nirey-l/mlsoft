package com.mlsoft.tgate.domain.device;

import com.mlsoft.tgate.domain.audit.AuditAction;
import com.mlsoft.tgate.domain.audit.AuditLog;
import com.mlsoft.tgate.domain.audit.AuditLogRepository;
import com.mlsoft.tgate.domain.device.dto.DeviceBlockResponse;
import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
import com.mlsoft.tgate.global.security.Actor;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 단말 차단·해제.
 * 단말 상태 변경과 감사 로그 INSERT 를 하나의 트랜잭션으로 묶는다.
 * 감사 로그 저장이 실패하면 차단 상태 변경도 함께 롤백되어 "기록 없는 차단"이 생기지 않는다.
 */
@Service
@RequiredArgsConstructor
public class DeviceBlockService {

    private final DeviceRepository deviceRepository;
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    @Transactional
    public DeviceBlockResponse block(String deviceId, String reason, Actor actor) {
        return changeBlockState(deviceId, reason, actor, AuditAction.BLOCK);
    }

    @Transactional
    public DeviceBlockResponse unblock(String deviceId, String reason, Actor actor) {
        return changeBlockState(deviceId, reason, actor, AuditAction.UNBLOCK);
    }

    private DeviceBlockResponse changeBlockState(String deviceId, String reason, Actor actor, AuditAction action) {
        // 컨트롤러의 @NotBlank 와 별개로 서비스 단에서도 사유 누락을 막는다 (다른 호출 경로 대비)
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "차단·해제 사유(reason)는 필수입니다.");
        }
        Device device = deviceRepository.findForUpdateByDeviceId(deviceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.DEVICE_NOT_FOUND));

        LocalDateTime now = LocalDateTime.now(clock);
        if (action == AuditAction.BLOCK) {
            device.block(now);
        } else {
            device.unblock(now);
        }

        AuditLog auditLog = auditLogRepository.save(
                new AuditLog(deviceId, action, reason.trim(), actor.username(), actor.role(), now));
        return new DeviceBlockResponse(deviceId, device.isBlocked(), auditLog.getId(), now);
    }
}
