package com.mlsoft.tgate.domain.device;

import com.mlsoft.tgate.global.exception.BusinessException;
import com.mlsoft.tgate.global.exception.ErrorCode;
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
import org.hibernate.annotations.DynamicUpdate;

/**
 * 단말 마스터. 30초 주기 보고를 이력으로 쌓지 않고 단말당 1행의 최신 상태를 갱신한다.
 * 실제 DDL 은 schema.sql 이 담당하며, 아래 인덱스 선언은 매핑 문서화 목적이다.
 * <p>
 * {@code @DynamicUpdate}: 변경된 컬럼만 UPDATE 한다. 에이전트 상태 갱신과 관리자 차단이 동시에 일어나도
 * 상태 갱신 UPDATE 에 blocked 컬럼이 포함되지 않으므로 차단 결과를 덮어쓰지 않는다(Lost Update 방지).
 */
@Entity
@DynamicUpdate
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

    /**
     * 에이전트 상태 보고 반영. MAC 은 등록값과 일치 검증을 통과한 경우에만 호출되므로 갱신하지 않는다.
     *
     * @param clientReportedAt 에이전트가 보낸 시각 (참고용)
     * @param serverReceivedAt 서버 수신 시각 → last_reported_at (미보고 판정 기준)
     */
    public void updateStatus(String ip, String os, String agentVersion, Boolean avRunning, LocalDate avUpdatedAt,
                             LocalDateTime clientReportedAt, LocalDateTime serverReceivedAt) {
        this.ip = ip;
        this.os = os;
        this.agentVersion = agentVersion;
        this.avRunning = avRunning;
        this.avUpdatedAt = avUpdatedAt;
        this.clientReportedAt = clientReportedAt;
        this.lastReportedAt = serverReceivedAt;
        this.updatedAt = serverReceivedAt;
    }

    /** 차단. 이미 차단된 단말이면 409 (상태 충돌) */
    public void block(LocalDateTime now) {
        if (blocked) {
            throw new BusinessException(ErrorCode.ALREADY_BLOCKED);
        }
        this.blocked = true;
        this.updatedAt = now;
    }

    /** 차단 해제. 차단 상태가 아니면 409 (상태 충돌) */
    public void unblock(LocalDateTime now) {
        if (!blocked) {
            throw new BusinessException(ErrorCode.NOT_BLOCKED);
        }
        this.blocked = false;
        this.updatedAt = now;
    }

    public boolean isUnreported(LocalDateTime now) {
        return UnreportedPolicy.isUnreported(lastReportedAt, now);
    }

    /** 표기 차이(대소문자, '-' 구분자)를 무시하고 등록 MAC 과 비교한다. */
    public boolean hasMac(String mac) {
        return mac != null && normalizeMac(this.mac).equals(normalizeMac(mac));
    }

    private static String normalizeMac(String mac) {
        return mac.trim().toUpperCase().replace('-', ':');
    }
}
