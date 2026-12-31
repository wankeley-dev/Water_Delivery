package com.example.Learn.WaterDeliveryApp.config;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;

/**
 * Seeds Greater Accra delivery zones on a fresh database, backfills legacy v1 suppliers with a
 * default product so they remain orderable, creates the first admin if ADMIN_EMAIL/ADMIN_PASSWORD
 * are set, and idempotently loads clearly-labelled demo data ONLY when {@code app.demo-data=true}.
 */
@Component
public class BootstrapData {

    private static final Logger log = LoggerFactory.getLogger(BootstrapData.class);

    private final DeliveryZoneRepository zoneRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;
    private final Clock clock;

    public BootstrapData(DeliveryZoneRepository zoneRepository, SupplierRepository supplierRepository,
                         ProductRepository productRepository, UserRepository userRepository,
                         PasswordEncoder passwordEncoder, AppProperties props, Clock clock) {
        this.zoneRepository = zoneRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(2)
    @Transactional
    public void run() {
        seedDefaultZones();
        backfillLegacySuppliers();
        bootstrapAdminFromEnv();
        if (props.demoData()) {
            seedDemoData();
        }
    }

    private void seedDefaultZones() {
        if (zoneRepository.count() > 0) return;
        List<DeliveryZone> defaults = List.of(
                zone("Teshie", "Teshie Nungua Estate, Camp 2, Tsuibleoo, First Junction, Demo", "10.00", 10),
                zone("Nungua", "Nungua Barrier, Addogonno, Buade, Coco Beach, Brigade", "10.00", 20),
                zone("Ashaiman", "Ashaiman Market, Lebanon, Zenu, Middle East, Jericho", "12.00", 30),
                zone("Spintex", "Spintex Road, Baatsona, Manet, Community 18", "12.00", 40),
                zone("Sakumono & Lashibi", "Sakumono Estates, Lashibi, Celebrity, Klagon", "12.00", 50),
                zone("Tema", "Communities 1–12, Community 25, Michel Camp", "15.00", 60),
                zone("La & Osu", "Labadi, Cantonments, Osu, Tse Addo", "15.00", 70),
                zone("Madina & Adenta", "Madina, Adenta, East Legon, Haatso", "15.00", 80)
        );
        zoneRepository.saveAll(defaults);
        log.info("Seeded {} Greater Accra delivery zones.", defaults.size());
    }

    private void backfillLegacySuppliers() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (Supplier s : supplierRepository.findAll()) {
            if (productRepository.countBySupplier(s) == 0 && s.getPricing() > 0) {
                Product p = new Product();
                p.setSupplier(s);
                p.setName("Purified Water");
                p.setCategory(ProductCategory.OTHER);
                p.setUnitLabel("per litre");
                p.setVolumeLitres(BigDecimal.ONE);
                p.setUnitPrice(BigDecimal.valueOf(s.getPricing()).setScale(2, RoundingMode.HALF_UP));
                p.setActive(true);
                p.setCreatedAt(now);
                p.setUpdatedAt(now);
                productRepository.save(p);
                log.info("Created default product for legacy supplier '{}'", s.getName());
            }
        }
    }

    private void bootstrapAdminFromEnv() {
        if (userRepository.existsByRole(Role.ADMIN)) return;
        String email = props.admin().email();
        String password = props.admin().password();
        if (email == null || email.isBlank() || password == null || password.isBlank()) return;
        if (password.length() < 12) {
            log.warn("ADMIN_PASSWORD must be at least 12 characters; initial admin not created.");
            return;
        }
        String phone = PhoneNumbers.normalize(props.admin().phone()).orElse("+233200000001");
        Users admin = new Users();
        admin.setFullName("Platform Administrator");
        admin.setEmail(email.trim().toLowerCase());
        admin.setContact(phone);
        admin.setPassword(passwordEncoder.encode(password));
        admin.setRole(Role.ADMIN);
        admin.setEnabled(true);
        admin.setVerified(true);
        admin.setCreatedAt(LocalDateTime.now(clock));
        userRepository.save(admin);
        log.info("Created initial administrator account for {}", admin.getEmail());
    }

