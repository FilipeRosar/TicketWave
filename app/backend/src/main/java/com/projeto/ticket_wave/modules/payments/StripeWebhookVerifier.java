package com.projeto.ticket_wave.modules.payments;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.projeto.ticket_wave.shared.exception.BusinessException;
import com.projeto.ticket_wave.shared.exception.UnauthorizedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;

@Component
public class StripeWebhookVerifier {
    private final ObjectMapper json;
    private final String checkoutSecret;
    private final String connectSecret;

    public StripeWebhookVerifier(ObjectMapper json,
                                 @Value("${app.stripe.checkout-webhook-secret}") String checkoutSecret,
                                 @Value("${app.stripe.connect-webhook-secret}") String connectSecret) {
        this.json = json;
        this.checkoutSecret = checkoutSecret;
        this.connectSecret = connectSecret;
    }

    public void requireConfigured(boolean connect) {
        if (secret(connect).isBlank()) throw new BusinessException("Configure o segredo do webhook Stripe sandbox.");
    }

    public JsonNode verify(byte[] payload, String header, boolean connect) {
        String secret = secret(connect);
        if (secret.isBlank() || header == null || header.length() > 2048) throw invalid();
        String timestamp = null;
        var signatures = new ArrayList<String>();
        for (String part : header.split(",")) {
            if (part.startsWith("t=")) timestamp = part.substring(2);
            else if (part.startsWith("v1=")) signatures.add(part.substring(3));
        }
        if (timestamp == null || !timestamp.matches("[0-9]{1,12}")) throw invalid();
        long seconds = Long.parseLong(timestamp);
        if (Math.abs(Instant.now().getEpochSecond() - seconds) > 300) throw invalid();
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
            byte[] digest = mac.doFinal(payload);
            if (signatures.stream().noneMatch(signature -> signature.matches("[a-fA-F0-9]{64}")
                    && MessageDigest.isEqual(digest, HexFormat.of().parseHex(signature)))) throw invalid();
            JsonNode event = json.readTree(payload);
            if (event == null || !event.path("livemode").isBoolean() || event.path("livemode").asBoolean()) throw invalid();
            return event;
        } catch (GeneralSecurityException | IOException ex) {
            throw invalid();
        }
    }

    private String secret(boolean connect) {
        return connect ? connectSecret : checkoutSecret;
    }

    private UnauthorizedException invalid() {
        return new UnauthorizedException("Assinatura do webhook Stripe inválida.");
    }
}
