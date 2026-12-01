package com.projeto.ticket_wave.modules.organizations.application.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdatePublicOrganizationRequest(
        @Size(max = 80) @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*",
                message = "Use letras minúsculas sem acentos, números e hífens no endereço.") String slug,
        @Size(max = 2048) String logoUrl
) {
}
