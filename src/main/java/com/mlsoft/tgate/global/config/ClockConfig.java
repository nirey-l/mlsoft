package com.mlsoft.tgate.global.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 서버 수신 시각(last_reported_at)·미보고 판정 기준 시각을 한 곳에서 얻기 위한 Clock.
 * 운영은 시스템 시계, 테스트는 고정 Clock 으로 교체해 5분 경계값을 결정적으로 검증한다.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemDefaultZone();
    }
}
