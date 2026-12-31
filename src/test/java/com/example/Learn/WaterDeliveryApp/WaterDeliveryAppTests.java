package com.example.Learn.WaterDeliveryApp;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.Services.*;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WaterDeliveryAppTests {

    @Autowired MockMvc mvc;
    @Autowired UserRepository userRepository;
    @Autowired SupplierRepository supplierRepository;
    @Autowired ProductRepository productRepository;
    @Autowired DeliveryZoneRepository zoneRepository;
    @Autowired OrderRepository orderRepository;
    @Autowired ReviewRepository reviewRepository;
    @Autowired SubscriptionRepository subscriptionRepository;
    @Autowired GroupOrderRepository groupOrderRepository;
    @Autowired NotificationRepository notificationRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired OrderService orderService;
    @Autowired SubscriptionService subscriptionService;
    @Autowired GroupOrderService groupOrderService;

    private DeliveryZone teshie;
    private Users admin;
    private Users customer;
    private Users supplierUser;
    private Users otherSupplierUser;
    private Users driver;
    private Supplier supplier;
    private Product sachet;

    @BeforeEach
    void setUp() {
        notificationRepository.deleteAll();
        reviewRepository.deleteAll();
        for (GroupOrder g : groupOrderRepository.findAll()) {
            if (g.getOrder() != null) {
                g.setOrder(null);
                groupOrderRepository.save(g);
            }
        }
        orderRepository.deleteAll();
        groupOrderRepository.deleteAll();
        subscriptionRepository.deleteAll();
        productRepository.deleteAll();
        // Clear driver employers before deleting suppliers
        for (Users u : userRepository.findAll()) {
            if (u.getEmployer() != null) {
                u.setEmployer(null);
                userRepository.save(u);
            }
        }
        supplierRepository.deleteAll();
        userRepository.deleteAll();

        teshie = zoneRepository.findByNameIgnoreCase("Teshie").orElseGet(() -> {
            DeliveryZone z = new DeliveryZone("Teshie", "Teshie Estate, Camp 2, First Junction", 10);
            z.setDeliveryFee(new BigDecimal("10.00"));
            return zoneRepository.save(z);
        });

        admin = saveUser("Admin User", "+233240000001", "admin@test.gh", Role.ADMIN);
        customer = saveUser("Abena Osei", "+233244123456", "abena@test.gh", Role.CUSTOMER);
        supplierUser = saveUser("Kofi Boateng", "+233541112233", "kofi@test.gh", Role.SUPPLIER);
        otherSupplierUser = saveUser("Other Depot", "+233549998877", "other@test.gh", Role.SUPPLIER);

        supplier = new Supplier();
        supplier.setUsers(supplierUser);
        supplier.setName("Teshie Pure Springs");
        supplier.setLocation("Teshie First Junction");
        supplier.setContactDetails("054 111 2233");
        supplier.setPricing(12.00);
        supplier.setIsAvailable(true);
        supplier.setVerified(true);
        supplier.setZones(Set.of(teshie));
        supplier.setCreatedAt(LocalDateTime.now());
        supplier = supplierRepository.save(supplier);

        Supplier otherSupplier = new Supplier();
        otherSupplier.setUsers(otherSupplierUser);
        otherSupplier.setName("Other Water Depot");
        otherSupplier.setLocation("Nungua");
        otherSupplier.setIsAvailable(true);
        otherSupplier.setVerified(true);
        otherSupplier.setCreatedAt(LocalDateTime.now());
        supplierRepository.save(otherSupplier);

        driver = saveUser("Yaw Rider", "+233552223344", null, Role.DRIVER);
        driver.setEmployer(supplier);
        driver = userRepository.save(driver);

        sachet = new Product();
        sachet.setSupplier(supplier);
        sachet.setName("Sachet Water Bag");
        sachet.setCategory(ProductCategory.SACHET_BAG);
        sachet.setUnitLabel("bag of 30");
        sachet.setUnitPrice(new BigDecimal("12.00"));
        sachet.setStockQuantity(50);
        sachet.setLowStockThreshold(10);
        sachet.setActive(true);
        sachet.setCreatedAt(LocalDateTime.now());
        sachet = productRepository.save(sachet);
    }

    private Users saveUser(String name, String phone, String email, Role role) {
        Users u = new Users();
        u.setFullName(name);
        u.setContact(phone);
        u.setEmail(email);
        u.setPassword(passwordEncoder.encode("Password123!"));
        u.setRole(role);
        u.setEnabled(true);
        u.setCreatedAt(LocalDateTime.now());
        return userRepository.save(u);
    }

    private AppUserPrincipal principal(Users u) {
        return new AppUserPrincipal(u, false);
    }

    @Test
    void guestCanBrowseAddToCartCheckoutAndTrackOrder() throws Exception {
        // Browse home without signing in
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Teshie Pure Springs")));

        MockHttpSession session = new MockHttpSession();

        // Add 3 sachet bags to cart
        mvc.perform(post("/cart/add").session(session).with(csrf())
                        .param("productId", sachet.getId().toString())
                        .param("quantity", "3"))
                .andExpect(status().is3xxRedirection());

        // Guest checkout with Teshie landmark + GhanaPost GPS
        MvcResult result = mvc.perform(post("/checkout/place").session(session).with(csrf())
                        .param("contactName", "Maame Ama")
                        .param("contactPhone", "024 777 8899")
                        .param("zoneId", teshie.getId().toString())
                        .param("landmark", "Behind Teshie First Junction Shell")
                        .param("ghanaPostGps", "gz-183-8164")
                        .param("deliveryDate", LocalDate.now().plusDays(1).toString())
                        .param("slot", "Morning")
                        .param("paymentMethod", "CASH_ON_DELIVERY"))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        String redirectUrl = result.getResponse().getRedirectedUrl();
        assertThat(redirectUrl).startsWith("/track/AQ-");

        Order saved = orderRepository.findAll().get(0);
        // Server-side price: 3 * 12.00 + 10.00 Teshie delivery = 46.00
        assertThat(saved.getSubtotal()).isEqualByComparingTo("36.00");
        assertThat(saved.getDeliveryFee()).isEqualByComparingTo("10.00");
        assertThat(saved.getGrandTotal()).isEqualByComparingTo("46.00");
        assertThat(saved.getGhanaPostGps()).isEqualTo("GZ-183-8164");
        assertThat(saved.isGuestOrder()).isTrue();

        // Stock decremented from 50 -> 47
        assertThat(productRepository.findById(sachet.getId()).orElseThrow().getStockQuantity()).isEqualTo(47);

        // Tracking works with token, blocked without token
        mvc.perform(get(redirectUrl)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(saved.getReference())));
        mvc.perform(get("/track/" + saved.getReference())).andExpect(status().is3xxRedirection());
    }

    @Test
    void fullSupplierDriverCustomerAndReviewWorkflowWithOwnershipEnforcement() throws Exception {
        Order order = orderService.placeOrder(new PlaceOrderCommand(
                supplier.getId(), List.of(new PlaceOrderCommand.Line(sachet.getId(), 2)),
                teshie.getId(), "Near Teshie Camp 2", "Blue gate", null, null, null,
                LocalDate.now().plusDays(1), "Morning",
                customer.getFullName(), customer.getContact(), customer.getEmail(),
                PaymentMethod.CASH_ON_DELIVERY, null, customer.getId(), null, null, false));

        // Security: customer cannot access admin, supplier or driver portals
        mvc.perform(get("/admin").with(user(principal(customer)))).andExpect(status().isForbidden());
        mvc.perform(get("/supplier-dashboard").with(user(principal(customer)))).andExpect(status().isForbidden());
        mvc.perform(get("/driver").with(user(principal(customer)))).andExpect(status().isForbidden());

        // Security: CSRF required on POST
        mvc.perform(post("/supplier/orders/" + order.getId() + "/confirm").with(user(principal(supplierUser))))
                .andExpect(status().isForbidden());

        // Security / IDOR: another supplier cannot confirm this supplier's order
        mvc.perform(post("/supplier/orders/" + order.getId() + "/confirm")
                        .with(user(principal(otherSupplierUser))).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("error"));
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.PENDING);

        // Supplier confirms & assigns rider
        mvc.perform(post("/supplier/orders/" + order.getId() + "/confirm")
                        .with(user(principal(supplierUser))).with(csrf()))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/supplier/orders/" + order.getId() + "/assign")
                        .with(user(principal(supplierUser))).with(csrf())
                        .param("driverId", driver.getId().toString()))
                .andExpect(status().is3xxRedirection());

        // Rider marks on the way, then delivered + cash collected
        mvc.perform(post("/driver/orders/" + order.getId() + "/start")
                        .with(user(principal(driver))).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.OUT_FOR_DELIVERY);

        mvc.perform(post("/driver/orders/" + order.getId() + "/deliver")
                        .with(user(principal(driver))).with(csrf())
                        .param("cashCollected", "true"))
                .andExpect(status().is3xxRedirection());

        Order delivered = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(delivered.getOrderStatus()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(delivered.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);

        // Customer submits verified review; duplicate review rejected
        mvc.perform(post("/addReview").with(user(principal(customer))).with(csrf())
                        .param("orderId", order.getId().toString())
                        .param("rating", "5")
                        .param("content", "Very fast delivery to Camp 2!"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("success"));
        assertThat(reviewRepository.count()).isEqualTo(1);

        mvc.perform(post("/addReview").with(user(principal(customer))).with(csrf())
                        .param("orderId", order.getId().toString())
                        .param("rating", "4")
                        .param("content", "Trying to review twice"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeExists("error"));
        assertThat(reviewRepository.count()).isEqualTo(1);
    }

    @Test
    void customerCancelRestoresStock() {
        Order order = orderService.placeOrder(new PlaceOrderCommand(
                supplier.getId(), List.of(new PlaceOrderCommand.Line(sachet.getId(), 5)),
                teshie.getId(), "Teshie Demo", null, null, null, null,
                LocalDate.now().plusDays(1), "Afternoon",
                customer.getFullName(), customer.getContact(), customer.getEmail(),
                PaymentMethod.CASH_ON_DELIVERY, null, customer.getId(), null, null, false));
        assertThat(productRepository.findById(sachet.getId()).orElseThrow().getStockQuantity()).isEqualTo(45);

        orderService.cancelByCustomer(order.getId(), customer.getId(), "Changed plans");
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(productRepository.findById(sachet.getId()).orElseThrow().getStockQuantity()).isEqualTo(50);
    }

    @Test
    void subscriptionCreatesDueOrderAndAdvancesSchedule() {
        LocalDate today = LocalDate.now();
        Subscription sub = subscriptionService.create(customer.getId(), sachet.getId(), 2,
                Subscription.Frequency.WEEKLY, today, "Morning", teshie.getId(),
                "Behind Teshie Tsuibleoo school", null, null, customer.getFullName(), customer.getContact());

        int created = subscriptionService.runDue(today);
        assertThat(created).isEqualTo(1);

        Subscription updated = subscriptionRepository.findById(sub.getId()).orElseThrow();
        assertThat(updated.getNextDeliveryDate()).isEqualTo(today.plusWeeks(1));
        assertThat(updated.getLastOrderId()).isNotNull();
    }

    @Test
    void compoundGroupOrderSplitsDeliveryFeeAndSubmitsCombinedOrder() {
        GroupOrder group = groupOrderService.create(customer.getId(), "Mensah Compound",
                supplier.getId(), teshie.getId(), "Yellow gate behind Teshie Shell", null, null,
                LocalDate.now().plusDays(1), "Afternoon", 6);

        groupOrderService.join(group.getCode(), "Abena (Room 1)", "0244123456", sachet.getId(), 2, customer);
        groupOrderService.join(group.getCode(), "Grace (Room 2)", "0209876543", sachet.getId(), 3, null);

        GroupOrder reloaded = groupOrderService.requireByCode(group.getCode());
        var shares = groupOrderService.breakdown(reloaded);
        assertThat(shares).hasSize(2);
        // 10.00 Teshie fee split between 2 households = 5.00 each
        assertThat(shares.get("+233244123456").deliveryShare()).isEqualByComparingTo("5.00");
        assertThat(shares.get("+233209876543").total()).isEqualByComparingTo("41.00"); // 3*12 + 5

        Order submitted = groupOrderService.submit(group.getCode(), customer.getId(), PaymentMethod.CASH_ON_DELIVERY);
        // 5 bags * 12 + 10 delivery = 70.00
        assertThat(submitted.getGrandTotal()).isEqualByComparingTo("70.00");
        assertThat(groupOrderService.requireByCode(group.getCode()).getStatus()).isEqualTo(GroupOrder.Status.SUBMITTED);
    }

    @Test
    void paystackWebhookVerifiesHmacSignatureAndMarksOrderPaid() throws Exception {
        Order order = orderService.placeOrder(new PlaceOrderCommand(
                supplier.getId(), List.of(new PlaceOrderCommand.Line(sachet.getId(), 2)),
                teshie.getId(), "Teshie Estate", null, null, null, null,
                LocalDate.now().plusDays(1), "Morning",
                customer.getFullName(), customer.getContact(), customer.getEmail(),
                PaymentMethod.MOBILE_MONEY, null, customer.getId(), null, null, false));
        order.setPaymentReference(order.getReference() + "-P1");
        orderRepository.save(order);

        String payload = """
                {"event":"charge.success","data":{"reference":"%s","status":"success","amount":3400,"currency":"GHS","channel":"mobile_money","gateway_response":"Approved"}}
                """.formatted(order.getPaymentReference());

        // Invalid signature rejected
        mvc.perform(post("/payments/paystack/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-paystack-signature", "bad-signature")
                        .content(payload))
                .andExpect(status().isBadRequest());

        // Valid HMAC-SHA512 signature marks order PAID
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec("sk_test_unit_secret_key_for_hmac".getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        String sig = HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));

        mvc.perform(post("/payments/paystack/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-paystack-signature", sig)
                        .content(payload))
                .andExpect(status().isOk());

        Order paid = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(paid.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(paid.getPaidAt()).isNotNull();
    }

    @Test
    void adminCanViewDashboardUpdateZonesAndExportCsv() throws Exception {
        mvc.perform(get("/admin").with(user(principal(admin))))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Operations")));

        mvc.perform(get("/admin/reports/orders.csv").with(user(principal(admin))))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.containsString("text/csv")));
    }
}
