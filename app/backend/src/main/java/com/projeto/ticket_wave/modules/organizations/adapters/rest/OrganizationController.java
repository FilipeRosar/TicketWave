package com.projeto.ticket_wave.modules.organizations.adapters.rest;

import com.projeto.ticket_wave.modules.organizations.application.dto.CreateOrganizationRequest;
import com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationContextResponse;
import com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationOnboardingResponse;
import com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationResponse;
import com.projeto.ticket_wave.modules.organizations.application.dto.UpdateCommercialProfileRequest;
import com.projeto.ticket_wave.modules.organizations.application.dto.UpdatePublicOrganizationRequest;
import com.projeto.ticket_wave.modules.organizations.application.service.OrganizationOnboardingService;
import com.projeto.ticket_wave.modules.organizations.application.service.OrganizationRegistrationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/api/organizations")
@RequiredArgsConstructor
public class OrganizationController {
    private final OrganizationRegistrationService registration;
    private final OrganizationOnboardingService onboarding;

    @GetMapping
    public ResponseEntity<List<OrganizationContextResponse>> contexts() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(onboarding.contexts());
    }

    @GetMapping("/{id}/context")
    public ResponseEntity<OrganizationContextResponse.Active> context(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(onboarding.context(id));
    }

    @GetMapping("/onboarding")
    public ResponseEntity<List<OrganizationOnboardingResponse>> onboarding() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(onboarding.list());
    }

    @PutMapping("/{id}/commercial-profile")
    public ResponseEntity<OrganizationOnboardingResponse> updateCommercialProfile(
            @PathVariable UUID id, @Valid @RequestBody UpdateCommercialProfileRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(onboarding.updateCommercialProfile(id, request));
    }

    @PutMapping("/{id}/public-profile")
    public ResponseEntity<OrganizationOnboardingResponse> updatePublicProfile(
            @PathVariable UUID id, @Valid @RequestBody UpdatePublicOrganizationRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(onboarding.updatePublicProfile(id, request));
    }

    @PostMapping
    public ResponseEntity<OrganizationResponse> create(@Valid @RequestBody CreateOrganizationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(registration.create(request));
    }
}
