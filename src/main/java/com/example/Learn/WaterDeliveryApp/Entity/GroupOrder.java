package com.example.Learn.WaterDeliveryApp.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Community / compound order: neighbours add what they need through a shared link, the organiser
 * submits one delivery to one landmark and the delivery fee is split between households.
 */
@Entity
@Table(name = "group_orders")
@Getter
@Setter
@NoArgsConstructor
public class GroupOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 12)
    private String code;

    @Column(nullable = false, length = 100)
    private String title;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organizer_id", nullable = false)
    private Users organizer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "zone_id")
    private DeliveryZone zone;

    @Column(nullable = false, length = 300)
    private String landmark;

    @Column(length = 300)
    private String addressDetails;

    @Column(length = 20)
    private String ghanaPostGps;

    @Column(nullable = false)
    private LocalDate deliveryDate;

    @Column(nullable = false, length = 20)
    private String timeSlot;

    @Column(nullable = false)
    private LocalDateTime closesAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.OPEN;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private Order order;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "groupOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt asc, id asc")
    private List<GroupOrderEntry> entries = new ArrayList<>();

    public enum Status { OPEN, SUBMITTED, CANCELLED }

    public boolean isJoinable(LocalDateTime now) {
        return status == Status.OPEN && closesAt.isAfter(now);
    }

    public long getHouseholdCount() {
        return entries.stream().map(GroupOrderEntry::getParticipantPhone).distinct().count();
    }
}
