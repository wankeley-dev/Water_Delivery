package com.example.Learn.WaterDeliveryApp.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;

@Configuration
public class CoreConfig {

    public static final ZoneId ACCRA = ZoneId.of("Africa/Accra");

    @Bean
    public Clock clock() {
        return Clock.system(ACCRA);
    }

    /** Shared HTTP client for Paystack / SMS calls with sane timeouts. */
    @Bean
    public RestClient.Builder externalRestClientBuilder() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        org.springframework.http.client.JdkClientHttpRequestFactory factory =
                new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(20));
        return RestClient.builder().requestFactory(factory);
    }
}
