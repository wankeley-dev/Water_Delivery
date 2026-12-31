package com.example.Learn.WaterDeliveryApp.notifications;

import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Configuration
public class SmsConfig {

    private static final Logger log = LoggerFactory.getLogger(SmsConfig.class);

    @Bean
    public SmsGateway smsGateway(AppProperties props, RestClient.Builder builder) {
        AppProperties.Sms sms = props.sms();
        if ("arkesel".equalsIgnoreCase(sms.provider())) {
            String key = sms.arkesel().apiKey();
            if (key == null || key.isBlank()) {
                log.warn("SMS_PROVIDER=arkesel but ARKESEL_API_KEY is empty: SMS disabled.");
            } else {
                return new ArkeselSmsGateway(builder.clone().baseUrl(sms.arkesel().baseUrl()).build(), key, sms.senderId());
            }
        }
        log.info("No SMS provider configured: notifications are stored in-app only.");
        return new NoopSmsGateway();
    }

    static class NoopSmsGateway implements SmsGateway {
        @Override
        public Result send(String e164Phone, String message) {
            return Result.skipped("No SMS provider configured");
        }

        @Override public boolean isConfigured() { return false; }
        @Override public String name() { return "none"; }
    }

    /** Arkesel SMS API v2: POST /api/v2/sms/send with header api-key. */
    static class ArkeselSmsGateway implements SmsGateway {
        private final RestClient client;
        private final String apiKey;
        private final String senderId;

        ArkeselSmsGateway(RestClient client, String apiKey, String senderId) {
            this.client = client;
            this.apiKey = apiKey;
            this.senderId = senderId.length() > 11 ? senderId.substring(0, 11) : senderId;
        }

        @Override
        public Result send(String e164Phone, String message) {
            String recipient = PhoneNumbers.international(e164Phone);
            if (recipient.isEmpty()) return Result.failed("Invalid phone number");
            try {
                JsonNode body = client.post()
                        .uri("/api/v2/sms/send")
                        .header("api-key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("sender", senderId, "message", message, "recipients", List.of(recipient)))
                        .retrieve()
                        .body(JsonNode.class);
                String status = body == null ? "" : body.path("status").asText("");
                if ("success".equalsIgnoreCase(status)) return Result.ok("Arkesel accepted");
                return Result.failed("Arkesel response: " + (body == null ? "empty" : body.path("message").asText(status)));
            } catch (Exception e) {
                return Result.failed("Arkesel error: " + e.getClass().getSimpleName());
            }
        }

        @Override public boolean isConfigured() { return true; }
        @Override public String name() { return "arkesel"; }
    }
}
