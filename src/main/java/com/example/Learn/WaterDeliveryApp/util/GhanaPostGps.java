package com.example.Learn.WaterDeliveryApp.util;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** GhanaPost GPS digital address, e.g. GA-183-8164 or GT-0123-4567. */
public final class GhanaPostGps {

    private static final Pattern PATTERN = Pattern.compile("^([A-Z]{2})-?(\\d{3,4})-?(\\d{4})$");

    private GhanaPostGps() {}

    public static Optional<String> normalize(String raw) {
        if (raw == null) return Optional.empty();
        String s = raw.trim().toUpperCase().replaceAll("\\s+", "");
        Matcher m = PATTERN.matcher(s);
        if (!m.matches()) return Optional.empty();
        return Optional.of(m.group(1) + "-" + m.group(2) + "-" + m.group(3));
    }

    public static boolean isValid(String raw) {
        return normalize(raw).isPresent();
    }
}
