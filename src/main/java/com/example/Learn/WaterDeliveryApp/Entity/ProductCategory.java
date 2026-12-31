package com.example.Learn.WaterDeliveryApp.Entity;

/** How water is actually sold in Ghana. */
public enum ProductCategory {
    SACHET_BAG("Sachet water"),
    BOTTLED_PACK("Bottled water"),
    DISPENSER_REFILL("Dispenser refill"),
    DISPENSER_NEW("New dispenser bottle"),
    TANKER("Tanker / polytank fill"),
    OTHER("Other");

    private final String label;

    ProductCategory(String label) { this.label = label; }

    public String getLabel() { return label; }
}
