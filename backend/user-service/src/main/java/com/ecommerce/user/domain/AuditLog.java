package com.ecommerce.user.domain;

import com.ecommerce.platform.web.CorrelationContext;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/** Append-only record of security-relevant changes. Never store credentials in {@code detail}. */
@Entity
@Table(name = "user_audit_logs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditLog implements Persistable<UUID> {

    @Id
    private UUID id;
    private UUID userId;
    private UUID actorId;
    private String action;
    private String detail;
    private String correlationId;
    private Instant createdAt;

    public static AuditLog of(UUID userId, UUID actorId, String action, String detail) {
        AuditLog log = new AuditLog();
        log.id = UUID.randomUUID();
        log.userId = userId;
        log.actorId = actorId;
        log.action = action;
        log.detail = detail;
        log.correlationId = CorrelationContext.currentOrNull();
        log.createdAt = Instant.now();
        return log;
    }

    @Override
    public boolean isNew() {
        return true;
    }
}
