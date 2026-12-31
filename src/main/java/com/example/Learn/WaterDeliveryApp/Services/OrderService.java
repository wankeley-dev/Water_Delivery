package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import com.example.Learn.WaterDeliveryApp.notifications.NotificationService;
import com.example.Learn.WaterDeliveryApp.payments.PaymentService;
import com.example.Learn.WaterDeliveryApp.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class OrderService {

    private static final int MAX_PENDING_GUEST_ORDERS = 3;

    private final OrderRepository orderRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final UserRepository userRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final GroupOrderRepository groupOrderRepository;
    private final NotificationService notifications;
    private final PaymentService paymentService;
    private final AppProperties props;
    private final Fmt fmt;
    private final Clock clock;

    public OrderService(OrderRepository orderRepository, SupplierRepository supplierRepository,
                        ProductRepository productRepository, DeliveryZoneRepository zoneRepository,
                        UserRepository userRepository, SubscriptionRepository subscriptionRepository,
                        GroupOrderRepository groupOrderRepository, NotificationService notifications,
                        PaymentService paymentService, AppProperties props, Fmt fmt, Clock clock) {
        this.orderRepository = orderRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.zoneRepository = zoneRepository;
        this.userRepository = userRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.groupOrderRepository = groupOrderRepository;
        this.notifications = notifications;
        this.paymentService = paymentService;
        this.props = props;
        this.fmt = fmt;
        this.clock = clock;
    }

    /**
     * Places a multi-item order. All prices, delivery fees, promotions and stock checks are computed
     * exclusively on the server from database records.
     */
    @Transactional
    public Order placeOrder(PlaceOrderCommand cmd) {
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new BusinessException("Your cart is empty.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();

        Supplier supplier = supplierRepository.findById(cmd.supplierId())
                .orElseThrow(() -> new NotFoundException("Supplier not found"));
        if (!supplier.isApproved() || !supplier.isAvailable() || !supplier.getUsers().isActive()) {
            throw new BusinessException(supplier.getName() + " is currently not taking orders.");
        }

        DeliveryZone zone = zoneRepository.findById(cmd.zoneId())
                .filter(DeliveryZone::isActive)
                .orElseThrow(() -> new BusinessException("Please choose a valid delivery area."));
        if (!supplier.servesZone(zone)) {
            throw new BusinessException(supplier.getName() + " does not deliver to " + zone.getName() + ".");
        }

        String phone = PhoneNumbers.normalize(cmd.contactPhone())
                .orElseThrow(() -> new BusinessException("Enter a valid Ghana phone number, e.g. 024 412 3456."));
        if (cmd.contactName() == null || cmd.contactName().isBlank()) {
            throw new BusinessException("Please enter the name of the person receiving the water.");
        }
        if (cmd.landmark() == null || cmd.landmark().isBlank()) {
            throw new BusinessException("Please describe a nearby landmark so the rider can find you.");
        }

        String gps = null;
        if (cmd.ghanaPostGps() != null && !cmd.ghanaPostGps().isBlank()) {
            gps = GhanaPostGps.normalize(cmd.ghanaPostGps())
                    .orElseThrow(() -> new BusinessException("GhanaPost GPS should look like GA-183-8164."));
        }

        LocalDate deliveryDate = cmd.deliveryDate() == null ? today : cmd.deliveryDate();
        if (deliveryDate.isBefore(today) || deliveryDate.isAfter(today.plusDays(14))) {
            throw new BusinessException("Choose a delivery date between today and 14 days ahead.");
        }
        DeliverySlot slot = DeliverySlot.fromCode(cmd.slot())
                .orElseThrow(() -> new BusinessException("Choose a valid delivery time."));
        if (!cmd.skipSlotCutoff() && deliveryDate.equals(today) && slot != DeliverySlot.ASAP
                && now.getHour() >= slot.getEndHour()) {
            throw new BusinessException("That time window has already passed for today. Choose a later window or tomorrow.");
        }

        PaymentMethod method = cmd.paymentMethod() == null ? PaymentMethod.CASH_ON_DELIVERY : cmd.paymentMethod();
        if (method == PaymentMethod.MOBILE_MONEY && !paymentService.mobileMoneyEnabled()) {
            throw new BusinessException("Mobile Money checkout is not enabled right now. Please select Cash on Delivery.");
        }

        Users consumer = null;
        if (cmd.consumerUserId() != null) {
            consumer = userRepository.findById(cmd.consumerUserId())
                    .orElseThrow(() -> new NotFoundException("Account not found"));
        } else {
            long pendingGuest = orderRepository.countByContactPhoneAndGuestTrueAndOrderStatus(phone, OrderStatus.PENDING);
            if (pendingGuest >= MAX_PENDING_GUEST_ORDERS) {
                throw new BusinessException("You already have " + pendingGuest + " pending orders on this number. Please wait for them to be confirmed or sign in.");
            }
        }

        // Collapse duplicate product IDs in the request
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (PlaceOrderCommand.Line line : cmd.lines()) {
            if (line.quantity() <= 0) throw new BusinessException("Quantity must be at least 1.");
            quantities.merge(line.productId(), line.quantity(), Integer::sum);
        }

        Order order = new Order();
        order.setReference(generateReference());
        order.setTrackingToken(Codes.token());
        order.setConsumer(consumer);
        order.setGuest(consumer == null);
        order.setSupplier(supplier);
        order.setOrderDate(now);
        order.setUpdatedAt(now);
        order.setOrderStatus(OrderStatus.PENDING);
        order.setConfirmed(false);
        order.setContactName(cmd.contactName().trim());
        order.setContactPhone(phone);
        order.setContactEmail(cmd.contactEmail() == null || cmd.contactEmail().isBlank() ? null : cmd.contactEmail().trim().toLowerCase(Locale.ROOT));
        order.setZone(zone);
        order.setLandmark(cmd.landmark().trim());
        order.setAddressDetails(cmd.addressDetails() == null || cmd.addressDetails().isBlank() ? null : cmd.addressDetails().trim());
        order.setGhanaPostGps(gps);
        order.setLatitude(cmd.latitude());
        order.setLongitude(cmd.longitude());
        order.setDeliveryAddress(formatFullAddress(zone.getName(), order.getLandmark(), order.getAddressDetails(), gps));
        order.setDeliveryDate(deliveryDate);
        order.setPreferredDeliveryTime(slot.getCode());
        order.setCustomerNote(cmd.customerNote() == null || cmd.customerNote().isBlank() ? null : cmd.customerNote().trim());
        order.setPaymentMethod(method);
        order.setPaymentStatus(PaymentStatus.UNPAID);

        if (cmd.subscriptionId() != null) {
            subscriptionRepository.findById(cmd.subscriptionId()).ifPresent(order::setSubscription);
        }
        if (cmd.groupOrderId() != null) {
            groupOrderRepository.findById(cmd.groupOrderId()).ifPresent(order::setGroupOrder);
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        long totalUnits = 0;
        for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
            Product product = productRepository.findByIdAndSupplier(entry.getKey(), supplier)
                    .filter(Product::isActive)
                    .orElseThrow(() -> new BusinessException("One of the items in your cart is no longer available."));
            int qty = entry.getValue();
            if (qty > product.getMaxOrderQuantity()) {
                throw new BusinessException(product.isOutOfStock()
                        ? product.getName() + " is currently out of stock."
                        : "Only " + product.getMaxOrderQuantity() + " available for " + product.getName() + ".");
            }
            if (product.isStockTracked()) {
                product.setStockQuantity(product.getStockQuantity() - qty);
                product.setUpdatedAt(now);
            }
            BigDecimal lineTotal = product.getUnitPrice().multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            OrderItem item = new OrderItem();
            item.setProduct(product);
            item.setProductName(product.getName());
            item.setUnitLabel(product.getUnitLabel());
            item.setUnitPrice(product.getUnitPrice());
            item.setQuantity(qty);
            item.setLineTotal(lineTotal);
            order.addItem(item);
            subtotal = subtotal.add(lineTotal);
            totalUnits += qty;
        }

        BigDecimal deliveryFee = zone.getDeliveryFee().setScale(2, RoundingMode.HALF_UP);
        BigDecimal discount = BigDecimal.ZERO;
        if (supplier.hasActivePromotion(now)) {
            discount = subtotal.multiply(BigDecimal.valueOf(supplier.getPromotionDiscount()))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }
        BigDecimal grandTotal = subtotal.add(deliveryFee).subtract(discount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);

        order.setSubtotal(subtotal);
        order.setDeliveryFee(deliveryFee);
        order.setDiscount(discount);
        order.setTotalAmount(grandTotal);

        // Fill legacy summary fields so existing queries/exports never see nulls
        order.setWaterType(order.getItems().get(0).getProductName());
        order.setQuantity(totalUnits);
        order.setPricePerLitre(order.getItems().get(0).getUnitPrice().doubleValue());
        order.setTotalPrice(grandTotal.doubleValue());

        String actor = consumer != null ? consumer.getFullName() : order.getContactName() + " (Guest)";
        order.addEvent(new OrderEvent(OrderStatus.PENDING,
                "Order placed (" + order.getItemsSummary() + ") for " + zone.getName() + ".", actor, now));

        Order saved = orderRepository.save(order);

        // Notify customer & supplier
        String trackLink = props.hasPublicBaseUrl()
                ? " Track: " + props.baseUrl() + "/track/" + saved.getReference() + "?t=" + saved.getTrackingToken()
                : "";
        String customerMsg = "AquaFlow: Order " + saved.getReference() + " received (" + fmt.money(saved.getGrandTotal())
                + ", " + saved.getPaymentMethodOrDefault().getLabel() + ")." + trackLink;
        if (consumer != null) {
            notifications.notifyUser(consumer, customerMsg, saved, true);
        } else {
            notifications.sms(null, phone, customerMsg, saved);
        }
        notifications.notifyUser(supplier.getUsers(),
                "New order " + saved.getReference() + " from " + saved.getCustomerName() + " in " + zone.getName()
                        + " (" + saved.getItemsSummary() + ").", saved, true);

        return saved;
    }

    @Transactional(readOnly = true)
    public Order require(Long id) {
        return orderRepository.findById(id).orElseThrow(() -> new NotFoundException("Order not found"));
    }

    @Transactional(readOnly = true)
    public Order requireByReference(String reference) {
        if (reference == null || reference.isBlank()) throw new NotFoundException("Order not found");
        return orderRepository.findByReference(reference.trim().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("Order not found"));
    }

    /** Supplier confirms a pending order. Enforces supplier ownership. */
    @Transactional
    public Order confirmBySupplier(Long orderId, Long supplierUserId) {
        Order order = requireOwnedBySupplier(orderId, supplierUserId);
        if (order.getOrderStatus() != OrderStatus.PENDING) {
            throw new BusinessException("Only pending orders can be confirmed.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        order.setConfirmed(true);
        order.setOrderStatus(OrderStatus.CONFIRMED);
        order.setUpdatedAt(now);
        order.addEvent(new OrderEvent(OrderStatus.CONFIRMED,
                order.getSupplier().getName() + " confirmed your order and is preparing it.",
                order.getSupplier().getName(), now));
        Order saved = orderRepository.save(order);
        notifyCustomer(saved, "AquaFlow: Order " + saved.getReference() + " has been confirmed by "
                + saved.getSupplier().getName() + ".");
        return saved;
    }

    /** Supplier assigns one of their own riders to an active order. */
    @Transactional
    public Order assignDriver(Long orderId, Long supplierUserId, Long driverId) {
        Order order = requireOwnedBySupplier(orderId, supplierUserId);
        if (order.getOrderStatus().isTerminal()) {
            throw new BusinessException("Cannot assign a rider to a completed or cancelled order.");
        }
        Users driver = userRepository.findById(driverId)
                .filter(u -> u.getRole() == Role.DRIVER && u.isActive()
                        && u.getEmployer() != null && u.getEmployer().getId().equals(order.getSupplier().getId()))
                .orElseThrow(() -> new BusinessException("Choose one of your active delivery riders."));

        LocalDateTime now = LocalDateTime.now(clock);
        order.setDriver(driver);
        if (order.getOrderStatus() == OrderStatus.PENDING) {
            order.setConfirmed(true);
            order.setOrderStatus(OrderStatus.CONFIRMED);
        }
        order.setUpdatedAt(now);
        order.addEvent(new OrderEvent(null,
                "Rider assigned: " + driver.getFullName() + " (" + PhoneNumbers.display(driver.getContact()) + ").",
                order.getSupplier().getName(), now));
        Order saved = orderRepository.save(order);

        notifications.notifyUser(driver,
                "Assigned order " + saved.getReference() + " to "
                        + (saved.getZone() != null ? saved.getZone().getName() : saved.getDeliveryAddress())
                        + " – landmark: " + (saved.getLandmark() != null ? saved.getLandmark() : saved.getDeliveryAddress()),
                saved, true);
        return saved;
    }

    /** Supplier or assigned rider marks order out for delivery. */
    @Transactional
    public Order markOutForDelivery(Long orderId, Long actorUserId) {
        Order order = requireOwnedBySupplierOrDriver(orderId, actorUserId);
        if (order.getOrderStatus() != OrderStatus.CONFIRMED && order.getOrderStatus() != OrderStatus.PENDING) {
            throw new BusinessException("This order cannot be marked as on the way.");
        }
        Users actor = userRepository.findById(actorUserId).orElseThrow();
        LocalDateTime now = LocalDateTime.now(clock);
        order.setConfirmed(true);
        order.setOrderStatus(OrderStatus.OUT_FOR_DELIVERY);
        order.setUpdatedAt(now);
        String riderInfo = order.getDriver() != null
                ? " Rider " + order.getDriver().getFullName() + " (" + PhoneNumbers.display(order.getDriver().getContact()) + ") is coming."
                : "";
        order.addEvent(new OrderEvent(OrderStatus.OUT_FOR_DELIVERY,
                "Your water is on the way." + riderInfo, actor.getFullName(), now));
        Order saved = orderRepository.save(order);
        notifyCustomer(saved, "AquaFlow: Order " + saved.getReference() + " is on the way!" + riderInfo);
        return saved;
    }

    /** Supplier or assigned rider marks order delivered, optionally recording cash collected. */
    @Transactional
    public Order markDelivered(Long orderId, Long actorUserId, boolean cashCollected) {
        Order order = requireOwnedBySupplierOrDriver(orderId, actorUserId);
        if (order.getOrderStatus() == OrderStatus.CANCELLED) {
            throw new BusinessException("Cancelled orders cannot be marked delivered.");
        }
        if (order.getOrderStatus() == OrderStatus.DELIVERED) {
            if (cashCollected && order.getPaymentMethodOrDefault() == PaymentMethod.CASH_ON_DELIVERY && !order.isPaid()) {
                return recordCashCollected(order, actorUserId);
            }
            return order;
        }
        Users actor = userRepository.findById(actorUserId).orElseThrow();
        LocalDateTime now = LocalDateTime.now(clock);
        order.setConfirmed(true);
        order.setOrderStatus(OrderStatus.DELIVERED);
        order.setDeliveredAt(now);
        order.setUpdatedAt(now);
        if (cashCollected && order.getPaymentMethodOrDefault() == PaymentMethod.CASH_ON_DELIVERY && !order.isPaid()) {
            order.setPaymentStatus(PaymentStatus.PAID);
            order.setPaidAt(now);
            order.addEvent(new OrderEvent(OrderStatus.DELIVERED,
                    "Delivered and cash (" + fmt.money(order.getGrandTotal()) + ") collected.", actor.getFullName(), now));
        } else {
            order.addEvent(new OrderEvent(OrderStatus.DELIVERED, "Delivered.", actor.getFullName(), now));
        }
        Order saved = orderRepository.save(order);
        notifyCustomer(saved, "AquaFlow: Order " + saved.getReference() + " has been delivered. Thank you!");
        return saved;
    }

    @Transactional
    public Order recordCashCollected(Long orderId, Long actorUserId) {
        Order order = requireOwnedBySupplierOrDriver(orderId, actorUserId);
        return recordCashCollected(order, actorUserId);
    }

    private Order recordCashCollected(Order order, Long actorUserId) {
        if (order.getPaymentMethodOrDefault() != PaymentMethod.CASH_ON_DELIVERY) {
            throw new BusinessException("Only Cash on Delivery orders can be marked cash collected.");
        }
        if (order.isPaid()) return order;
        Users actor = userRepository.findById(actorUserId).orElseThrow();
        LocalDateTime now = LocalDateTime.now(clock);
        order.setPaymentStatus(PaymentStatus.PAID);
        order.setPaidAt(now);
        order.setUpdatedAt(now);
        order.addEvent(new OrderEvent(null,
                "Cash payment of " + fmt.money(order.getGrandTotal()) + " recorded.", actor.getFullName(), now));
        return orderRepository.save(order);
    }

    /** Switch a failed/unpaid Mobile Money order to Cash on Delivery (by customer or guest with tracking token). */
    @Transactional
    public Order switchToCashOnDelivery(Order order, String actor) {
        if (order.isPaid() || order.getOrderStatus().isTerminal()) {
            throw new BusinessException("Payment method can no longer be changed for this order.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        order.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY);
        order.setPaymentStatus(PaymentStatus.UNPAID);
        order.setUpdatedAt(now);
        order.addEvent(new OrderEvent(null, "Switched payment method to Cash on Delivery.", actor, now));
        return orderRepository.save(order);
    }

    /** Customer cancels their own PENDING or CONFIRMED order. */
    @Transactional
    public Order cancelByCustomer(Long orderId, Long customerUserId, String reason) {
        Order order = require(orderId);
        if (order.getConsumer() == null || !order.getConsumer().getId().equals(customerUserId)) {
            throw new BusinessException("You can only cancel your own orders.");
        }
        if (!order.isCancellableByCustomer()) {
            throw new BusinessException("This order is already on the way or finished and can no longer be cancelled.");
        }
        return cancelInternal(order, order.getConsumer().getFullName(), reason);
    }

    /** Guest cancels their own PENDING/CONFIRMED order using the tracking token. */
    @Transactional
    public Order cancelByGuest(String reference, String token, String reason) {
        Order order = requireByReference(reference);
        if (token == null || order.getTrackingToken() == null || !order.getTrackingToken().equals(token)) {
            throw new BusinessException("Invalid tracking link.");
        }
        if (!order.isCancellableByCustomer()) {
            throw new BusinessException("This order is already on the way or finished and can no longer be cancelled.");
        }
        return cancelInternal(order, order.getCustomerName(), reason);
    }

    /** Supplier cancels an order they own. */
    @Transactional
    public Order cancelBySupplier(Long orderId, Long supplierUserId, String reason) {
        Order order = requireOwnedBySupplier(orderId, supplierUserId);
        if (order.getOrderStatus().isTerminal()) {
            throw new BusinessException("Order is already finished.");
        }
        return cancelInternal(order, order.getSupplier().getName(), reason);
    }

    /** Admin cancels any non-terminal order. */
    @Transactional
    public Order cancelByAdmin(Long orderId, String adminName, String reason) {
        Order order = require(orderId);
        if (order.getOrderStatus().isTerminal()) {
            throw new BusinessException("Order is already finished.");
        }
        return cancelInternal(order, adminName + " (Admin)", reason);
    }

    @Transactional
    public void markRefunded(Long orderId, String adminName) {
        Order order = require(orderId);
        if (order.getPaymentStatus() != PaymentStatus.REFUND_DUE) {
            throw new BusinessException("This order does not have a pending refund.");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        order.setPaymentStatus(PaymentStatus.REFUNDED);
        order.setUpdatedAt(now);
        order.addEvent(new OrderEvent(null, "Refund of " + fmt.money(order.getGrandTotal()) + " marked as completed.", adminName, now));
        orderRepository.save(order);
        notifyCustomer(order, "AquaFlow: Your refund of " + fmt.money(order.getGrandTotal()) + " for order " + order.getReference() + " has been processed.");
    }

    private Order cancelInternal(Order order, String actor, String reason) {
        LocalDateTime now = LocalDateTime.now(clock);
        order.setOrderStatus(OrderStatus.CANCELLED);
        order.setUpdatedAt(now);
        String cleanReason = (reason == null || reason.isBlank()) ? "Cancelled" : reason.trim();
        order.setCancelReason(cleanReason);

        // Restore tracked product stock
        for (OrderItem item : order.getItems()) {
            Product p = item.getProduct();
            if (p != null && p.isStockTracked()) {
                p.setStockQuantity(p.getStockQuantity() + item.getQuantity());
                p.setUpdatedAt(now);
            }
        }

        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            order.setPaymentStatus(PaymentStatus.REFUND_DUE);
        }
        order.addEvent(new OrderEvent(OrderStatus.CANCELLED, "Cancelled: " + cleanReason, actor, now));
        Order saved = orderRepository.save(order);

        notifyCustomer(saved, "AquaFlow: Order " + saved.getReference() + " was cancelled (" + cleanReason + ").");
        if (saved.getSupplier() != null) {
            notifications.notifyUser(saved.getSupplier().getUsers(),
                    "Order " + saved.getReference() + " was cancelled (" + cleanReason + ").", saved, false);
        }
        return saved;
    }

    private Order requireOwnedBySupplier(Long orderId, Long supplierUserId) {
        Order order = require(orderId);
        Supplier supplier = supplierRepository.findByUsersId(supplierUserId)
                .orElseThrow(() -> new BusinessException("Supplier profile not found."));
        if (order.getSupplier() == null || !order.getSupplier().getId().equals(supplier.getId())) {
            throw new BusinessException("You do not have permission to update this order.");
        }
        return order;
    }

    private Order requireOwnedBySupplierOrDriver(Long orderId, Long actorUserId) {
        Order order = require(orderId);
        if (order.getDriver() != null && order.getDriver().getId().equals(actorUserId)) {
            return order;
        }
        if (order.getSupplier() != null && order.getSupplier().getUsers().getId().equals(actorUserId)) {
            return order;
        }
        throw new BusinessException("You do not have permission to update this order.");
    }

    private void notifyCustomer(Order order, String message) {
        if (order.getConsumer() != null) {
            notifications.notifyUser(order.getConsumer(), message, order, true);
        } else {
            notifications.sms(null, order.getCustomerPhone(), message, order);
        }
    }

    private String generateReference() {
        for (int i = 0; i < 10; i++) {
            String ref = "AQ-" + Codes.random(6);
            if (!orderRepository.existsByReference(ref)) return ref;
        }
        return "AQ-" + Codes.random(8);
    }

    public static String formatFullAddress(String zoneName, String landmark, String details, String gps) {
        StringBuilder sb = new StringBuilder();
        if (zoneName != null && !zoneName.isBlank()) sb.append(zoneName);
        if (landmark != null && !landmark.isBlank()) {
            if (!sb.isEmpty()) sb.append(" – ");
            sb.append(landmark);
        }
        if (details != null && !details.isBlank()) sb.append(" (").append(details).append(")");
        if (gps != null && !gps.isBlank()) sb.append(" [").append(gps).append("]");
        return sb.toString();
    }
}
