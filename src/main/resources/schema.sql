-- =====================================================================
-- mlsoft_tgate 스키마 (MySQL 8.x)
-- 애플리케이션 기동 시 spring.sql.init 으로 실행된다. (IF NOT EXISTS 로 재기동 안전)
-- =====================================================================

-- 부서
CREATE TABLE IF NOT EXISTS departments (
    id         VARCHAR(20)  NOT NULL,              -- 부서 ID (DEPT-01 ~ DEPT-10)
    name       VARCHAR(100) NOT NULL,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 단말 마스터: 보고 이력을 누적하지 않고 단말당 1행의 "최신 상태"를 갱신(UPDATE)한다.
CREATE TABLE IF NOT EXISTS devices (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    device_id          VARCHAR(20)  NOT NULL,      -- 단말 ID (PC-000001)
    department_id      VARCHAR(20)  NOT NULL,
    secret_key         VARCHAR(64)  NOT NULL,      -- 단말별 HMAC-SHA256 사전 공유 비밀키
    ip                 VARCHAR(45)  NOT NULL,      -- IPv6 최대 길이 고려
    mac                VARCHAR(17)  NOT NULL,      -- 등록 MAC (요청 위조 검증 기준)
    os                 VARCHAR(100) NULL,
    agent_version      VARCHAR(20)  NULL,
    av_running         BOOLEAN      NULL,          -- 백신 실행 여부
    av_updated_at      DATE         NULL,          -- 백신 엔진 업데이트 일자
    client_reported_at DATETIME(6)  NULL,          -- 에이전트가 보낸 보고 시각 (참고용, 신뢰하지 않음)
    last_reported_at   DATETIME(6)  NOT NULL,      -- 서버 수신 시각 (미보고 판정 기준)
    blocked            BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at         DATETIME(6)  NOT NULL,
    updated_at         DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_devices_device_id (device_id),
    -- 부서 필터 + 시간 범위: WHERE department_id = ? AND last_reported_at < ? ORDER BY last_reported_at
    KEY idx_devices_dept_last_reported (department_id, last_reported_at),
    -- 전체 조회 시간 범위: WHERE last_reported_at < ? ORDER BY last_reported_at
    KEY idx_devices_last_reported (last_reported_at),
    CONSTRAINT fk_devices_department FOREIGN KEY (department_id) REFERENCES departments (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 관리 콘솔 사용자 (ROLE_VIEWER / ROLE_ADMIN)
CREATE TABLE IF NOT EXISTS admin_users (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    username   VARCHAR(50)  NOT NULL,
    password   VARCHAR(100) NOT NULL,              -- BCrypt 해시
    role       VARCHAR(20)  NOT NULL,              -- VIEWER | ADMIN
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_admin_users_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- 감사 로그: Append-Only (애플리케이션에 수정·삭제 경로 없음)
-- 단말 삭제 여부와 무관하게 기록을 보존하기 위해 devices 에 FK 를 걸지 않고 device_id 값을 그대로 남긴다.
CREATE TABLE IF NOT EXISTS audit_logs (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    device_id      VARCHAR(20)  NOT NULL,
    action         VARCHAR(10)  NOT NULL,          -- BLOCK | UNBLOCK
    reason         VARCHAR(500) NOT NULL,
    actor_username VARCHAR(50)  NOT NULL,
    actor_role     VARCHAR(20)  NOT NULL,
    created_at     DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    -- 단말별 감사 이력 조회: WHERE device_id = ? ORDER BY created_at DESC
    KEY idx_audit_logs_device_created (device_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
