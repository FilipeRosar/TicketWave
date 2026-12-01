package com.projeto.ticket_wave.modules.organizations.infrastructure.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

import java.util.UUID;

public interface OrganizationAuditRepository extends Repository<OrganizationAuditEntry, UUID> {
    Page<OrganizationAuditEntry> findByOrganizationIdOrderByOccurredAtDescIdDesc(UUID organizationId, Pageable pageable);
}
