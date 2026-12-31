package com.example.Learn.WaterDeliveryApp.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Audit trail of what actually happened to an order. Drives the customer tracking timeline. */
@Entity
@Table(name = "order_events")
@Getter
@Setter
@NoArgsConstructor
public class OrderEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    /** Status after the event; null for non-status events (payments, notes). */
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private OrderStatus status;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(length = 120)
    private String actor;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public OrderEvent(OrderStatus status, String message, String actor, LocalDateTime createdAt) {
        this.status = status;
        this.message = message;
        this.actor = actor;
        this.createdAt = createdAt;
    }
}
