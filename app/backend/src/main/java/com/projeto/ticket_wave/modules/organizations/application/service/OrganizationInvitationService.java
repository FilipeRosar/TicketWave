package com.projeto.ticket_wave.modules.organizations.application.service;

import com.projeto.ticket_wave.modules.identity.application.port.CurrentUser;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationAuditAction;
import com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationMemberResponse;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationMemberRole;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationPermission;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationStatus;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.*;
import com.projeto.ticket_wave.modules.organizations.infrastructure.security.OrganizationAccess;
import com.projeto.ticket_wave.shared.exception.ConflictException;
import com.projeto.ticket_wave.shared.exception.ForbiddenException;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizationInvitationService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final CurrentUser currentUser;
    private final OrganizationAuditService audit;
    private final OrganizationAccess access;
    private final OrganizationJpaRepository organizations;
    private final OrganizationInvitationJpaRepository invitations;
    private final OrganizationMemberJpaRepository members;

    @Value("${app.organizations.invitation-frontend-url}")
    private String frontendUrl;

    @Transactional
    @PreAuthorize("@organizationAccess.allowed(#organizationId, 'MANAGE_MEMBERS')")
    public InvitationLink issue(UUID organizationId, IssueRequest request) {
        lock(organizationId);
        UUID issuer = currentUser.getCurrentUser().getId();
        access.require(organizationId, issuer, OrganizationPermission.MANAGE_MEMBERS);
        String email = normalizeEmail(request.email());
        if (members.hasActiveMemberWithEmail(organizationId, email)) {
            throw new ConflictException("Já existe um vínculo ativo para este e-mail.");
        }
        Instant now = Instant.now();
        invitations.findByOrganizationIdAndEmailAndAcceptedAtIsNullAndRevokedAtIsNull(organizationId, email)
                .ifPresent(previous -> {
                    previous.revoke(now);
                    invitations.flush();
                });
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiration = now.plus(Duration.ofHours(48));
        var invitation = invitations.save(new OrganizationInvitationJpaEntity(organizationId, issuer, email,
                request.role(), digest(token), expiration));
        String link = UriComponentsBuilder.fromUriString(frontendUrl).pathSegment("convite").fragment(token)
                .build().toUriString();
        audit.recordChange(organizationId, OrganizationAuditAction.MEMBER_INVITED, invitation.getId(), null, request.role());
        return new InvitationLink(link, expiration);
    }

    @Transactional
    public OrganizationMemberResponse accept(AcceptRequest request) {
        String hash = digest(request.token());
        UUID organizationId = invitations.findOrganizationByTokenHash(hash).orElseThrow(this::invalid);
        lock(organizationId);
        var invitation = invitations.findByTokenHash(hash).filter(item -> item.isOpen(Instant.now()))
                .orElseThrow(this::invalid);
        var user = currentUser.getCurrentUser();
        if (!invitation.getEmail().equals(normalizeEmail(user.getEmail()))) {
            throw new ForbiddenException("Entre com a conta correspondente ao e-mail do convite.");
        }
        if (!access.allowed(organizationId, invitation.getIssuerId(), OrganizationPermission.MANAGE_MEMBERS)) {
            throw invalid();
        }
        var membership = members.findByOrganizationIdAndUserId(organizationId, user.getId())
                .orElseGet(() -> new OrganizationMemberJpaEntity(organizationId, user.getId(), invitation.getRole()));
        if (membership.getId() != null && membership.getStatus() == OrganizationStatus.ACTIVE) {
            throw new ConflictException("Sua conta já possui um vínculo ativo com a organização.");
        }
        var previousRole = membership.getId() == null ? null : membership.getRole();
        membership.activate(invitation.getRole());
        members.save(membership);
        invitation.accept(Instant.now());
        audit.recordChange(organizationId, OrganizationAuditAction.MEMBER_JOINED, membership.getId(),
                previousRole, membership.getRole());
        return new OrganizationMemberResponse(user.getId(), user.getName(), membership.getRole(), membership.getStatus());
    }

    private void lock(UUID id) {
        organizations.findForMembershipChange(id).filter(org -> org.getStatus() == OrganizationStatus.ACTIVE)
                .orElseThrow(this::invalid);
    }

    private ConflictException invalid() {
        return new ConflictException("Convite inválido, expirado, revogado ou já utilizado.");
    }

    private static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 indisponível.", ex);
        }
    }

    public record IssueRequest(@NotBlank @Email @Size(max = 255) String email, @NotNull OrganizationMemberRole role) {}
    public record AcceptRequest(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token) {
        @Override
        public String toString() { return "AcceptRequest"; }
    }
    public record InvitationLink(String url, Instant expiresAt) {}
}
