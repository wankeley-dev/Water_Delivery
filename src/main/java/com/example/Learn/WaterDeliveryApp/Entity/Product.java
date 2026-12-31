package com.example.Learn.WaterDeliveryApp.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Something a supplier sells, e.g. "Sachet water – bag of 30" or "Polytank fill – 1,000 L". */
@Entity
@Table(name = "products")
@Getter
@Setter
@NoArgsConstructor
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ProductCategory category;

    @Column(length = 500)
    private String description;

    /** e.g. "bag of 30 sachets", "pack of 12 × 500ml", "per 1,000 litres". */
    @Column(nullable = false, length = 60)
    private String unitLabel;

    @Column(precision = 10, scale = 2)
    private BigDecimal volumeLitres;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    /** null = stock not tracked (e.g. borehole / tanker supply). */
    private Integer stockQuantity;

    private Integer lowStockThreshold;

    @Column(nullable = false)
    private boolean active = true;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    public boolean isStockTracked() { return stockQuantity != null; }

    public boolean hasStockFor(int quantity) {
        return stockQuantity == null || stockQuantity >= quantity;
    }

    public boolean isOutOfStock() { return stockQuantity != null && stockQuantity <= 0; }

    public boolean isLowStock() {
        return stockQuantity != null && lowStockThreshold != null && stockQuantity <= lowStockThreshold;
    }

    /** Max quantity a customer may put in the cart for one line. */
    public int getMaxOrderQuantity() {
        int cap = category == ProductCategory.TANKER ? 10 : 200;
        return stockQuantity == null ? cap : Math.max(0, Math.min(cap, stockQuantity));
    }
}
