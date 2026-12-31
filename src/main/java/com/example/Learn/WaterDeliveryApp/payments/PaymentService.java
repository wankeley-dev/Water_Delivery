package com.example.Learn.WaterDeliveryApp.payments;

import com.example.Learn.WaterDeliveryApp.Entity.Order;
import com.example.Learn.WaterDeliveryApp.Entity.OrderEvent;
import com.example.Learn.WaterDeliveryApp.Entity.OrderStatus;
import com.example.Learn.WaterDeliveryApp.Entity.PaymentMethod;
import com.example.Learn.WaterDeliveryApp.Entity.PaymentStatus;
import com.example.Learn.WaterDeliveryApp.Repository.OrderRepository;
import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import com.example.Learn.WaterDeliveryApp.notifications.NotificationService;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.util.Fmt;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaystackClient paystack;
    private final OrderRepository orderRepository;
    private final NotificationService notifications;
    private final AppProperties props;
    private final ObjectMapper mapper;
    private final Fmt fmt;
    private final Clock clock;

    public PaymentService(PaystackClient paystack, OrderRepository orderRepository,
                          NotificationService notifications, AppProperties props,
                          ObjectMapper mapper, Fmt fmt, Clock clock) {
        this.paystack = paystack;
        this.orderRepository = orderRepository;
        this.notifications = notifications;
        this.props = props;
        this.mapper = mapper;
        this.fmt = fmt;
        this.clock = clock;
    }

    public boolean mobileMoneyEnabled() {
        return paystack.isEnabled();
    }

    /**
     * Starts a Paystack Mobile Money / card payment for an unpaid Mobile Money order.
     * Returns the hosted checkout URL to redirect the customer to.
     */
    @Transactional
    public String startMobileMoneyPayment(Order order, String callbackBaseUrl) {
        if (!paystack.isEnabled()) {
            throw new BusinessException("Mobile Money checkout is not configured yet. Please pay cash on delivery.");
        }
        if (order.getOrderStatus() == OrderStatus.CANCELLED) {
            throw new BusinessException("This order has been cancelled.");
        }
        if (order.isPaid()) {
            throw new BusinessException("This order is already paid.");
        }
        if (order.getPaymentMethodOrDefault() != PaymentMethod.MOBILE_MONEY) {
            throw new BusinessException("This order is set to Cash on Delivery.");
        }

        String email = resolvePayerEmail(order);
        long pesewas = toPesewas(order.getGrandTotal());
        if (pesewas <= 0) {
            throw new BusinessException("Order amount must be greater than zero.");
        }

        int attempt = (order.getPaymentAttempts() == null ? 0 : order.getPaymentAttempts()) + 1;
        String payRef = order.getReference() + "-P" + attempt;
        String base = props.hasPublicBaseUrl() ? props.baseUrl() : callbackBaseUrl;
        String callbackUrl = base + "/payments/paystack/callback";

        PaystackClient.InitResult init = paystack.initialize(email, pesewas, payRef, callbackUrl, order.getReference());
        order.setPaymentAttempts(attempt);
        order.setPaymentReference(init.reference());
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setUpdatedAt(LocalDateTime.now(clock));
        orderRepository.save(order);
        return init.authorizationUrl();
    }

    /** Called when Paystack redirects the customer back to /payments/paystack/callback?reference=... */
    @Transactional
    public Order verifyCallback(String paymentReference) {
        if (paymentReference == null || paymentReference.isBlank()) {
            throw new BusinessException("Missing payment reference.");
        }
        Order order = orderRepository.findByPaymentReference(paymentReference)
                .orElseThrow(() -> new BusinessException("We could not find an order for that payment reference."));
        if (order.isPaid()) {
            return order;
        }
        PaystackClient.VerifyResult result = paystack.verify(paymentReference);
        reconcile(order, result, "Paystack verification");
        return orderRepository.save(order);
    }

    /** Called by Paystack server-to-server webhook. Verifies HMAC-SHA512 before trusting payload. */
    @Transactional
    public boolean handleWebhook(byte[] rawBody, String signatureHeader) {
        if (!paystack.isValidSignature(rawBody, signatureHeader)) {
            log.warn("Rejected Paystack webhook with invalid signature.");
            return false;
        }
        try {
            JsonNode root = mapper.readTree(rawBody);
            String event = root.path("event").asText("");
            if (!"charge.success".equals(event) && !"charge.failed".equals(event)) {
                return true; // Acknowledge unhandled event types
            }
            JsonNode data = root.path("data");
            String reference = data.path("reference").asText("");
            if (reference.isBlank()) return true;

            orderRepository.findByPaymentReference(reference).ifPresent(order -> {
                if (order.isPaid()) return;
                PaystackClient.VerifyResult vr = new PaystackClient.VerifyResult(
                        data.path("status").asText(""),
                        data.path("amount").asLong(0),
                        data.path("currency").asText(""),
                        data.path("channel").asText(""),
                        data.path("gateway_response").asText(""));
                reconcile(order, vr, "Paystack webhook");
                orderRepository.save(order);
            });
            return true;
        } catch (Exception e) {
            log.error("Failed to parse Paystack webhook", e);
            return false;
        }
    }

    private void reconcile(Order order, PaystackClient.VerifyResult result, String source) {
        long expectedPesewas = toPesewas(order.getGrandTotal());
        LocalDateTime now = LocalDateTime.now(clock);

        if (result.isSuccess()) {
            if (!"GHS".equalsIgnoreCase(result.currency()) || result.amountPesewas() < expectedPesewas) {
                log.error("Payment mismatch for order {}: expected {} GHS pesewas, got {} {}",
                        order.getReference(), expectedPesewas, result.amountPesewas(), result.currency());
                order.setPaymentStatus(PaymentStatus.FAILED);
                order.addEvent(new OrderEvent(null, "Payment amount mismatch detected; please contact support.", source, now));
                return;
            }
            order.setPaymentStatus(PaymentStatus.PAID);
            order.setPaidAt(now);
            order.setUpdatedAt(now);
            order.addEvent(new OrderEvent(null,
                    "Mobile Money payment of " + fmt.money(order.getGrandTotal()) + " confirmed.", source, now));
            String msg = "AquaFlow: Payment of " + fmt.money(order.getGrandTotal())
                    + " received for order " + order.getReference() + ".";
            if (order.getConsumer() != null) {
                notifications.notifyUser(order.getConsumer(), msg, order, true);
            } else {
                notifications.sms(null, order.getCustomerPhone(), msg, order);
            }
        } else if (result.isPending()) {
            order.setPaymentStatus(PaymentStatus.PENDING);
        } else {
            order.setPaymentStatus(PaymentStatus.FAILED);
            order.setUpdatedAt(now);
            order.addEvent(new OrderEvent(null, "Mobile Money payment did not complete (" + result.gatewayResponse() + "). You can retry or switch to Cash on Delivery.", source, now));
        }
    }

    private String resolvePayerEmail(Order order) {
        if (order.getContactEmail() != null && !order.getContactEmail().isBlank()) {
            return order.getContactEmail().trim();
        }
        if (order.getConsumer() != null && order.getConsumer().getEmail() != null && !order.getConsumer().getEmail().isBlank()) {
            return order.getConsumer().getEmail().trim();
        }
        String domain = props.payments().paystack().fallbackEmailDomain();
        if (domain != null && !domain.isBlank()) {
            String digits = PhoneNumbers.international(order.getCustomerPhone());
            return (digits.isEmpty() ? "customer" : digits) + "@" + domain.trim();
        }
        throw new BusinessException("Please enter an e-mail address for your Mobile Money receipt, or choose Cash on Delivery.");
    }

    public static long toPesewas(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }
}
