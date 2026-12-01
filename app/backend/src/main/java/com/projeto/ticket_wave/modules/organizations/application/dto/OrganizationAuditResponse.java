package com.projeto.ticket_wave.modules.organizations.application.dto;

import com.projeto.ticket_wave.modules.organizations.domain.OrganizationAuditAction;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationAuditEntry;

import java.time.Instant;
import java.util.UUID;

public record OrganizationAuditResponse(
        UUID id, UUID organizationId, UUID actorId, OrganizationAuditEntry.ActorType actorType,
        OrganizationAuditAction action, UUID resourceId, Instant occurredAt, OrganizationAuditEntry.Result result,
        String previousValue, String newValue
) {
    public static OrganizationAuditResponse from(OrganizationAuditEntry entry) {
        return new OrganizationAuditResponse(entry.getId(), entry.getOrganizationId(), entry.getActorId(),
                entry.getActorType(), entry.getAction(), entry.getResourceId(), entry.getOccurredAt(),
                entry.getResult(), entry.getPreviousValue(), entry.getNewValue());
    }
}
