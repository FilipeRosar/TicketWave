package com.projeto.ticket_wave.modules.organizations.infrastructure.persistence;

import com.projeto.ticket_wave.modules.organizations.domain.OrganizationAuditAction;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "organization_audit_log")
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrganizationAuditEntry {
    @Id
    private UUID id;
    private UUID organizationId;
    private UUID actorId;
    @Enumerated(EnumType.STRING)
    private ActorType actorType;
    @Enumerated(EnumType.STRING)
    private OrganizationAuditAction action;
    private UUID resourceId;
    private Instant occurredAt;
    @Enumerated(EnumType.STRING)
    private Result result;
    private String previousValue;
    private String newValue;

    public OrganizationAuditEntry(UUID organizationId, UUID actorId, ActorType actorType,
                                  OrganizationAuditAction action, UUID resourceId,
                                  Enum<?> previousValue, Enum<?> newValue) {
        this.id = UUID.randomUUID();
        this.organizationId = organizationId;
        this.actorId = actorId;
        this.actorType = actorType;
        this.action = action;
        this.resourceId = resourceId;
        this.occurredAt = Instant.now();
        this.result = Result.SUCCESS;
        this.previousValue = previousValue == null ? null : previousValue.name();
        this.newValue = newValue == null ? null : newValue.name();
    }

    public enum ActorType { USER, STRIPE }
    public enum Result { SUCCESS }
}
