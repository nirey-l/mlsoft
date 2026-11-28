package com.mlsoft.tgate.domain.device;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 미보고 판정 경계값 단위 테스트: "5분 초과" = last_reported_at &lt; now - 5분
 */
class UnreportedPolicyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 28, 12, 0, 0);

    @Test
    @DisplayName("4분 59초 전 보고는 정상")
    void reportedAt_4m59s_ago_is_normal() {
        assertThat(UnreportedPolicy.isUnreported(NOW.minusMinutes(4).minusSeconds(59), NOW)).isFalse();
    }

    @Test
    @DisplayName("5분 1초 전 보고는 미보고")
    void reportedAt_5m01s_ago_is_unreported() {
        assertThat(UnreportedPolicy.isUnreported(NOW.minusMinutes(5).minusSeconds(1), NOW)).isTrue();
    }

    @Test
    @DisplayName("정확히 5분 전은 '초과'가 아니므로 정상")
    void reportedAt_exactly_5m_ago_is_normal() {
        assertThat(UnreportedPolicy.isUnreported(NOW.minusMinutes(5), NOW)).isFalse();
    }

    @Test
    @DisplayName("1일 전 보고도 미보고 (하한 없음)")
    void reportedAt_1day_ago_is_unreported() {
        assertThat(UnreportedPolicy.isUnreported(NOW.minusDays(1), NOW)).isTrue();
    }

    @Test
    @DisplayName("조회 쿼리 기준 시각(cutoff)은 now - 5분")
    void cutoff_is_now_minus_5_minutes() {
        assertThat(UnreportedPolicy.cutoff(NOW)).isEqualTo(LocalDateTime.of(2026, 11, 28, 11, 55, 0));
    }

    @Test
    @DisplayName("Device.isUnreported 도 같은 규칙을 따른다")
    void device_uses_same_policy() {
        Device normal = DeviceFixture.device("PC-000001", "02:00:00:00:00:01", "k",
                NOW.minusMinutes(4).minusSeconds(59), false);
        Device unreported = DeviceFixture.device("PC-000002", "02:00:00:00:00:02", "k",
                NOW.minusMinutes(5).minusSeconds(1), false);

        assertThat(normal.isUnreported(NOW)).isFalse();
        assertThat(unreported.isUnreported(NOW)).isTrue();
    }
}
