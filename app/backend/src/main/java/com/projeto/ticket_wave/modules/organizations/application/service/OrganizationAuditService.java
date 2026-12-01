package com.projeto.ticket_wave.modules.organizations.application.service;

import com.projeto.ticket_wave.modules.identity.application.port.CurrentUser;
import com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationAuditResponse;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationAuditAction;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationFinancialStatus;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationAuditEntry;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationAuditRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizationAuditService {
    private final CurrentUser currentUser;
    private final EntityManager entityManager;
    private final OrganizationAuditRepository auditLog;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID organizationId, OrganizationAuditAction action, UUID resourceId) {
        recordChange(organizationId, action, resourceId, null, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordChange(UUID organizationId, OrganizationAuditAction action, UUID resourceId,
                             Enum<?> previousValue, Enum<?> newValue) {
        entityManager.persist(new OrganizationAuditEntry(organizationId, currentUser.getCurrentUser().getId(),
                OrganizationAuditEntry.ActorType.USER, action, resourceId, previousValue, newValue));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordStripeStatus(UUID organizationId, OrganizationFinancialStatus before, OrganizationFinancialStatus after) {
        if (before == after) return;
        entityManager.persist(new OrganizationAuditEntry(organizationId, null, OrganizationAuditEntry.ActorType.STRIPE,
                OrganizationAuditAction.FINANCIAL_STATUS_CHANGED, organizationId, before, after));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("@organizationAccess.allowed(#organizationId, 'READ_AUDIT')")
    public Page<OrganizationAuditResponse> list(UUID organizationId, int page) {
        return auditLog.findByOrganizationIdOrderByOccurredAtDescIdDesc(organizationId, PageRequest.of(page, 20))
                .map(OrganizationAuditResponse::from);
    }
}
