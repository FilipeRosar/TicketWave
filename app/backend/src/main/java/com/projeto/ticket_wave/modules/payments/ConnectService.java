package com.projeto.ticket_wave.modules.payments;

import com.projeto.ticket_wave.modules.identity.application.port.CurrentUser;
import com.projeto.ticket_wave.modules.organizations.application.service.OrganizationAuditService;
import com.projeto.ticket_wave.modules.organizations.domain.*;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationJpaRepository;
import com.projeto.ticket_wave.modules.organizations.infrastructure.security.OrganizationAccess;
import com.projeto.ticket_wave.shared.exception.ConflictException;
import com.projeto.ticket_wave.shared.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ConnectService {
    private final OrganizationJpaRepository organizations;
    private final OrganizationAccess access;
    private final CurrentUser currentUser;
    private final StripeGateway stripe;
    private final OrganizationAuditService audit;

    @Transactional
    @PreAuthorize("@organizationAccess.allowed(#organizationId, 'EDIT_COMMERCIAL_PROFILE')")
    public String onboarding(UUID organizationId) {
        var organization = organizations.findForMembershipChange(organizationId)
                .orElseThrow(() -> new NotFoundException("Organização indisponível."));
        access.require(organizationId, currentUser.getCurrentUser().getId(), OrganizationPermission.EDIT_COMMERCIAL_PROFILE);
        if (organization.getVerificationStatus() != VerificationStatus.APPROVED) {
            throw new ConflictException("Conclua a verificação cadastral antes de configurar recebimentos.");
        }
        if (organization.getStripeAccountId() == null) {
            var before = organization.getFinancialStatus();
            organization.linkStripeAccount(stripe.createAccount(organizationId));
            audit.recordChange(organizationId, OrganizationAuditAction.RECEIVING_ACCOUNT_LINKED, organizationId,
                    before, organization.getFinancialStatus());
        }
        return stripe.onboarding(organization.getStripeAccountId());
    }

    @Transactional
    public void refresh(String accountId) {
        organizations.findByStripeAccountId(accountId).ifPresent(organization -> {
            var before = organization.getFinancialStatus();
            organization.updateReceivingStatus(organization.getStatus() == OrganizationStatus.ACTIVE
                    && organization.getVerificationStatus() == VerificationStatus.APPROVED
                    && stripe.receivingEnabled(accountId));
            audit.recordStripeStatus(organization.getId(), before, organization.getFinancialStatus());
        });
    }
}
