package com.mlsoft.tgate.domain.device;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 미보고 판정 규칙: 서버 수신 시각(last_reported_at) 기준 5분을 "초과"해 보고가 없으면 미보고.
 * <p>
 * 하한이 없는 한쪽 범위 조건(last_reported_at &lt; now - 5분)이므로 15분, 1일 이상 보고가 없는 단말도 모두 포함된다.
 * 조회 쿼리와 도메인 판정이 같은 기준 시각(cutoff)을 쓰도록 한 곳에 둔다.
 */
public final class UnreportedPolicy {

    public static final Duration THRESHOLD = Duration.ofMinutes(5);

    private UnreportedPolicy() {
    }

    /** 이 시각보다 이전(<)에 마지막으로 보고한 단말이 미보고 대상이다. */
    public static LocalDateTime cutoff(LocalDateTime now) {
        return now.minus(THRESHOLD);
    }

    public static boolean isUnreported(LocalDateTime lastReportedAt, LocalDateTime now) {
        return lastReportedAt.isBefore(cutoff(now));
    }
}
