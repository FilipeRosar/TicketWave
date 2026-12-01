package com.projeto.ticket_wave.modules.organizations.application.dto;

import com.projeto.ticket_wave.modules.organizations.domain.OrganizationMemberRole;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationType;

import java.util.UUID;

public record OrganizationContextResponse(
        UUID id, String name, OrganizationType type, String commercialName, OrganizationMemberRole role
) {
    public record Active(OrganizationContextResponse organization, OrganizationOnboardingResponse onboarding) {
    }
}
