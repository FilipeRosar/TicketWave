package com.projeto.ticket_wave.modules.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.projeto.ticket_wave.modules.events.domain.enums.EventStatus;
import com.projeto.ticket_wave.modules.events.infrastructure.persistence.entity.EventJpaEntity;
import com.projeto.ticket_wave.modules.identity.application.port.CurrentUser;
import com.projeto.ticket_wave.modules.identity.infrastructure.persistence.UserJpaRepository;
import com.projeto.ticket_wave.modules.organizations.domain.*;
import com.projeto.ticket_wave.modules.organizations.infrastructure.persistence.OrganizationJpaRepository;
import com.projeto.ticket_wave.modules.organizations.infrastructure.security.OrganizationAccess;
import com.projeto.ticket_wave.modules.ticketing.domain.enums.*;
import com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence.*;
import com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence.entity.*;
import com.projeto.ticket_wave.shared.exception.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CheckoutService {
    private final CurrentUser currentUser;
    private final UserJpaRepository users;
    private final OrganizationJpaRepository organizations;
    private final OrganizationAccess access;
    private final CheckoutOrderRepository orders;
    private final CheckoutBatchRepository batches;
    private final CheckoutItemRepository items;
    private final EntityManager em;

    @Transactional
    public Reservation reserve(CheckoutRequest request) {
        var buyer = users.findForSessionUpdate(currentUser.getCurrentUser().getId())
                .orElseThrow(() -> new ForbiddenException("Comprador indisponível."));
        var existing = orders.findByBuyerIdAndCheckoutRequestId(buyer.getId(), request.requestId());
        if (existing.isPresent()) {
            var order = existing.get();
            var item = items.findByOrderId(order.getId()).orElseThrow();
            if (!item.getBatch().getId().equals(request.batchId()) || item.getQuantity() != request.quantity()
                    || order.getPaymentMethod() != request.paymentMethod()) {
                throw new ConflictException("Identificador de checkout já usado com outros dados.");
            }
            if (order.getStatus() != OrderStatus.PENDING
                    || order.getCreatedDate().plus(Duration.ofHours(23)).isBefore(Instant.now())) {
                throw new ConflictException("Este checkout não aceita novas tentativas. Consulte o pedido.");
            }
            return reservation(order);
        }
        var batch = batches.lock(request.batchId()).orElseThrow(() -> new NotFoundException("Lote não encontrado."));
        var event = em.find(EventJpaEntity.class, batch.getEvent().getId(), LockModeType.PESSIMISTIC_WRITE);
        Instant now = Instant.now();
        if (!Boolean.TRUE.equals(event.getPublished()) || event.getEventStatus() != EventStatus.PUBLISHED
                || now.isBefore(batch.getSalesStart()) || !now.isBefore(batch.getSalesEnd())) {
            throw new ConflictException("Lote indisponível para compra.");
        }
        var organization = organizations.findForFinancialCheck(event.getOrganizationId())
                .filter(o -> o.getStatus() == OrganizationStatus.ACTIVE && o.getVerificationStatus() == VerificationStatus.APPROVED
                        && o.getFinancialStatus() == OrganizationFinancialStatus.APPROVED && o.getStripeAccountId() != null)
                .orElseThrow(() -> new ConflictException("A organização ainda não está habilitada para recebimentos."));
        if (items.reserved(batch.getId()) + request.quantity() > batch.getQuantity()
                || items.reservedForEvent(event.getId()) + request.quantity() > event.getCapacity()) {
            throw new ConflictException("Quantidade indisponível no lote.");
        }
        BigDecimal total = batch.getPrice().multiply(BigDecimal.valueOf(request.quantity()));
        if (total.compareTo(new BigDecimal("0.50")) < 0) throw new BusinessException("O total mínimo é R$ 0,50.");

        var order = new OrderJpaEntity();
        order.setBuyer(buyer);
        order.setTotal(total);
        order.setStatus(OrderStatus.PENDING);
        order.setPaymentMethod(request.paymentMethod());
        order.setCheckoutRequestId(request.requestId());
        order.setStripeDestination(organization.getStripeAccountId());
        orders.save(order);

        var item = new OrderItemJpaEntity();
        item.setOrder(order);
        item.setBatch(batch);
        item.setQuantity(request.quantity());
        item.setUnitPrice(batch.getPrice());
        items.save(item);
        return reservation(order);
    }

    @Transactional
    public OrderView attach(UUID orderId, String sessionId) {
        var order = orders.lock(orderId).orElseThrow();
        bindSession(order, sessionId);
        return view(order);
    }

    @Transactional(readOnly = true)
    public OrderView order(UUID id) {
        return orders.findByIdAndBuyerId(id, currentUser.getCurrentUser().getId()).map(this::view)
                .orElseThrow(() -> new NotFoundException("Pedido não encontrado."));
    }

    @Transactional
    public void handle(String type, JsonNode session) {
        String reference = session.path("metadata").path("order_id").asText();
        if (reference.isBlank()) return;
        UUID id;
        try {
            id = UUID.fromString(reference);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("Identificador de pedido inválido.");
        }
        var order = orders.lock(id).orElseThrow(() -> new NotFoundException("Pedido não encontrado."));
        if (order.getCheckoutRequestId() == null || !"payment".equals(session.path("mode").asText())
                || !"brl".equals(session.path("currency").asText())
                || session.path("amount_total").asLong(-1) != minorUnits(order.getTotal())) {
            throw new ConflictException("Sessão de pagamento incompatível com o pedido.");
        }
        bindSession(order, session.path("id").asText());
        if (order.getStatus() != OrderStatus.PENDING) return;
        if ("paid".equals(session.path("payment_status").asText())
                && ("checkout.session.completed".equals(type) || "checkout.session.async_payment_succeeded".equals(type))) {
            fulfill(order);
        } else if ("unpaid".equals(session.path("payment_status").asText())) {
            if ("checkout.session.expired".equals(type)) order.setStatus(OrderStatus.EXPIRED);
            if ("checkout.session.async_payment_failed".equals(type)) order.setStatus(OrderStatus.CANCELED);
        }
    }

    @Transactional
    public BatchView createBatch(UUID eventId, BatchRequest request) {
        var event = em.find(EventJpaEntity.class, eventId, LockModeType.PESSIMISTIC_WRITE);
        if (event == null) throw new NotFoundException("Evento não encontrado.");
        access.require(event.getOrganizationId(), currentUser.getCurrentUser().getId(), OrganizationPermission.MANAGE_EVENTS);
        if (event.getEventStatus() != EventStatus.DRAFT && event.getEventStatus() != EventStatus.PUBLISHED) {
            throw new ConflictException("O evento não aceita novos lotes.");
        }
        if (event.getEventStatus() == EventStatus.PUBLISHED) {
            organizations.findForFinancialCheck(event.getOrganizationId())
                    .filter(o -> o.getFinancialStatus() == OrganizationFinancialStatus.APPROVED && o.getStripeAccountId() != null)
                    .orElseThrow(() -> new ConflictException("Lotes pagos exigem uma organização habilitada."));
        }
        if (!request.salesEnd().isAfter(request.salesStart()) || !request.salesEnd().isAfter(Instant.now())) {
            throw new BusinessException("Informe um intervalo de vendas válido.");
        }
        if (batches.allocated(eventId) + request.quantity() > event.getCapacity()) {
            throw new ConflictException("Os lotes excedem a capacidade do evento.");
        }
        var batch = new TicketBatchJpaEntity();
        batch.setEvent(event);
        batch.setName(request.name().strip());
        batch.setPrice(request.price());
        batch.setQuantity(request.quantity());
        batch.setSalesStart(request.salesStart());
        batch.setSalesEnd(request.salesEnd());
        return batchView(batches.save(batch));
    }

    @Transactional(readOnly = true)
    public List<BatchView> openBatches(UUID eventId) {
        return batches.open(eventId, Instant.now()).stream().map(this::batchView).toList();
    }

    private void bindSession(OrderJpaEntity order, String sessionId) {
        if (!sessionId.startsWith("cs_test_") || (order.getStripeSessionId() != null && !order.getStripeSessionId().equals(sessionId))) {
            throw new ConflictException("Sessão de checkout incompatível com o pedido.");
        }
        order.setStripeSessionId(sessionId);
    }

    private void fulfill(OrderJpaEntity order) {
        var item = items.findByOrderId(order.getId()).orElseThrow();
        var event = em.find(EventJpaEntity.class, item.getBatch().getEvent().getId(), LockModeType.PESSIMISTIC_WRITE);
        for (int i = 0; i < item.getQuantity(); i++) {
            var ticket = new TicketJpaEntity();
            ticket.setOrder(order);
            ticket.setBatch(item.getBatch());
            ticket.setHolder(order.getBuyer());
            ticket.setQrCode(UUID.randomUUID().toString());
            ticket.setStatus(TicketStatus.ISSUED);
            em.persist(ticket);
        }
        event.setTotalTicketsSold(event.getTotalTicketsSold() + item.getQuantity());
        event.setAvailableTickets(Math.max(0, event.getAvailableTickets() - item.getQuantity()));
        order.setStatus(OrderStatus.PAID);
    }

    private Reservation reservation(OrderJpaEntity order) {
        return new Reservation(order.getId(), minorUnits(order.getTotal()), order.getPaymentMethod(),
                order.getStripeDestination());
    }

    private long minorUnits(BigDecimal amount) {
        return amount.movePointRight(2).longValueExact();
    }

    private OrderView view(OrderJpaEntity order) {
        return new OrderView(order.getId(), order.getTotal(), order.getStatus());
    }

    private BatchView batchView(TicketBatchJpaEntity batch) {
        return new BatchView(batch.getId(), batch.getName(), batch.getPrice());
    }

    public record CheckoutRequest(@NotNull UUID requestId, @NotNull UUID batchId,
                                  @Min(1) @Max(10) int quantity, @NotNull PaymentMethod paymentMethod) {}
    public record BatchRequest(@NotBlank @Size(max = 120) String name, @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal price,
                               @Positive int quantity, @NotNull Instant salesStart, @NotNull Instant salesEnd) {}
    public record Reservation(UUID id, long amount, PaymentMethod method, String destination) {}
    public record OrderView(UUID id, BigDecimal total, OrderStatus status) {}
    public record BatchView(UUID id, String name, BigDecimal price) {}
}
