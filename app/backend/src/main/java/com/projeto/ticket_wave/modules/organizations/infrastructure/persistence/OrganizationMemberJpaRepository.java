package com.projeto.ticket_wave.modules.organizations.infrastructure.persistence;

import com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationMemberResponse;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationMemberRole;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface OrganizationMemberJpaRepository extends JpaRepository<OrganizationMemberJpaEntity, UUID> {
    @Query("""
            select new com.projeto.ticket_wave.modules.organizations.application.dto.OrganizationMemberResponse(
                m.userId, u.name, m.role, m.status)
            from OrganizationMemberJpaEntity m, User u where m.organizationId = :organizationId and m.userId = u.id
            order by m.createdDate, m.id
            """)
    List<OrganizationMemberResponse> listMembers(UUID organizationId);

    Optional<OrganizationMemberJpaEntity> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    @Query("""
            select count(m) > 0 from OrganizationMemberJpaEntity m, User u
            where m.organizationId = :organizationId and m.userId = u.id
              and lower(u.email) = :email and m.status = 'ACTIVE'
            """)
    boolean hasActiveMemberWithEmail(UUID organizationId, String email);

    long countByOrganizationIdAndRoleAndStatus(UUID organizationId, OrganizationMemberRole role, OrganizationStatus status);

    boolean existsByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    boolean existsByOrganizationIdAndUserIdAndRoleInAndStatus(
            UUID organizationId, UUID userId, Set<OrganizationMemberRole> roles, OrganizationStatus status);

    boolean existsByOrganizationIdAndUserIdAndRoleAndStatus(
            UUID organizationId, UUID userId, OrganizationMemberRole role, OrganizationStatus status);
}
