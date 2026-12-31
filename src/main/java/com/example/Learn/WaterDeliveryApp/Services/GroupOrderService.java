package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.notifications.NotificationService;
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
public class GroupOrderService {

    private final GroupOrderRepository groupOrderRepository;
    private final UserRepository userRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final OrderService orderService;
    private final NotificationService notifications;
    private final Fmt fmt;
    private final Clock clock;

    public GroupOrderService(GroupOrderRepository groupOrderRepository, UserRepository userRepository,
                             SupplierRepository supplierRepository, ProductRepository productRepository,
                             DeliveryZoneRepository zoneRepository, OrderService orderService,
                             NotificationService notifications, Fmt fmt, Clock clock) {
        this.groupOrderRepository = groupOrderRepository;
        this.userRepository = userRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.zoneRepository = zoneRepository;
        this.orderService = orderService;
        this.notifications = notifications;
        this.fmt = fmt;
        this.clock = clock;
    }

    @Transactional
    public GroupOrder create(Long organizerId, String title, Long supplierId, Long zoneId, String landmark,
                             String addressDetails, String ghanaPostGps, LocalDate deliveryDate,
                             String timeSlot, int openHours) {
        Users organizer = userRepository.findById(organizerId).orElseThrow(() -> new NotFoundException("Account not found"));
        Supplier supplier = supplierRepository.findById(supplierId)
                .filter(s -> s.isApproved() && s.isAvailable())
                .orElseThrow(() -> new BusinessException("Selected supplier is not currently accepting orders."));
        DeliveryZone zone = zoneRepository.findById(zoneId)
                .filter(DeliveryZone::isActive)
                .orElseThrow(() -> new BusinessException("Choose a valid delivery area."));
        if (!supplier.servesZone(zone)) {
            throw new BusinessException(supplier.getName() + " does not deliver to " + zone.getName() + ".");
        }
        if (title == null || title.isBlank()) throw new BusinessException("Give this compound/group order a short name.");
        if (landmark == null || landmark.isBlank()) throw new BusinessException("Enter the drop-off landmark.");
        String gps = null;
        if (ghanaPostGps != null && !ghanaPostGps.isBlank()) {
            gps = GhanaPostGps.normalize(ghanaPostGps)
                    .orElseThrow(() -> new BusinessException("GhanaPost GPS should look like GA-183-8164."));
        }
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        LocalDate date = deliveryDate == null ? today : deliveryDate;
        if (date.isBefore(today) || date.isAfter(today.plusDays(7))) {
            throw new BusinessException("Choose a delivery date within the next 7 days.");
        }
        DeliverySlot slot = DeliverySlot.fromCode(timeSlot).orElse(DeliverySlot.AFTERNOON);
        int hours = Math.max(1, Math.min(72, openHours));

        GroupOrder group = new GroupOrder();
        group.setCode(generateCode());
        group.setTitle(title.trim());
        group.setOrganizer(organizer);
        group.setSupplier(supplier);
        group.setZone(zone);
        group.setLandmark(landmark.trim());
        group.setAddressDetails(addressDetails == null || addressDetails.isBlank() ? null : addressDetails.trim());
        group.setGhanaPostGps(gps);
        group.setDeliveryDate(date);
        group.setTimeSlot(slot.getCode());
        group.setClosesAt(now.plusHours(hours));
        group.setStatus(GroupOrder.Status.OPEN);
        group.setCreatedAt(now);
        return groupOrderRepository.save(group);
    }

    @Transactional(readOnly = true)
    public GroupOrder requireByCode(String code) {
        if (code == null || code.isBlank()) throw new NotFoundException("Group order not found");
        return groupOrderRepository.findByCode(code.trim().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("Group order not found"));
    }

    @Transactional
    public void join(String code, String participantName, String participantPhone, Long productId, int quantity, Users signedInUser) {
        GroupOrder group = requireByCode(code);
        LocalDateTime now = LocalDateTime.now(clock);
        if (!group.isJoinable(now)) {
            throw new BusinessException("This group order is closed.");
        }
        if (participantName == null || participantName.isBlank()) throw new BusinessException("Please enter your name.");
        String phone = PhoneNumbers.normalize(participantPhone)
                .orElseThrow(() -> new BusinessException("Enter a valid Ghana phone number."));
        if (quantity < 1 || quantity > 50) throw new BusinessException("Quantity must be between 1 and 50.");

        Product product = productRepository.findByIdAndSupplier(productId, group.getSupplier())
                .filter(Product::isActive)
                .orElseThrow(() -> new BusinessException("That item is not offered by " + group.getSupplier().getName() + "."));
        if (!product.hasStockFor(quantity)) {
            throw new BusinessException("Only " + product.getStockQuantity() + " left in stock for " + product.getName() + ".");
        }

        GroupOrderEntry entry = new GroupOrderEntry();
        entry.setGroupOrder(group);
        entry.setUser(signedInUser);
        entry.setParticipantName(participantName.trim());
        entry.setParticipantPhone(phone);
        entry.setProduct(product);
        entry.setQuantity(quantity);
        entry.setCreatedAt(now);
        group.getEntries().add(entry);
        groupOrderRepository.save(group);
    }

