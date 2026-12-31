package com.example.Learn.WaterDeliveryApp.Entity;

import java.util.Arrays;
import java.util.Optional;

/**
 * Delivery windows. {@link #code} values Morning/Afternoon/Evening match what v1 stored in
 * {@code preferred_delivery_time}, so old orders and user preferences still map.
 */
public enum DeliverySlot {
    ASAP("ASAP", "As soon as possible", 7, 20),
    MORNING("Morning", "Morning (8am – 12pm)", 8, 12),
    AFTERNOON("Afternoon", "Afternoon (12pm – 4pm)", 12, 16),
    EVENING("Evening", "Evening (4pm – 8pm)", 16, 20);

    private final String code;
    private final String label;
    private final int startHour;
    private final int endHour;

    DeliverySlot(String code, String label, int startHour, int endHour) {
        this.code = code;
        this.label = label;
        this.startHour = startHour;
        this.endHour = endHour;
    }

    public String getCode() { return code; }
    public String getLabel() { return label; }
    public int getStartHour() { return startHour; }
    public int getEndHour() { return endHour; }

    public static Optional<DeliverySlot> fromCode(String code) {
        if (code == null) return Optional.empty();
        return Arrays.stream(values()).filter(s -> s.code.equalsIgnoreCase(code.trim())).findFirst();
    }

    public static String labelFor(String code) {
        return fromCode(code).map(DeliverySlot::getLabel).orElse(code == null ? "" : code);
    }
}
