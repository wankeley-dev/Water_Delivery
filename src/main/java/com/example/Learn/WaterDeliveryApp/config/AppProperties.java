package com.example.Learn.WaterDeliveryApp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @DefaultValue("AquaFlow") String name,
        String publicBaseUrl,
        @DefaultValue("uploads") String uploadsDir,
        @DefaultValue("false") boolean demoData,
        @DefaultValue Suppliers suppliers,
        @DefaultValue Admin admin,
        @DefaultValue Security security,
        @DefaultValue Payments payments,
        @DefaultValue Sms sms) {

    public record Suppliers(@DefaultValue("true") boolean requireApproval) {}

    public record Admin(String email, String password, String phone) {}

    public record Security(String rememberMeKey,
                           @DefaultValue("5") int maxLoginAttempts,
                           @DefaultValue("15") int lockoutMinutes) {}

    public record Payments(@DefaultValue Paystack paystack) {}

    public record Paystack(String secretKey,
                           @DefaultValue("https://api.paystack.co") String baseUrl,
                           String fallbackEmailDomain) {
        public boolean enabled() {
            return secretKey != null && !secretKey.isBlank();
        }
    }

    public record Sms(@DefaultValue("none") String provider,
                      @DefaultValue("AquaFlow") String senderId,
                      @DefaultValue Arkesel arkesel) {}

    public record Arkesel(String apiKey, @DefaultValue("https://sms.arkesel.com") String baseUrl) {}

    public boolean hasPublicBaseUrl() {
        return publicBaseUrl != null && !publicBaseUrl.isBlank();
    }

    public String baseUrl() {
        if (!hasPublicBaseUrl()) return "";
        return publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
    }
}
