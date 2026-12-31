package com.example.Learn.WaterDeliveryApp.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = "orders")
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Registered customer; null for guest checkout. */
    @ManyToOne
    private Users consumer;

    @ManyToOne
    private Supplier supplier;

    private LocalDateTime orderDate;

    /** Full printable address (v1 field, still filled for every order). */
    @Column(length = 1000)
    private String deliveryAddress;

    // ---- v1 single-line order fields (kept for legacy orders; filled as summary for new ones) ----
    private String waterType;
    private Long quantity;
    private Double pricePerLitre;
    private Double totalPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private OrderStatus orderStatus;

    /** Delivery slot code (Morning / Afternoon / Evening / ASAP). */
    @Column
    private String preferredDeliveryTime;

    @Column
    private boolean isConfirmed;

    // ---- v2 ----
    @Column(unique = true, length = 20)
    private String reference;

    @Column(length = 40)
    private String trackingToken;

    @Column(length = 120)
    private String contactName;

    @Column(length = 20)
    private String contactPhone;

    @Column(length = 160)
    private String contactEmail;

    private Boolean guest;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "zone_id")
    private DeliveryZone zone;

    @Column(length = 300)
    private String landmark;

    @Column(length = 300)
    private String addressDetails;

    @Column(length = 20)
    private String ghanaPostGps;

    private Double latitude;
    private Double longitude;

    private LocalDate deliveryDate;

    @Column(precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Column(precision = 12, scale = 2)
    private BigDecimal deliveryFee;

    @Column(precision = 12, scale = 2)
    private BigDecimal discount;

    @Column(precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Column(length = 24)
    private PaymentStatus paymentStatus;

    @Column(length = 80)
    private String paymentReference;

    private LocalDateTime paidAt;

    private Integer paymentAttempts;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "driver_id")
    private Users driver;

    @Column(length = 500)
    private String customerNote;

    @Column(length = 300)
    private String cancelReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subscription_id")
    private Subscription subscription;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_order_id")
    private GroupOrder groupOrder;

    private LocalDateTime updatedAt;
    private LocalDateTime deliveredAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    @OrderBy("createdAt asc, id asc")
    private List<OrderEvent> events = new ArrayList<>();

    public void addItem(OrderItem item) {
        item.setOrder(this);
        items.add(item);
    }

    public void addEvent(OrderEvent event) {
        event.setOrder(this);
        events.add(event);
    }

    /** Canonical total; falls back to the v1 double for legacy orders. */
    public BigDecimal getGrandTotal() {
        if (totalAmount != null) return totalAmount;
        return totalPrice == null ? BigDecimal.ZERO : BigDecimal.valueOf(totalPrice).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    public boolean isLegacy() { return items == null || items.isEmpty(); }

    public PaymentMethod getPaymentMethodOrDefault() {
        return paymentMethod == null ? PaymentMethod.CASH_ON_DELIVERY : paymentMethod;
    }

    public boolean isGuestOrder() { return Boolean.TRUE.equals(guest) || consumer == null; }

    public String getCustomerName() {
        if (contactName != null && !contactName.isBlank()) return contactName;
        return consumer != null ? consumer.getFullName() : "Customer";
    }

    public String getCustomerPhone() {
        if (contactPhone != null && !contactPhone.isBlank()) return contactPhone;
        return consumer != null ? consumer.getContact() : null;
    }

    public boolean isActive() { return orderStatus != null && !orderStatus.isTerminal(); }

    public boolean isCancellableByCustomer() {
        return orderStatus == OrderStatus.PENDING || orderStatus == OrderStatus.CONFIRMED;
    }

    public boolean isPaid() { return paymentStatus == PaymentStatus.PAID; }

    public boolean isAwaitingMobileMoney() {
        return getPaymentMethodOrDefault() == PaymentMethod.MOBILE_MONEY
                && paymentStatus != PaymentStatus.PAID
                && paymentStatus != PaymentStatus.REFUND_DUE
                && paymentStatus != PaymentStatus.REFUNDED
                && orderStatus != OrderStatus.CANCELLED;
    }

    public String getSlotLabel() { return DeliverySlot.labelFor(preferredDeliveryTime); }

    public String getItemsSummary() {
        if (isLegacy()) {
            return (quantity == null ? "" : quantity + " L ") + (waterType == null ? "water" : waterType);
        }
        StringBuilder sb = new StringBuilder();
        for (OrderItem i : items) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(i.getQuantity()).append(" × ").append(i.getProductName());
        }
        return sb.toString();
    }
}
