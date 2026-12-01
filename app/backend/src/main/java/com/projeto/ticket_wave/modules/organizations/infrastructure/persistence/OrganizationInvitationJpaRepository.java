package com.projeto.ticket_wave.modules.organizations.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface OrganizationInvitationJpaRepository extends JpaRepository<OrganizationInvitationJpaEntity, UUID> {
    Optional<OrganizationInvitationJpaEntity> findByOrganizationIdAndEmailAndAcceptedAtIsNullAndRevokedAtIsNull(
            UUID organizationId, String email);

    @Query("select i.organizationId from OrganizationInvitationJpaEntity i where i.tokenHash = :hash")
    Optional<UUID> findOrganizationByTokenHash(String hash);

    Optional<OrganizationInvitationJpaEntity> findByTokenHash(String hash);
}
