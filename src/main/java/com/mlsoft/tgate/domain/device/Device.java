package com.mlsoft.tgate.domain.device;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 단말 마스터. 30초 주기 보고를 이력으로 쌓지 않고 단말당 1행의 최신 상태를 갱신한다.
 * 실제 DDL 은 schema.sql 이 담당하며, 아래 인덱스 선언은 매핑 문서화 목적이다.
 */
@Entity
@Table(
        name = "devices",
        uniqueConstraints = @UniqueConstraint(name = "uk_devices_device_id", columnNames = "device_id"),
        indexes = {
                @Index(name = "idx_devices_dept_last_reported", columnList = "department_id, last_reported_at"),
                @Index(name = "idx_devices_last_reported", columnList = "last_reported_at")
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Device {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false, length = 20, updatable = false)
    private String deviceId;

    @Column(name = "department_id", nullable = false, length = 20)
    private String departmentId;

    /** 단말별 HMAC-SHA256 사전 공유 비밀키. 응답 DTO 로 절대 노출하지 않는다. */
    @Column(name = "secret_key", nullable = false, length = 64)
    private String secretKey;

    @Column(nullable = false, length = 45)
    private String ip;

    @Column(nullable = false, length = 17)
    private String mac;

    @Column(length = 100)
    private String os;

    @Column(name = "agent_version", length = 20)
    private String agentVersion;

    @Column(name = "av_running")
    private Boolean avRunning;

    @Column(name = "av_updated_at")
    private LocalDate avUpdatedAt;

    /** 에이전트가 보낸 보고 시각(참고용). 단말 시계는 조작 가능하므로 판정에 쓰지 않는다. */
    @Column(name = "client_reported_at")
    private LocalDateTime clientReportedAt;

    /** 서버 수신 시각. 5분 초과 미보고 판정의 유일한 기준. */
    @Column(name = "last_reported_at", nullable = false)
    private LocalDateTime lastReportedAt;

    @Column(nullable = false)
    private boolean blocked;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
