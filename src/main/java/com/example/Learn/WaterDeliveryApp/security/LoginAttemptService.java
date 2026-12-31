package com.example.Learn.WaterDeliveryApp.security;

import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brute-force protection: after N failed sign-ins for the same account identifier it is locked
 * for a few minutes. In-memory (per instance) which is adequate for a single-node deployment.
 */
@Service
public class LoginAttemptService {

    private record Attempts(int failures, Instant lockedUntil) {}

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final int maxAttempts;
    private final int lockoutMinutes;
    private final Clock clock;

    public LoginAttemptService(AppProperties props, Clock clock) {
        this.maxAttempts = props.security().maxLoginAttempts();
        this.lockoutMinutes = props.security().lockoutMinutes();
        this.clock = clock;
    }

    public static String key(String identifier) {
        if (identifier == null) return "";
        String trimmed = identifier.trim();
        if (!trimmed.contains("@")) {
            var phone = PhoneNumbers.normalize(trimmed);
            if (phone.isPresent()) return phone.get();
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    public boolean isLocked(String identifier) {
        Attempts a = attempts.get(key(identifier));
        return a != null && a.lockedUntil() != null && a.lockedUntil().isAfter(clock.instant());
    }

    public void recordFailure(String identifier) {
        String k = key(identifier);
        if (k.isEmpty()) return;
        attempts.compute(k, (key, current) -> {
            Instant now = clock.instant();
            int failures = (current == null || (current.lockedUntil() != null && !current.lockedUntil().isAfter(now)))
                    ? 1 : current.failures() + 1;
            Instant lockedUntil = failures >= maxAttempts ? now.plus(lockoutMinutes, ChronoUnit.MINUTES) : null;
            return new Attempts(failures, lockedUntil);
        });
    }

    public void recordSuccess(String identifier) {
        attempts.remove(key(identifier));
    }
}
