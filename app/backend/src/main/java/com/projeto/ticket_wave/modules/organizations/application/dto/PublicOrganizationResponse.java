package com.projeto.ticket_wave.modules.organizations.application.dto;

import com.projeto.ticket_wave.shared.web.PageResponse;

import java.time.LocalDateTime;

public record PublicOrganizationResponse(
        String commercialName, String description, String logoUrl, String slug, PageResponse<PublicEvent> events
) {
    public record PublicEvent(String slug, String title, String shortDescription, LocalDateTime startDate) {
    }
}
