package com.example.Learn.WaterDeliveryApp.Entity;

public enum Role {
    SUPPLIER, CUSTOMER, ADMIN, DRIVER;

    public String label() {
        return switch (this) {
            case SUPPLIER -> "Supplier";
            case CUSTOMER -> "Customer";
            case ADMIN -> "Administrator";
            case DRIVER -> "Delivery rider";
        };
    }
}
