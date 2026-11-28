package com.mlsoft.tgate.domain.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.mlsoft.tgate.domain.audit.AuditAction;
import com.mlsoft.tgate.domain.audit.AuditLog;
import com.mlsoft.tgate.domain.audit.AuditLogRepository;
import com.mlsoft.tgate.domain.device.dto.DeviceBlockRequest;
import com.mlsoft.tgate.domain.device.dto.DeviceBlockResponse;
import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
import com.mlsoft.tgate.global.security.Actor;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/**
 * 단말 차단·해제 및 감사 로그 기록 로직 단위 테스트 (고정 Clock + Mock Repository)
 */
class DeviceBlockServiceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-11-28T03:00:00Z");
    private static final String DEVICE_ID = "PC-000001";
    private static final Actor ADMIN = new Actor("admin", "ADMIN");

    private final DeviceRepository deviceRepository = mock(DeviceRepository.class);
    private final AuditLogRepository auditLogRepository = mock(AuditLogRepository.class);
    private final DeviceBlockService service =
            new DeviceBlockService(deviceRepository, auditLogRepository, Clock.fixed(NOW, SEOUL));
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private Device device;

    @BeforeEach
    void setUp() {
        device = DeviceFixture.device(DEVICE_ID, "02:00:00:00:00:01", "k", LocalDateTime.now(), false);
        given(deviceRepository.findForUpdateByDeviceId(DEVICE_ID)).willReturn(Optional.of(device));
        given(auditLogRepository.save(any(AuditLog.class))).willAnswer(invocation -> invocation.getArgument(0));
    }

    @ParameterizedTest(name = "reason=[{0}]")
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("요청 DTO 검증: 차단 사유가 null·빈 문자열·공백이면 reason 필드 검증 실패")
    void blank_reason_fails_bean_validation(String reason) {
        Set<ConstraintViolation<DeviceBlockRequest>> violations = validator.validate(new DeviceBlockRequest(reason));

        assertThat(violations).hasSize(1);
        assertThat(violations.iterator().next().getPropertyPath().toString()).isEqualTo("reason");
    }

    @Test
    @DisplayName("요청 DTO 검증: 사유 500자 초과는 실패")
    void too_long_reason_fails_bean_validation() {
        assertThat(validator.validate(new DeviceBlockRequest("a".repeat(501)))).hasSize(1);
        assertThat(validator.validate(new DeviceBlockRequest("a".repeat(500)))).isEmpty();
    }

    @ParameterizedTest(name = "reason=[{0}]")
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("서비스 검증: 사유 누락 시 400 C001, 단말 조회·상태 변경·감사 로그 저장이 일어나지 않는다")
    void blank_reason_is_rejected_by_service(String reason) {
        assertThatThrownBy(() -> service.block(DEVICE_ID, reason, ADMIN))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);

        verify(deviceRepository, never()).findForUpdateByDeviceId(anyString());
        verify(auditLogRepository, never()).save(any());
        assertThat(device.isBlocked()).isFalse();
    }

    @Test
    @DisplayName("차단: 상태 변경과 함께 누가·언제·어떤 단말·무엇을·왜 가 담긴 감사 로그 1건을 같은 시각으로 기록")
    void block_changes_state_and_records_audit_log() {
        DeviceBlockResponse response = service.block(DEVICE_ID, "  악성코드 의심  ", ADMIN);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        AuditLog log = captor.getValue();
        LocalDateTime now = LocalDateTime.ofInstant(NOW, SEOUL);

        assertThat(device.isBlocked()).isTrue();
        assertThat(device.getUpdatedAt()).isEqualTo(now);
        assertThat(log.getDeviceId()).isEqualTo(DEVICE_ID);
        assertThat(log.getAction()).isEqualTo(AuditAction.BLOCK);
        assertThat(log.getReason()).isEqualTo("악성코드 의심"); // 앞뒤 공백 제거
        assertThat(log.getActorUsername()).isEqualTo("admin");
        assertThat(log.getActorRole()).isEqualTo("ADMIN");
        assertThat(log.getCreatedAt()).isEqualTo(now);
        assertThat(response.blocked()).isTrue();
        assertThat(response.changedAt()).isEqualTo(now);
    }

    @Test
    @DisplayName("이미 차단된 단말 차단은 409 D002 이고 감사 로그를 남기지 않는다")
    void block_already_blocked_is_conflict() {
        Device blocked = DeviceFixture.device(DEVICE_ID, "02:00:00:00:00:01", "k", LocalDateTime.now(), true);
        given(deviceRepository.findForUpdateByDeviceId(DEVICE_ID)).willReturn(Optional.of(blocked));

        assertThatThrownBy(() -> service.block(DEVICE_ID, "중복 차단", ADMIN))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.ALREADY_BLOCKED);
        verify(auditLogRepository, never()).save(any());
    }

    @Test
    @DisplayName("차단되지 않은 단말 해제는 409 D003 이고 감사 로그를 남기지 않는다")
    void unblock_not_blocked_is_conflict() {
        assertThatThrownBy(() -> service.unblock(DEVICE_ID, "해제", ADMIN))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOT_BLOCKED);
        verify(auditLogRepository, never()).save(any());
    }

    @Test
    @DisplayName("해제: blocked=false 와 UNBLOCK 감사 로그")
    void unblock_records_unblock_audit_log() {
        Device blocked = DeviceFixture.device(DEVICE_ID, "02:00:00:00:00:01", "k", LocalDateTime.now(), true);
        given(deviceRepository.findForUpdateByDeviceId(DEVICE_ID)).willReturn(Optional.of(blocked));

        service.unblock(DEVICE_ID, "치료 완료", ADMIN);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        assertThat(blocked.isBlocked()).isFalse();
        assertThat(captor.getValue().getAction()).isEqualTo(AuditAction.UNBLOCK);
    }

    @Test
    @DisplayName("없는 단말은 404 D001")
    void unknown_device_is_not_found() {
        given(deviceRepository.findForUpdateByDeviceId("PC-999999")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.block("PC-999999", "사유", ADMIN))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.DEVICE_NOT_FOUND);
    }
}