    private void seedDemoData() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<DeliveryZone> zones = zoneRepository.findAllByOrderBySortOrderAscNameAsc();

        // Demo Admin & Customer (idempotent by e-mail)
        ensureUser("Kwame Mensah (Demo Admin)", "0240000001", "admin@aquaflow.local", "Admin123456!", Role.ADMIN, Users.AccountType.PERSONAL, null, now);
        ensureUser("Abena Osei (Demo)", "0244123456", "customer@aquaflow.local", "Customer123!", Role.CUSTOMER, Users.AccountType.PERSONAL, null, now);

        // 1. Teshie Pure Springs Depot
        Supplier sup1 = ensureDemoSupplier(
                "Kofi Boateng", "0541112233", "teshie@aquaflow.local", "Supplier123!",
                "Teshie Pure Springs Depot", "Teshie First Junction, off Beach Road", "054 111 2233",
                12.00, 10, "/uploads/3d7f585f-06eb-4d7c-ac9f-46bc1334aa94.webp",
                "FDA-approved sachet bags, bottled packs and 18.9 L dispenser refills. Fast tricycle delivery through Teshie, Nungua and Spintex.",
                zones, List.of("Teshie", "Nungua", "Spintex", "La & Osu"), null, 0, null, now);
        if (productRepository.countBySupplier(sup1) == 0) {
            productRepository.saveAll(List.of(
                    product(sup1, "Sachet Water (Pure Water)", ProductCategory.SACHET_BAG, "bag of 30 × 500ml", "12.00", "15", 180, 25, "Chilled or room temperature sealed bags.", now),
                    product(sup1, "Bottled Water 500ml Pack", ProductCategory.BOTTLED_PACK, "pack of 16 × 500ml", "38.00", "8", 90, 15, "Great for meetings, shops and guests.", now),
                    product(sup1, "18.9 L Dispenser Refill", ProductCategory.DISPENSER_REFILL, "per 18.9 L jar (exchange)", "28.00", "18.9", 60, 10, "Bring your empty clean dispenser bottle for exchange.", now),
                    product(sup1, "New 18.9 L Dispenser Bottle + Water", ProductCategory.DISPENSER_NEW, "filled 18.9 L bottle", "145.00", "18.9", 18, 5, "Brand new sealed bottle you keep.", now)
            ));
        }
        ensureUser("Yaw Asante (Rider)", "0552223344", "rider@aquaflow.local", "Rider1234!", Role.DRIVER, null, sup1, now);

        // 2. Ashaiman & Tema Water Works
        Supplier sup2 = ensureDemoSupplier(
                "Esi Addo", "0203334455", "ashaiman@aquaflow.local", "Supplier123!",
                "Ashaiman & Tema Water Works", "Ashaiman Main Station, Lebanon Road", "020 333 4455",
                11.50, 18, "/uploads/9d814ffe-870e-4bbc-be68-e281fd0bf51e.webp",
                "Bulk sachet bags for shops & compounds plus treated tanker water for polytanks across Ashaiman, Sakumono and Tema.",
                zones, List.of("Ashaiman", "Sakumono & Lashibi", "Tema", "Nungua"), null, 0, null, now);
        if (productRepository.countBySupplier(sup2) == 0) {
            productRepository.saveAll(List.of(
                    product(sup2, "Sachet Water – Wholesale Bag", ProductCategory.SACHET_BAG, "bag of 30 × 500ml", "11.50", "15", 350, 40, "Freshly bagged daily.", now),
                    product(sup2, "Bottled Water 1.5L Family Pack", ProductCategory.BOTTLED_PACK, "pack of 6 × 1.5L", "45.00", "9", 70, 10, "Large 1.5L bottles for homes and offices.", now),
                    product(sup2, "Polytank Fill (1,000 Litres)", ProductCategory.TANKER, "per 1,000 L treated water", "180.00", "1000", null, null, "Delivered by tanker with 50 m hose for narrow lanes.", now)
            ));
        }
        ensureUser("Ibrahim Fuseini (Rider)", "0553334455", "rider2@aquaflow.local", "Rider1234!", Role.DRIVER, null, sup2, now);

