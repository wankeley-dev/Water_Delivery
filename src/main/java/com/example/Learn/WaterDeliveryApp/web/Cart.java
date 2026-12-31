package com.example.Learn.WaterDeliveryApp.web;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Session-scoped shopping cart. Stores only supplierId and productId -> quantity; prices are
 * always read fresh from the database on display and checkout.
 */
public class Cart implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    public static final String SESSION_KEY = "AQUAFLOW_CART";

    private Long supplierId;
    private final Map<Long, Integer> items = new LinkedHashMap<>();

    public Long getSupplierId() { return supplierId; }

    public Map<Long, Integer> getItems() { return Collections.unmodifiableMap(items); }

    public boolean isEmpty() { return items.isEmpty(); }

    public int getTotalCount() {
        return items.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Adds quantity; if the item belongs to a different supplier, clears the cart first (one supplier per delivery). */
    public boolean add(Long newSupplierId, Long productId, int qty, int maxQty) {
        boolean switched = false;
        if (supplierId != null && !supplierId.equals(newSupplierId) && !items.isEmpty()) {
            items.clear();
            switched = true;
        }
        supplierId = newSupplierId;
        int current = items.getOrDefault(productId, 0);
        int next = Math.min(maxQty, current + Math.max(1, qty));
        if (next > 0) items.put(productId, next);
        return switched;
    }

    public void setQuantity(Long productId, int qty, int maxQty) {
        if (qty <= 0) {
            items.remove(productId);
            if (items.isEmpty()) supplierId = null;
        } else {
            items.put(productId, Math.min(maxQty, qty));
        }
    }

    public void clear() {
        items.clear();
        supplierId = null;
    }
}
