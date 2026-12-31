package com.example.Learn.WaterDeliveryApp.Entity;

/**
 * Order lifecycle. Values PENDING, CONFIRMED, DELIVERED, CANCELLED existed before v2 and are
 * stored as strings, so existing rows remain valid.
 */
public enum OrderStatus {
    PENDING("Waiting for supplier", 1),
    CONFIRMED("Confirmed", 2),
    OUT_FOR_DELIVERY("On the way", 3),
    DELIVERED("Delivered", 4),
    CANCELLED("Cancelled", 0);

    private final String label;
    private final int step;

    OrderStatus(String label, int step) {
        this.label = label;
        this.step = step;
    }

    public String getLabel() { return label; }
    public int getStep() { return step; }
    public boolean isTerminal() { return this == DELIVERED || this == CANCELLED; }
    public String getCss() { return name().toLowerCase().replace('_', '-'); }
}
