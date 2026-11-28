package com.mlsoft.tgate.global.init;

import static org.assertj.core.api.Assertions.assertThat;

import com.mlsoft.tgate.domain.admin.AdminUserRepository;
import com.mlsoft.tgate.domain.admin.Role;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest
class DataInitializerTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AdminUserRepository adminUserRepository;

    @Autowired
    PasswordEncoder passwordEncoder;

    @Autowired
    DataInitializer dataInitializer;

    @Test
    void 기동_시_부서_10개_단말_10000대_관리자_2명이_적재된다() {
        assertThat(count("SELECT COUNT(*) FROM departments")).isEqualTo(10);
        assertThat(count("SELECT COUNT(*) FROM devices")).isEqualTo(10_000);
        assertThat(count("SELECT COUNT(DISTINCT department_id) FROM devices")).isEqualTo(10);
        assertThat(count("SELECT COUNT(DISTINCT mac) FROM devices")).isEqualTo(10_000);
        assertThat(count("SELECT COUNT(DISTINCT secret_key) FROM devices")).isEqualTo(10_000);

        assertThat(adminUserRepository.findByUsername("viewer")).hasValueSatisfying(u -> {
            assertThat(u.getRole()).isEqualTo(Role.VIEWER);
            assertThat(passwordEncoder.matches("test-viewer-pw", u.getPassword())).isTrue();
        });
        assertThat(adminUserRepository.findByUsername("admin")).hasValueSatisfying(u ->
                assertThat(u.getRole()).isEqualTo(Role.ADMIN));
    }

    @Test
    void 단말_500대는_6분에서_15분_전_보고로_적재되어_즉시_미보고_대상이_된다() {
        // 적재 기준 시각 대비 5분 초과 → 정확히 500대
        LocalDateTime seededAt = jdbcTemplate.queryForObject(
                "SELECT MAX(created_at) FROM devices", LocalDateTime.class);
        Long unreported = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM devices WHERE last_reported_at < ?", Long.class, seededAt.minusMinutes(5));
        assertThat(unreported).isEqualTo(500);
    }

    @Test
    void 미보고_대상_시각은_6분에서_15분_전_범위이다() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 28, 12, 0, 0);
        for (int seq = DataInitializer.UNREPORTED_EVERY; seq <= DataInitializer.DEVICE_COUNT;
             seq += DataInitializer.UNREPORTED_EVERY) {
            LocalDateTime at = DataInitializer.lastReportedAt(seq, now);
            assertThat(at).isBetween(now.minusMinutes(15), now.minusMinutes(6));
        }
        assertThat(DataInitializer.lastReportedAt(1, now)).isAfter(now.minusMinutes(5));
    }

    @Test
    void 재실행해도_데이터가_중복_적재되지_않는다() {
        dataInitializer.run(new DefaultApplicationArguments());

        assertThat(count("SELECT COUNT(*) FROM departments")).isEqualTo(10);
        assertThat(count("SELECT COUNT(*) FROM devices")).isEqualTo(10_000);
        assertThat(adminUserRepository.count()).isEqualTo(2);
    }

    private long count(String sql) {
        return jdbcTemplate.queryForObject(sql, Long.class);
    }
}
