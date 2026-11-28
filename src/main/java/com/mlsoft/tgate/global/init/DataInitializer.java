package com.mlsoft.tgate.global.init;

import com.mlsoft.tgate.domain.admin.AdminUser;
import com.mlsoft.tgate.domain.admin.AdminUserRepository;
import com.mlsoft.tgate.domain.admin.Role;
import java.security.SecureRandom;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 서버 기동 시 테이블이 비어 있으면 초기 데이터를 적재한다.
 * - 부서 10개 (DEPT-01 ~ DEPT-10)
 * - 단말 10,000대 (PC-000001 ~ PC-010000, 부서당 1,000대) → JPA saveAll 대신 JDBC batchUpdate
 *   그중 500대(20대 중 1대)는 last_reported_at 을 6~15분 전으로 설정해 즉시 미보고 조회 검증 가능
 * - 관리자 계정 viewer(ROLE_VIEWER), admin(ROLE_ADMIN)
 * 테이블별로 비어 있을 때만 적재하므로 재기동해도 중복 생성되지 않는다.
 */
@Slf4j
@Component
public class DataInitializer implements ApplicationRunner {

    static final int DEPARTMENT_COUNT = 10;
    static final int DEVICES_PER_DEPARTMENT = 1_000;
    static final int DEVICE_COUNT = DEPARTMENT_COUNT * DEVICES_PER_DEPARTMENT;
    /** 20대 중 1대를 미보고 단말로 생성 → 10,000 / 20 = 500대 */
    static final int UNREPORTED_EVERY = 20;
    private static final int BATCH_SIZE = 1_000;

    private static final String[] DEPARTMENT_NAMES = {
            "경영지원팀", "인사팀", "재무팀", "영업1팀", "영업2팀",
            "마케팅팀", "개발1팀", "개발2팀", "인프라팀", "정보보안팀"
    };
    private static final String[] OS_VERSIONS = {"Windows 11 23H2", "Windows 11 24H2", "Windows 10 22H2"};

