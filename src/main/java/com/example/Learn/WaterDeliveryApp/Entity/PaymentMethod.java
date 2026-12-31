package com.example.Learn.WaterDeliveryApp.Entity;

public enum PaymentMethod {
    CASH_ON_DELIVERY("Cash on delivery"),
    MOBILE_MONEY("Mobile Money");

    private final String label;

    PaymentMethod(String label) { this.label = label; }

    public String getLabel() { return label; }
}
