package com.example.Learn.WaterDeliveryApp.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Supplier {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne
    @JoinColumn(name = "users_id", nullable = false, unique = true)
    private Users users;

    private String name;
    private String location;
    private String contactDetails;
    /** v1 price per litre. Kept for legacy orders; v2 prices live on {@link Product}. */
    private double pricing;

    private String imagePath;

    @Column(length = 2000)
    private String description;

    @OneToMany(mappedBy = "supplier")
    private List<Review> reviews;

    @Transient
    private double averageRating;

    @Transient
    private long reviewCount;

    @Transient
    private Review latestReview;

    private boolean isAvailable;
    private double deliveryRadiusKm;
    private String promotionCode;
    private double promotionDiscount;
    private LocalDateTime promotionExpiry;

    // ---- v2 ----
    /** Admin approval. null = supplier existed before approvals were introduced (treated as approved). */
    private Boolean verified;

    private LocalDateTime createdAt;

    @ManyToMany
    @JoinTable(name = "supplier_zones",
            joinColumns = @JoinColumn(name = "supplier_id"),
            inverseJoinColumns = @JoinColumn(name = "zone_id"))
    private Set<DeliveryZone> zones = new HashSet<>();

    public boolean isAvailable() { return isAvailable; }

    public void setIsAvailable(boolean available) { this.isAvailable = available; }

    public boolean isApproved() { return verified == null || verified; }

    public boolean hasActivePromotion(LocalDateTime now) {
        return promotionCode != null && !promotionCode.isBlank() && promotionDiscount > 0
                && promotionExpiry != null && promotionExpiry.isAfter(now);
    }

    /** Suppliers that have not chosen zones are treated as serving every area (v1 behaviour). */
    public boolean servesZone(DeliveryZone zone) {
        if (zone == null || zones == null || zones.isEmpty()) return true;
        return zones.stream().anyMatch(z -> z.getId().equals(zone.getId()));
    }

    public long getRoundedRating() { return Math.round(averageRating); }
}