        // 3. Nungua Barrier Aqua Depot (with active 5% promo)
        Supplier sup3 = ensureDemoSupplier(
                "Nii Armah", "0245556677", "nungua@aquaflow.local", "Supplier123!",
                "Nungua Barrier Aqua Depot", "Nungua Barrier, opposite Total Station", "024 555 6677",
                12.00, 12, "/uploads/f486d1c2-228e-4b2e-9939-2b2593dbe288.jpg",
                "Quick Aboboyaa (tricycle) delivery into Nungua, Addogonno, Buade, Teshie Nungua Estates and Sakumono.",
                zones, List.of("Nungua", "Teshie", "Sakumono & Lashibi"), "NUNGUA5", 5.0, now.plusDays(60), now);
        if (productRepository.countBySupplier(sup3) == 0) {
            productRepository.saveAll(List.of(
                    product(sup3, "Chilled Sachet Water Bag", ProductCategory.SACHET_BAG, "bag of 30 × 500ml", "12.50", "15", 140, 20, "Cold-room chilled bags ready for immediate drinking.", now),
                    product(sup3, "Bottled Water 750ml Pack", ProductCategory.BOTTLED_PACK, "pack of 12 × 750ml", "42.00", "9", 65, 10, "Ideal for churches, funerals and family gatherings.", now),
                    product(sup3, "18.9 L Dispenser Refill", ProductCategory.DISPENSER_REFILL, "per 18.9 L jar (exchange)", "27.00", "18.9", 45, 8, "Triple-filtered UV-treated refill.", now)
            ));
        }

        // 4. Spintex & Baatsona Crystal Water
        Supplier sup4 = ensureDemoSupplier(
                "Akosua Mensah", "0507778899", "spintex@aquaflow.local", "Supplier123!",
                "Spintex & Baatsona Crystal Water", "Baatsona Total, Spintex Road", "050 777 8899",
                13.00, 15, "/uploads/bde808a5-37a9-4f40-8d85-a26af144a438.jpeg",
                "Office dispenser subscriptions, bottled packs and home deliveries along Spintex, Manet, Community 18 and Tse Addo.",
                zones, List.of("Spintex", "Sakumono & Lashibi", "La & Osu", "Teshie"), null, 0, null, now);
        if (productRepository.countBySupplier(sup4) == 0) {
            productRepository.saveAll(List.of(
                    product(sup4, "Sachet Water Premium Bag", ProductCategory.SACHET_BAG, "bag of 30 × 500ml", "13.00", "15", 200, 30, "Cleanly sealed bags.", now),
                    product(sup4, "Office 18.9 L Dispenser Refill", ProductCategory.DISPENSER_REFILL, "per 18.9 L jar (exchange)", "30.00", "18.9", 80, 15, "Monthly statement invoices available for offices.", now),
                    product(sup4, "Bottled Water 500ml Case", ProductCategory.BOTTLED_PACK, "pack of 24 × 500ml", "56.00", "12", 55, 10, "Full 24-bottle office case.", now)
            ));
        }

