package com.mlsoft.tgate.domain.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * 감사 로그 (Append-Only).
 * - 누가(actorUsername, actorRole), 언제(createdAt), 어떤 단말을(deviceId), 무엇을(action), 왜(reason)
 * - @Immutable: Hibernate 가 UPDATE 를 발행하지 않으며, 수정·삭제 API 를 두지 않는다.
 */
@Entity
@Immutable
@Table(
        name = "audit_logs",
        indexes = @Index(name = "idx_audit_logs_device_created", columnList = "device_id, created_at")
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "device_id", nullable = false, length = 20)
    private String deviceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AuditAction action;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "actor_username", nullable = false, length = 50)
    private String actorUsername;

    @Column(name = "actor_role", nullable = false, length = 20)
    private String actorRole;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public AuditLog(String deviceId, AuditAction action, String reason,
                    String actorUsername, String actorRole, LocalDateTime createdAt) {
        this.deviceId = deviceId;
        this.action = action;
        this.reason = reason;
        this.actorUsername = actorUsername;
        this.actorRole = actorRole;
        this.createdAt = createdAt;
    }
}
