package com.projeto.ticket_wave.modules.organizations.adapters.rest;

import com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationMemberResponse;
import com.projeto.ticket_wave.modules.organizations.application.service.OrganizationInvitationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1/api/organizations")
@RequiredArgsConstructor
public class OrganizationInvitationController {
    private final OrganizationInvitationService invitations;

    @PostMapping("/{id}/invitations")
    public ResponseEntity<OrganizationInvitationService.InvitationLink> issue(@PathVariable UUID id, @Valid @RequestBody OrganizationInvitationService.IssueRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(invitations.issue(id, request));
    }

    @PostMapping("/invitations/accept")
    public ResponseEntity<OrganizationMemberResponse> accept(@Valid @RequestBody OrganizationInvitationService.AcceptRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(invitations.accept(request));
    }
}
