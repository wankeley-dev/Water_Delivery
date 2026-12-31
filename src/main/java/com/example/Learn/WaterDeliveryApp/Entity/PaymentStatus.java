package com.example.Learn.WaterDeliveryApp.Entity;

public enum PaymentStatus {
    UNPAID("Not paid yet"),
    PENDING("Payment in progress"),
    PAID("Paid"),
    FAILED("Payment failed"),
    REFUND_DUE("Refund due"),
    REFUNDED("Refunded");

    private final String label;

    PaymentStatus(String label) { this.label = label; }

    public String getLabel() { return label; }
    public String getCss() { return name().toLowerCase().replace('_', '-'); }
}
