package com.projeto.ticket_wave.modules.organizations.application.service;

import com.projeto.ticket_wave.modules.events.infrastructure.persistence.EventJpaRepository;
import com.projeto.ticket_wave.modules.organizations.application.dto.PublicOrganizationResponse;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationStatus;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationJpaRepository;
import com.projeto.ticket_wave.shared.exception.NotFoundException;
import com.projeto.ticket_wave.shared.web.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PublicOrganizationService {
    private final OrganizationJpaRepository organizations;
    private final EventJpaRepository events;

    public PublicOrganizationResponse get(String slug, int page) {
        var organization = organizations.findByPublicSlugAndStatusAndCommercialNameIsNotNull(slug, OrganizationStatus.ACTIVE)
                .orElseThrow(() -> new NotFoundException("Página do organizador não encontrada."));
        return new PublicOrganizationResponse(organization.getCommercialName(), organization.getCommercialDescription(),
                organization.getLogoUrl(), organization.getPublicSlug(),
                PageResponse.from(events.findPublicByOrganization(organization.getId(), PageRequest.of(page, 12))));
    }
}