    @Transactional
    public void removeEntry(String code, Long entryId, Long organizerId) {
        GroupOrder group = requireByCode(code);
        if (!group.getOrganizer().getId().equals(organizerId)) {
            throw new BusinessException("Only the organiser can remove items.");
        }
        if (group.getStatus() != GroupOrder.Status.OPEN) {
            throw new BusinessException("This group order is no longer open.");
        }
        group.getEntries().removeIf(e -> e.getId().equals(entryId));
        groupOrderRepository.save(group);
    }

    @Transactional
    public Order submit(String code, Long organizerId, PaymentMethod paymentMethod) {
        GroupOrder group = requireByCode(code);
        if (!group.getOrganizer().getId().equals(organizerId)) {
            throw new BusinessException("Only the organiser can submit this group order.");
        }
        if (group.getStatus() != GroupOrder.Status.OPEN) {
            throw new BusinessException("This group order has already been submitted or cancelled.");
        }
        if (group.getEntries().isEmpty()) {
            throw new BusinessException("Add at least one item before submitting the group order.");
        }

        List<PlaceOrderCommand.Line> lines = group.getEntries().stream()
                .map(e -> new PlaceOrderCommand.Line(e.getProduct().getId(), e.getQuantity()))
                .toList();
        Users org = group.getOrganizer();
        LocalDate date = group.getDeliveryDate().isBefore(LocalDate.now(clock)) ? LocalDate.now(clock) : group.getDeliveryDate();

        String note = "Community group order \"" + group.getTitle() + "\" (" + group.getHouseholdCount() + " households).";
        Order order = orderService.placeOrder(new PlaceOrderCommand(
                group.getSupplier().getId(), lines, group.getZone().getId(),
                group.getLandmark(), group.getAddressDetails(), group.getGhanaPostGps(),
                null, null, date, group.getTimeSlot(),
                org.getFullName(), org.getContact(), org.getEmail(),
                paymentMethod == null ? PaymentMethod.CASH_ON_DELIVERY : paymentMethod,
                note, org.getId(), null, group.getId(), true));

        group.setStatus(GroupOrder.Status.SUBMITTED);
        group.setOrder(order);
        groupOrderRepository.save(group);

        // Notify each neighbour (except organiser who already received the order notification)
        Map<String, HouseholdShare> shares = breakdown(group);
        for (HouseholdShare share : shares.values()) {
            if (share.phone().equals(org.getContact())) continue;
            notifications.sms(null, share.phone(),
                    "AquaFlow: Group order \"" + group.getTitle() + "\" submitted (Ref " + order.getReference()
                            + "). Your share: " + fmt.money(share.total()) + " (includes " + fmt.money(share.deliveryShare())
                            + " split delivery). Pay " + org.getFirstName() + ".", order);
        }
        return order;
    }

    @Transactional
    public void cancel(String code, Long organizerId) {
        GroupOrder group = requireByCode(code);
        if (!group.getOrganizer().getId().equals(organizerId)) {
            throw new BusinessException("Only the organiser can cancel this group order.");
        }
        if (group.getStatus() != GroupOrder.Status.OPEN) {
            throw new BusinessException("This group order is already closed.");
        }
        group.setStatus(GroupOrder.Status.CANCELLED);
        groupOrderRepository.save(group);
    }

    /** Per-household subtotal + evenly split delivery fee. */
    public Map<String, HouseholdShare> breakdown(GroupOrder group) {
        Map<String, BigDecimal> subtotals = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (GroupOrderEntry e : group.getEntries()) {
            BigDecimal line = e.getProduct().getUnitPrice().multiply(BigDecimal.valueOf(e.getQuantity())).setScale(2, RoundingMode.HALF_UP);
            subtotals.merge(e.getParticipantPhone(), line, BigDecimal::add);
            names.putIfAbsent(e.getParticipantPhone(), e.getParticipantName());
        }
        int households = subtotals.size();
        BigDecimal zoneFee = group.getZone() == null ? BigDecimal.ZERO : group.getZone().getDeliveryFee();
        BigDecimal splitFee = households == 0 ? BigDecimal.ZERO
                : zoneFee.divide(BigDecimal.valueOf(households), 2, RoundingMode.HALF_UP);

        Map<String, HouseholdShare> result = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> entry : subtotals.entrySet()) {
            String phone = entry.getKey();
            BigDecimal sub = entry.getValue();
            result.put(phone, new HouseholdShare(names.get(phone), phone, sub, splitFee, sub.add(splitFee)));
        }
        return result;
    }

    public record HouseholdShare(String name, String phone, BigDecimal itemsTotal, BigDecimal deliveryShare, BigDecimal total) {}

    private String generateCode() {
        for (int i = 0; i < 10; i++) {
            String code = "GRP-" + Codes.random(5);
            if (!groupOrderRepository.existsByCode(code)) return code;
        }
        return "GRP-" + Codes.random(7);
    }
}
