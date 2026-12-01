package com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence;

import com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence.entity.OrderItemJpaEntity;
import org.springframework.data.jpa.repository.*;

import java.util.Optional;
import java.util.UUID;

public interface CheckoutItemRepository extends JpaRepository<OrderItemJpaEntity, UUID> {
    Optional<OrderItemJpaEntity> findByOrderId(UUID orderId);

    @Query("""
            select coalesce(sum(i.quantity),0) from OrderItem i
            where i.batch.id = :batchId and i.order.status in ('PAID', 'PENDING')
            """)
    long reserved(UUID batchId);

    @Query("""
            select coalesce(sum(i.quantity),0) from OrderItem i
            where i.batch.event.id = :eventId and i.order.status in ('PAID', 'PENDING')
            """)
    long reservedForEvent(UUID eventId);
}
