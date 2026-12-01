package com.projeto.ticket_wave.modules.organizations.adapters.rest;

import com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationAuditResponse;
import com.projeto.ticket_wave.modules.organizations.application.service.OrganizationAuditService;
import com.projeto.ticket_wave.shared.web.PageResponse;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/v1/api/organizations/{organizationId}/audit")
@RequiredArgsConstructor
public class OrganizationAuditController {
    private final OrganizationAuditService audit;

    @GetMapping
    public ResponseEntity<PageResponse<OrganizationAuditResponse>> list(
            @PathVariable UUID organizationId, @RequestParam(defaultValue = "0") @Min(0) int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(PageResponse.from(audit.list(organizationId, page)));
    }
}
