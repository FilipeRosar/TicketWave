package com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence;

import com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence.entity.TicketBatchJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CheckoutBatchRepository extends JpaRepository<TicketBatchJpaEntity, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from TicketBatch b where b.id = :id")
    Optional<TicketBatchJpaEntity> lock(UUID id);

    @Query("select coalesce(sum(b.quantity),0) from TicketBatch b where b.event.id = :eventId")
    long allocated(UUID eventId);

    @Query("""
            select b from TicketBatch b where b.event.id = :id
            and b.event.published = true and b.event.eventStatus = 'PUBLISHED'
            and b.salesStart <= :now and b.salesEnd > :now order by b.salesEnd, b.id
            """)
    List<TicketBatchJpaEntity> open(UUID id, Instant now);
}
