package com.example.Learn.WaterDeliveryApp.payments;

import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** Thin client for Paystack's REST API (https://paystack.com/docs/api/). */
@Component
public class PaystackClient {

    public record InitResult(String authorizationUrl, String reference) {}

    public record VerifyResult(String status, long amountPesewas, String currency, String channel, String gatewayResponse) {
        public boolean isSuccess() { return "success".equalsIgnoreCase(status); }
        public boolean isPending() { return "ongoing".equalsIgnoreCase(status) || "pending".equalsIgnoreCase(status) || "processing".equalsIgnoreCase(status); }
    }

    public static class PaystackException extends RuntimeException {
        public PaystackException(String message, Throwable cause) { super(message, cause); }
    }

    private final AppProperties.Paystack config;
    private final RestClient client;

    public PaystackClient(AppProperties props, RestClient.Builder builder) {
        this.config = props.payments().paystack();
        this.client = builder.clone()
                .baseUrl(config.baseUrl())
                .defaultHeader("Authorization", "Bearer " + (config.secretKey() == null ? "" : config.secretKey()))
                .build();
    }

    public boolean isEnabled() {
        return config.enabled();
    }

    public InitResult initialize(String email, long amountPesewas, String reference, String callbackUrl, String orderReference) {
        try {
            JsonNode body = client.post()
                    .uri("/transaction/initialize")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "email", email,
                            "amount", amountPesewas,
                            "currency", "GHS",
                            "reference", reference,
                            "callback_url", callbackUrl,
                            "channels", List.of("mobile_money", "card"),
                            "metadata", Map.of("order_reference", orderReference)))
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.path("status").asBoolean(false)) {
                throw new PaystackException("Paystack rejected initialisation: " + (body == null ? "empty" : body.path("message").asText()), null);
            }
            JsonNode data = body.path("data");
            return new InitResult(data.path("authorization_url").asText(), data.path("reference").asText(reference));
        } catch (RestClientException e) {
            throw new PaystackException("Could not reach Paystack", e);
        }
    }

    public VerifyResult verify(String reference) {
        try {
            JsonNode body = client.get()
                    .uri("/transaction/verify/{reference}", reference)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.path("status").asBoolean(false)) {
                throw new PaystackException("Paystack verification failed: " + (body == null ? "empty" : body.path("message").asText()), null);
            }
            JsonNode data = body.path("data");
            return new VerifyResult(data.path("status").asText(), data.path("amount").asLong(),
                    data.path("currency").asText(), data.path("channel").asText(), data.path("gateway_response").asText());
        } catch (RestClientException e) {
            throw new PaystackException("Could not reach Paystack", e);
        }
    }

    /** Webhook authenticity: HMAC-SHA512 of the raw body with the secret key, hex encoded. */
    public boolean isValidSignature(byte[] rawBody, String signatureHeader) {
        if (!isEnabled() || signatureHeader == null || rawBody == null) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(config.secretKey().getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            String expected = HexFormat.of().formatHex(mac.doFinal(rawBody));
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                    signatureHeader.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) {
            return false;
        }
    }
}
