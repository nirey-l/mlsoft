package com.mlsoft.tgate.domain.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mlsoft.tgate.domain.audit.AuditLogRepository;
import com.mlsoft.tgate.global.security.Actor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;

/**
 * 차단·감사 로그 트랜잭션 원자성 통합 테스트.
 * <p>
 * 실제 DB(H2) 제약 위반으로 감사 로그 INSERT 를 실패시킨다: reason 컬럼은 VARCHAR(500) 인데
 * 컨트롤러 DTO 검증(@Size(max=500))을 거치지 않고 서비스를 직접 호출해 501자를 넣는다.
 * 테스트 자체에는 트랜잭션을 걸지 않아 서비스의 @Transactional 이 실제로 커밋/롤백되는지를 본다.
 */
@SpringBootTest
class DeviceBlockAtomicityTest {

    private static final String DEVICE_ID = "PC-007001";

    @Autowired
    DeviceBlockService deviceBlockService;

    @Autowired
    DeviceRepository deviceRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Test
    @DisplayName("감사 로그 저장이 실패하면 단말 차단 상태 변경도 롤백되어 '기록 없는 차단'이 남지 않는다")
    void block_is_rolled_back_when_audit_log_insert_fails() {
        String tooLongReason = "a".repeat(501);

        assertThatThrownBy(() -> deviceBlockService.block(DEVICE_ID, tooLongReason, new Actor("admin", "ADMIN")))
                .isInstanceOf(DataAccessException.class);

        assertThat(deviceRepository.findByDeviceId(DEVICE_ID).orElseThrow().isBlocked()).isFalse();
        assertThat(auditLogRepository.countByDeviceId(DEVICE_ID)).isZero();
    }
}