        // 5. Madina & Adenta Borehole & Tanker Supply
        Supplier sup5 = ensureDemoSupplier(
                "Samuel Ofori", "0278889900", "madina@aquaflow.local", "Supplier123!",
                "Madina & Adenta Tanker Supply", "Madina Zongo Junction, off Adenta Highway", "027 888 9900",
                175.00, 20, "/uploads/f9bc916c-9c3b-43a2-98b3-ed1eea45f384.jpg",
                "Treated water tankers for homes, hostels and construction sites across Madina, Adenta, East Legon and Spintex.",
                zones, List.of("Madina & Adenta", "Spintex", "La & Osu"), null, 0, null, now);
        if (productRepository.countBySupplier(sup5) == 0) {
            productRepository.saveAll(List.of(
                    product(sup5, "Polytank Fill (1,000 Litres)", ProductCategory.TANKER, "per 1,000 L treated water", "175.00", "1000", null, null, "Clean treated water with long pump hose.", now),
                    product(sup5, "Full Polytank Fill (2,000 Litres)", ProductCategory.TANKER, "per 2,000 L treated water", "320.00", "2000", null, null, "Best value for 2,000 L and 2,500 L overhead tanks.", now),
                    product(sup5, "Sachet Water Bulk (5 Bags)", ProductCategory.SACHET_BAG, "bundle of 5 bags (150 sachets)", "58.00", "75", 100, 15, "Compound and shop bundle.", now)
            ));
        }

        log.info("Demo seed check complete (5 Greater Accra water depots available).");
    }

    private Users ensureUser(String name, String phone, String email, String pass, Role role,
                             Users.AccountType type, Supplier employer, LocalDateTime now) {
        return userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            Users u = new Users();
            u.setFullName(name);
            u.setContact(PhoneNumbers.normalize(phone).orElse(phone));
            u.setEmail(email);
            u.setPassword(passwordEncoder.encode(pass));
            u.setRole(role);
            u.setAccountType(type);
            u.setEmployer(employer);
            u.setEnabled(true);
            u.setVerified(true);
            u.setCreatedAt(now);
            return userRepository.save(u);
        });
    }

    private Supplier ensureDemoSupplier(String ownerName, String phone, String email, String pass,
                                        String depotName, String location, String contact,
                                        double legacyPrice, double radiusKm, String imagePath, String description,
                                        List<DeliveryZone> allZones, List<String> zoneNames,
                                        String promoCode, double promoDiscount, LocalDateTime promoExpiry,
                                        LocalDateTime now) {
        Users owner = ensureUser(ownerName, phone, email, pass, Role.SUPPLIER, Users.AccountType.BUSINESS, null, now);
        return supplierRepository.findByUsers(owner).orElseGet(() -> {
            Supplier s = new Supplier();
            s.setUsers(owner);
            s.setName(depotName);
            s.setLocation(location);
            s.setContactDetails(contact);
            s.setPricing(legacyPrice);
            s.setDeliveryRadiusKm(radiusKm);
            s.setImagePath(imagePath);
            s.setDescription(description);
            s.setIsAvailable(true);
            s.setVerified(true);
            s.setPromotionCode(promoCode);
            s.setPromotionDiscount(promoDiscount);
            s.setPromotionExpiry(promoExpiry);
            s.setCreatedAt(now);
            s.setZones(new HashSet<>(allZones.stream().filter(z -> zoneNames.contains(z.getName())).toList()));
            return supplierRepository.save(s);
        });
    }

    private DeliveryZone zone(String name, String desc, String fee, int order) {
        DeliveryZone z = new DeliveryZone(name, desc, order);
        z.setDeliveryFee(new BigDecimal(fee));
        return z;
    }

    private Product product(Supplier supplier, String name, ProductCategory cat, String unit,
                            String price, String vol, Integer stock, Integer low, String desc, LocalDateTime now) {
        Product p = new Product();
        p.setSupplier(supplier);
        p.setName(name);
        p.setCategory(cat);
        p.setUnitLabel(unit);
        p.setUnitPrice(new BigDecimal(price));
        p.setVolumeLitres(new BigDecimal(vol));
        p.setStockQuantity(stock);
        p.setLowStockThreshold(low);
        p.setDescription(desc);
        p.setActive(true);
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        return p;
    }
}
