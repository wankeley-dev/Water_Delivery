package com.example.Learn.WaterDeliveryApp.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Recurring delivery, e.g. "2 dispenser refills every week on Saturday morning". Paid cash on delivery. */
@Entity
@Table(name = "subscriptions")
@Getter
@Setter
@NoArgsConstructor
public class Subscription {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Users customer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private Frequency frequency;

    @Column(nullable = false)
    private LocalDate nextDeliveryDate;

    @Column(nullable = false, length = 20)
    private String timeSlot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "zone_id")
    private DeliveryZone zone;

    @Column(nullable = false, length = 300)
    private String landmark;

    @Column(length = 300)
    private String addressDetails;

    @Column(length = 20)
    private String ghanaPostGps;

    @Column(nullable = false, length = 120)
    private String contactName;

    @Column(nullable = false, length = 20)
    private String contactPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.ACTIVE;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime lastRunAt;
    private Long lastOrderId;

    @Column(length = 300)
    private String lastRunMessage;

    @Version
    private Long version;

    public enum Status { ACTIVE, PAUSED, CANCELLED }

    public enum Frequency {
        WEEKLY("Every week"), EVERY_TWO_WEEKS("Every 2 weeks"), MONTHLY("Every month");

        private final String label;

        Frequency(String label) { this.label = label; }

        public String getLabel() { return label; }

        public LocalDate next(LocalDate from) {
            return switch (this) {
                case WEEKLY -> from.plusWeeks(1);
                case EVERY_TWO_WEEKS -> from.plusWeeks(2);
                case MONTHLY -> from.plusMonths(1);
            };
        }
    }
}
