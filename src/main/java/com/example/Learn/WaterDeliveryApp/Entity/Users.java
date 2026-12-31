package com.example.Learn.WaterDeliveryApp.Entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class Users {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String fullName;

    /** Phone number. New accounts store E.164 (+233...); legacy rows may hold local format. */
    @Column(nullable = false)
    private String contact;

    /** Optional since v2 (phone-first sign-up); legacy NOT NULL is relaxed by LegacySchemaUpgrader. */
    @Column(unique = true)
    private String email;

    @Column(nullable = false)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Role role;

    @Column
    private Long preferredSupplierId;

    @Column
    private String preferredDeliveryTime;

    @Column
    private LocalDateTime lastLogin;

    @Column(nullable = false)
    private boolean isVerified = false;

    // ---- v2 (all nullable so they can be added to a populated table) ----
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private AccountType accountType;

    @Column(length = 160)
    private String businessName;

    /** For riders (role DRIVER): the supplier they deliver for. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employer_id")
    private Supplier employer;

    private Boolean enabled;

    private LocalDateTime createdAt;

    public boolean isActive() {
        return enabled == null || enabled;
    }

    public boolean isBusiness() {
        return accountType == AccountType.BUSINESS;
    }

    /** The identifier Spring Security uses as username. */
    public String getLoginId() {
        return email != null && !email.isBlank() ? email : contact;
    }

    public String getFirstName() {
        if (fullName == null) return "";
        String trimmed = fullName.trim();
        int space = trimmed.indexOf(' ');
        return space > 0 ? trimmed.substring(0, space) : trimmed;
    }

    public enum AccountType { PERSONAL, BUSINESS }
}
