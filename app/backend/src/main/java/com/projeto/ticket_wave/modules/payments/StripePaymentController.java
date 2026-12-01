package com.projeto.ticket_wave.modules.payments;

import com.projeto.ticket_wave.shared.exception.ConflictException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/v1/api")
@RequiredArgsConstructor
public class StripePaymentController {
    private static final Set<String> CHECKOUT_EVENTS = Set.of("checkout.session.completed", "checkout.session.expired",
            "checkout.session.async_payment_succeeded", "checkout.session.async_payment_failed");
    private final StripeGateway stripe;
    private final CheckoutService checkout;
    private final ConnectService connect;
    private final StripeWebhookVerifier verifier;

    @PostMapping("/orders/checkout")
    public ResponseEntity<CheckoutLink> create(@Valid @RequestBody CheckoutService.CheckoutRequest request) {
        stripe.requireConfigured();
        verifier.requireConfigured(false);
        var reservation = checkout.reserve(request);
        var session = stripe.checkout(reservation.id(), reservation.amount(), reservation.method(), reservation.destination());
        var order = checkout.attach(reservation.id(), session.id());
        if (session.url() == null) throw new ConflictException("A sessão já foi concluída ou expirou. Consulte o pedido.");
        return noStore(new CheckoutLink(order.id(), session.url()));
    }

    @GetMapping("/orders/{id}")
    public ResponseEntity<CheckoutService.OrderView> order(@PathVariable UUID id) {
        return noStore(checkout.order(id));
    }

    @PostMapping("/event/{id}/batches")
    public CheckoutService.BatchView createBatch(@PathVariable UUID id, @Valid @RequestBody CheckoutService.BatchRequest request) {
        return checkout.createBatch(id, request);
    }

    @GetMapping("/event/{id}/batches")
    public List<CheckoutService.BatchView> batches(@PathVariable UUID id) {
        return checkout.openBatches(id);
    }

    @PostMapping("/organizations/{id}/receiving/onboarding")
    public ResponseEntity<Map<String, String>> onboarding(@PathVariable UUID id) {
        verifier.requireConfigured(true);
        return noStore(Map.of("url", connect.onboarding(id)));
    }

    @PostMapping("/stripe/webhooks/checkout")
    public ResponseEntity<Void> checkoutWebhook(@RequestHeader(value = "Stripe-Signature", required = false) String signature,
                                                 @RequestBody byte[] payload) {
        var event = verifier.verify(payload, signature, false);
        String type = event.path("type").asText();
        var object = event.path("data").path("object");
        if (CHECKOUT_EVENTS.contains(type) && (event.path("account").isMissingNode() || event.path("account").isNull())
                && "checkout.session".equals(object.path("object").asText())) {
            checkout.handle(type, object);
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/stripe/webhooks/connect")
    public ResponseEntity<Void> connectWebhook(@RequestHeader(value = "Stripe-Signature", required = false) String signature,
                                                @RequestBody byte[] payload) {
        var event = verifier.verify(payload, signature, true);
        String account = event.path("account").asText();
        var object = event.path("data").path("object");
        if ("account.updated".equals(event.path("type").asText())
                && account.startsWith("acct_") && account.equals(object.path("id").asText())) {
            connect.refresh(account);
        }
        return ResponseEntity.noContent().build();
    }

    private <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    public record CheckoutLink(UUID orderId, String url) {}
}