    private static final String INSERT_DEPARTMENT_SQL =
            "INSERT INTO departments (id, name, created_at) VALUES (?, ?, ?)";
    private static final String INSERT_DEVICE_SQL = """
            INSERT INTO devices (device_id, department_id, secret_key, ip, mac, os, agent_version,
                                 av_running, av_updated_at, client_reported_at, last_reported_at,
                                 blocked, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate jdbcTemplate;
    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final boolean enabled;
    private final String viewerPassword;
    private final String adminPassword;
    private final SecureRandom secureRandom = new SecureRandom();

    public DataInitializer(JdbcTemplate jdbcTemplate,
                           AdminUserRepository adminUserRepository,
                           PasswordEncoder passwordEncoder,
                           Clock clock,
                           @Value("${app.seed.enabled:true}") boolean enabled,
                           @Value("${app.seed.viewer-password}") String viewerPassword,
                           @Value("${app.seed.admin-password}") String adminPassword) {
        this.jdbcTemplate = jdbcTemplate;
        this.adminUserRepository = adminUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.enabled = enabled;
        this.viewerPassword = viewerPassword;
        this.adminPassword = adminPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("[Seed] app.seed.enabled=false, 초기 데이터 적재를 건너뜁니다.");
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        seedDepartments(now);
        seedDevices(now);
        seedAdminUsers(now);
    }

    private void seedDepartments(LocalDateTime now) {
        if (count("departments") > 0) {
            return;
        }
        List<Object[]> rows = new ArrayList<>();
        for (int d = 1; d <= DEPARTMENT_COUNT; d++) {
            rows.add(new Object[]{departmentId(d), DEPARTMENT_NAMES[d - 1], Timestamp.valueOf(now)});
        }
        jdbcTemplate.batchUpdate(INSERT_DEPARTMENT_SQL, rows);
        log.info("[Seed] 부서 {}개 생성", rows.size());
    }

    private void seedDevices(LocalDateTime now) {
        if (count("devices") > 0) {
            return;
        }
        long start = System.currentTimeMillis();
        List<Integer> seqs = new ArrayList<>(DEVICE_COUNT);
        for (int i = 1; i <= DEVICE_COUNT; i++) {
            seqs.add(i);
        }
        Timestamp createdAt = Timestamp.valueOf(now);
        LocalDate today = now.toLocalDate();

        jdbcTemplate.batchUpdate(INSERT_DEVICE_SQL, seqs, BATCH_SIZE, (ps, i) -> {
            int dept = (i - 1) / DEVICES_PER_DEPARTMENT + 1;
            int seqInDept = (i - 1) % DEVICES_PER_DEPARTMENT;
            Timestamp lastReportedAt = Timestamp.valueOf(lastReportedAt(i, now));

            ps.setString(1, String.format("PC-%06d", i));
            ps.setString(2, departmentId(dept));
            ps.setString(3, newSecretKey());
            ps.setString(4, String.format("10.%d.%d.%d", dept, seqInDept / 250, seqInDept % 250 + 1));
            // 02:xx 로 시작하는 로컬 관리(Locally Administered) MAC 대역 사용 → 실제 벤더 MAC 과 충돌 없음
            ps.setString(5, String.format("02:00:00:%02X:%02X:%02X", (i >> 16) & 0xFF, (i >> 8) & 0xFF, i & 0xFF));
            ps.setString(6, OS_VERSIONS[i % OS_VERSIONS.length]);
            ps.setString(7, i % 10 == 0 ? "5.9.8" : "6.0.3");
            ps.setBoolean(8, i % 50 != 0);
            ps.setDate(9, Date.valueOf(today.minusDays(i % 7)));
            ps.setTimestamp(10, lastReportedAt);
            ps.setTimestamp(11, lastReportedAt);
            ps.setBoolean(12, false);
            ps.setTimestamp(13, createdAt);
            ps.setTimestamp(14, createdAt);
        });
        log.info("[Seed] 단말 {}대 생성 (미보고 {}대) - {} ms",
                DEVICE_COUNT, DEVICE_COUNT / UNREPORTED_EVERY, System.currentTimeMillis() - start);
    }

    /**
     * 미보고 대상(20대 중 1대)은 6~15분 전, 나머지는 최근 30초 이내 보고로 설정한다.
     * <p>
     * 6~15분은 "기동 직후 미보고 단말이 보이도록" 넣는 시드 값일 뿐 조회 범위가 아니다.
     * 미보고 조회는 하한 없이 last_reported_at &lt; now - 5분 이므로 15분·1일 이상 보고가 없는 단말도 모두 조회된다.
     */
    static LocalDateTime lastReportedAt(int seq, LocalDateTime now) {
        if (seq % UNREPORTED_EVERY == 0) {
            int minutesAgo = 6 + (seq / UNREPORTED_EVERY) % 10;
            return now.minusMinutes(minutesAgo);
        }
        return now.minusSeconds(seq % 30);
    }

    private void seedAdminUsers(LocalDateTime now) {
        if (adminUserRepository.count() > 0) {
            return;
        }
        adminUserRepository.save(new AdminUser("viewer", passwordEncoder.encode(viewerPassword), Role.VIEWER, now));
        adminUserRepository.save(new AdminUser("admin", passwordEncoder.encode(adminPassword), Role.ADMIN, now));
        log.info("[Seed] 관리자 계정 생성: viewer(ROLE_VIEWER), admin(ROLE_ADMIN)");
    }

    /** 단말별 HMAC 사전 공유 비밀키: 256bit 난수 hex (소스·로그에 남기지 않음) */
    private String newSecretKey() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String departmentId(int dept) {
        return String.format("DEPT-%02d", dept);
    }

    private long count(String table) {
        Long count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return count == null ? 0 : count;
    }
}
