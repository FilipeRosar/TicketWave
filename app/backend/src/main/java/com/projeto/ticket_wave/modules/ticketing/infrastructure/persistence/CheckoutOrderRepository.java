package com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence;

import com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence.entity.OrderJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;

import java.util.Optional;
import java.util.UUID;

public interface CheckoutOrderRepository extends JpaRepository<OrderJpaEntity, UUID> {
    Optional<OrderJpaEntity> findByBuyerIdAndCheckoutRequestId(UUID buyerId, UUID requestId);
    Optional<OrderJpaEntity> findByIdAndBuyerId(UUID id, UUID buyerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<OrderJpaEntity> lock(UUID id);
}
