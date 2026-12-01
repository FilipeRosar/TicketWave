package com.projeto.ticket_wave.modules.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.projeto.ticket_wave.shared.exception.BusinessException;
import com.projeto.ticket_wave.shared.exception.StorageException;
import com.projeto.ticket_wave.modules.ticketing.domain.enums.PaymentMethod;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.UUID;

@Component
public class StripeGateway {
    private final RestClient client;
    private final String key;
    private final String frontend;

    public StripeGateway(@Value("${app.stripe.secret-key}") String key,
                         @Value("${app.stripe.frontend-url}") String frontend) {
        if (!key.isBlank() && !key.startsWith("sk_test_") && !key.startsWith("rk_test_")) {
            throw new IllegalArgumentException("Use uma chave Stripe de sandbox.");
        }
        this.key = key;
        this.frontend = frontend.replaceAll("/+$", "");
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(10000);
        client = RestClient.builder().baseUrl("https://api.stripe.com/v1").requestFactory(factory)
                .defaultHeader("Stripe-Version", "2026-11-18.endive").build();
    }

    public void requireConfigured() {
        if (key.isBlank()) throw new BusinessException("O Stripe sandbox ainda não foi configurado.");
    }

    public Session checkout(UUID order, long total, PaymentMethod method, String destination) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("mode", "payment");
        form.add("adaptive_pricing[enabled]", "false");
        form.add("success_url", frontend + "/conta?pedido=" + order);
        form.add("cancel_url", frontend + "/conta?pedido=" + order);
        form.add("metadata[order_id]", order.toString());
        form.add("payment_method_types[0]", method == PaymentMethod.PIX ? "pix" : "card");
        form.add("line_items[0][price_data][currency]", "brl");
        form.add("line_items[0][price_data][unit_amount]", Long.toString(total));
        form.add("line_items[0][price_data][product_data][name]", "Ingressos TicketWave");
        form.add("line_items[0][quantity]", "1");
        form.add("payment_intent_data[transfer_data][destination]", destination);
        JsonNode response = post("/checkout/sessions", form, "checkout:" + order);
        return new Session(response.path("id").asText(), response.path("url").asText(null));
    }

    public String createAccount(UUID organizationId) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("type", "express");
        form.add("country", "BR");
        form.add("capabilities[transfers][requested]", "true");
        return post("/accounts", form, "organization:" + organizationId).path("id").asText();
    }

    public String onboarding(String account) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("account", account);
        form.add("type", "account_onboarding");
        form.add("return_url", frontend + "/organizador");
        form.add("refresh_url", frontend + "/organizador");
        return post("/account_links", form, UUID.randomUUID().toString()).path("url").asText();
    }

    public boolean receivingEnabled(String account) {
        requireConfigured();
        try {
            var result = client.get().uri("/accounts/{account}", account).headers(h -> h.setBearerAuth(key))
                    .retrieve().body(JsonNode.class);
            return result.path("payouts_enabled").asBoolean()
                    && "active".equals(result.path("capabilities").path("transfers").asText());
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private JsonNode post(String path, LinkedMultiValueMap<String, String> form, String requestId) {
        requireConfigured();
        try {
            return client.post().uri(path).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .headers(h -> h.setBearerAuth(key)).header("Idempotency-Key", requestId)
                    .body(form).retrieve().body(JsonNode.class);
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private StorageException unavailable() {
        return new StorageException("A operação no Stripe não pôde ser confirmada.");
    }

    public record Session(String id, String url) {}
}
