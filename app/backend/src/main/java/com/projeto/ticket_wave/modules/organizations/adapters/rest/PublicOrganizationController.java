package com.projeto.ticket_wave.modules.organizations.adapters.rest;

import com.projeto.ticket_wave.modules.organizations.application.dto.PublicOrganizationResponse;
import com.projeto.ticket_wave.modules.organizations.application.service.PublicOrganizationService;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/api/public/organizations")
@RequiredArgsConstructor
public class PublicOrganizationController {
    private final PublicOrganizationService organizations;

    @GetMapping("/{slug}")
    public ResponseEntity<PublicOrganizationResponse> get(
            @PathVariable String slug, @RequestParam(defaultValue = "0") @Min(0) int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(organizations.get(slug, page));
    }
}
