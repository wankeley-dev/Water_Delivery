package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.notifications.NotificationService;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.util.GhanaPostGps;
import com.example.Learn.WaterDeliveryApp.util.NotFoundException;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class SubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);

    private final SubscriptionRepository subscriptionRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final OrderService orderService;
    private final NotificationService notifications;
    private final TransactionTemplate txTemplate;
    private final Clock clock;

    public SubscriptionService(SubscriptionRepository subscriptionRepository, UserRepository userRepository,
                               ProductRepository productRepository, DeliveryZoneRepository zoneRepository,
                               OrderService orderService, NotificationService notifications,
                               TransactionTemplate txTemplate, Clock clock) {
        this.subscriptionRepository = subscriptionRepository;
        this.userRepository = userRepository;
        this.productRepository = productRepository;
        this.zoneRepository = zoneRepository;
        this.orderService = orderService;
        this.notifications = notifications;
        this.txTemplate = txTemplate;
        this.clock = clock;
    }

    @Transactional
    public Subscription create(Long customerId, Long productId, int quantity, Subscription.Frequency frequency,
                               LocalDate firstDate, String timeSlot, Long zoneId, String landmark,
                               String addressDetails, String ghanaPostGps, String contactName, String contactPhone) {
        if (quantity < 1 || quantity > 100) throw new BusinessException("Choose a quantity between 1 and 100.");
        Users customer = userRepository.findById(customerId).orElseThrow(() -> new NotFoundException("Account not found"));
        Product product = productRepository.findById(productId)
                .filter(Product::isActive)
                .orElseThrow(() -> new BusinessException("Selected water product is not available."));
        Supplier supplier = product.getSupplier();
        if (!supplier.isApproved()) throw new BusinessException("This supplier is not active.");
        DeliveryZone zone = zoneRepository.findById(zoneId)
                .filter(DeliveryZone::isActive)
                .orElseThrow(() -> new BusinessException("Choose a valid delivery area."));
        if (!supplier.servesZone(zone)) {
            throw new BusinessException(supplier.getName() + " does not deliver to " + zone.getName() + ".");
        }
        String phone = PhoneNumbers.normalize(contactPhone)
                .orElseThrow(() -> new BusinessException("Enter a valid Ghana mobile number."));
        if (landmark == null || landmark.isBlank()) throw new BusinessException("Please enter a landmark.");
        if (contactName == null || contactName.isBlank()) throw new BusinessException("Please enter a contact name.");

        String gps = null;
        if (ghanaPostGps != null && !ghanaPostGps.isBlank()) {
            gps = GhanaPostGps.normalize(ghanaPostGps)
                    .orElseThrow(() -> new BusinessException("GhanaPost GPS should look like GA-183-8164."));
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate next = firstDate == null ? today.plusDays(1) : firstDate;
        if (next.isBefore(today)) throw new BusinessException("First delivery date cannot be in the past.");
        DeliverySlot slot = DeliverySlot.fromCode(timeSlot).orElse(DeliverySlot.MORNING);
        if (slot == DeliverySlot.ASAP) slot = DeliverySlot.MORNING;

        Subscription sub = new Subscription();
        sub.setCustomer(customer);
        sub.setSupplier(supplier);
        sub.setProduct(product);
        sub.setQuantity(quantity);
        sub.setFrequency(frequency == null ? Subscription.Frequency.WEEKLY : frequency);
        sub.setNextDeliveryDate(next);
        sub.setTimeSlot(slot.getCode());
        sub.setZone(zone);
        sub.setLandmark(landmark.trim());
        sub.setAddressDetails(addressDetails == null || addressDetails.isBlank() ? null : addressDetails.trim());
        sub.setGhanaPostGps(gps);
        sub.setContactName(contactName.trim());
        sub.setContactPhone(phone);
        sub.setStatus(Subscription.Status.ACTIVE);
        sub.setCreatedAt(LocalDateTime.now(clock));
        return subscriptionRepository.save(sub);
    }

    @Transactional(readOnly = true)
    public List<Subscription> forCustomer(Long customerId) {
        Users user = userRepository.findById(customerId).orElseThrow(() -> new NotFoundException("Account not found"));
        return subscriptionRepository.findByCustomerOrderByCreatedAtDesc(user);
    }

    @Transactional
    public void setStatus(Long customerId, Long subId, Subscription.Status status) {
        Users user = userRepository.findById(customerId).orElseThrow(() -> new NotFoundException("Account not found"));
        Subscription sub = subscriptionRepository.findByIdAndCustomer(subId, user)
                .orElseThrow(() -> new NotFoundException("Subscription not found"));
        if (sub.getStatus() == Subscription.Status.CANCELLED) {
            throw new BusinessException("Cancelled subscriptions cannot be resumed. Create a new one instead.");
        }
        sub.setStatus(status);
        if (status == Subscription.Status.ACTIVE && sub.getNextDeliveryDate().isBefore(LocalDate.now(clock))) {
            sub.setNextDeliveryDate(LocalDate.now(clock).plusDays(1));
        }
        subscriptionRepository.save(sub);
    }

    @Transactional
    public void skipNext(Long customerId, Long subId) {
        Users user = userRepository.findById(customerId).orElseThrow(() -> new NotFoundException("Account not found"));
        Subscription sub = subscriptionRepository.findByIdAndCustomer(subId, user)
                .orElseThrow(() -> new NotFoundException("Subscription not found"));
        if (sub.getStatus() != Subscription.Status.ACTIVE) {
            throw new BusinessException("Only active subscriptions can be skipped.");
        }
        sub.setNextDeliveryDate(sub.getFrequency().next(sub.getNextDeliveryDate()));
        subscriptionRepository.save(sub);
    }

    /** Runs every morning at 06:00 Accra time to create orders due today. */
    @Scheduled(cron = "0 0 6 * * *", zone = "Africa/Accra")
    public void processDueSubscriptions() {
        runDue(LocalDate.now(clock));
    }

    public int runDue(LocalDate date) {
        List<Long> ids = subscriptionRepository.findDueIds(Subscription.Status.ACTIVE, date);
        int created = 0;
        for (Long id : ids) {
            Boolean ok = txTemplate.execute(status -> processSingle(id, date));
            if (Boolean.TRUE.equals(ok)) created++;
        }
        return created;
    }

    @Transactional
    public boolean processSingle(Long subscriptionId, LocalDate today) {
        Subscription sub = subscriptionRepository.findById(subscriptionId).orElse(null);
        if (sub == null || sub.getStatus() != Subscription.Status.ACTIVE || sub.getNextDeliveryDate().isAfter(today)) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        sub.setLastRunAt(now);
        try {
            PlaceOrderCommand cmd = new PlaceOrderCommand(
                    sub.getSupplier().getId(),
                    List.of(new PlaceOrderCommand.Line(sub.getProduct().getId(), sub.getQuantity())),
                    sub.getZone().getId(),
                    sub.getLandmark(),
                    sub.getAddressDetails(),
                    sub.getGhanaPostGps(),
                    null, null,
                    today,
                    sub.getTimeSlot(),
                    sub.getContactName(),
                    sub.getContactPhone(),
                    sub.getCustomer().getEmail(),
                    PaymentMethod.CASH_ON_DELIVERY,
                    "Scheduled " + sub.getFrequency().getLabel().toLowerCase() + " delivery",
                    sub.getCustomer().getId(),
                    sub.getId(),
                    null,
                    true);
            Order order = orderService.placeOrder(cmd);
            sub.setLastOrderId(order.getId());
            sub.setLastRunMessage("Created order " + order.getReference());
            sub.setNextDeliveryDate(sub.getFrequency().next(today));
            subscriptionRepository.save(sub);
            return true;
        } catch (BusinessException e) {
            // Advance schedule to avoid tight retry loops and tell the customer why it couldn't run
            log.warn("Subscription {} could not run: {}", sub.getId(), e.getMessage());
            sub.setLastRunMessage("Skipped: " + e.getMessage());
            sub.setNextDeliveryDate(sub.getFrequency().next(today));
            subscriptionRepository.save(sub);
            notifications.notifyUser(sub.getCustomer(),
                    "Your scheduled delivery of " + sub.getProduct().getName() + " could not be placed today: " + e.getMessage(),
                    null, true);
            return false;
        }
    }
}
