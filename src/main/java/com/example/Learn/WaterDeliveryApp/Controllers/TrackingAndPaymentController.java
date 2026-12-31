package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.Order;
import com.example.Learn.WaterDeliveryApp.Entity.Role;
import com.example.Learn.WaterDeliveryApp.Services.OrderService;
import com.example.Learn.WaterDeliveryApp.payments.PaymentService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.util.NotFoundException;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class TrackingAndPaymentController {

    private final OrderService orderService;
    private final PaymentService paymentService;

    public TrackingAndPaymentController(OrderService orderService, PaymentService paymentService) {
        this.orderService = orderService;
        this.paymentService = paymentService;
    }

    @GetMapping("/track")
    public String trackLookup(@RequestParam(required = false) String ref,
                              @RequestParam(required = false) String phone,
                              Model model) {
        if (ref == null || ref.isBlank()) {
            return "track-lookup";
        }
        try {
            Order order = orderService.requireByReference(ref);
            var normalized = PhoneNumbers.normalize(phone);
            if (normalized.isEmpty() || !PhoneNumbers.lookupForms(order.getCustomerPhone()).contains(normalized.get())) {
                model.addAttribute("error", "Reference and phone number do not match any order.");
                model.addAttribute("ref", ref);
                return "track-lookup";
            }
            return "redirect:/track/" + order.getReference() + "?t=" + order.getTrackingToken();
        } catch (NotFoundException e) {
            model.addAttribute("error", "No order found with reference " + ref.trim().toUpperCase() + ".");
            model.addAttribute("ref", ref);
            return "track-lookup";
        }
    }

    @GetMapping("/track/{ref}")
    @Transactional(readOnly = true)
    public String trackOrder(@PathVariable String ref,
                             @RequestParam(value = "t", required = false) String token,
                             @AuthenticationPrincipal AppUserPrincipal principal,
                             Model model,
                             RedirectAttributes ra) {
        Order order = orderService.requireByReference(ref);
        if (!canView(order, token, principal)) {
            ra.addFlashAttribute("error", "Enter your order reference and phone number to view this order.");
            return "redirect:/track?ref=" + order.getReference();
        }
        model.addAttribute("order", order);
        model.addAttribute("token", token);
        model.addAttribute("canCancel", order.isCancellableByCustomer() && canActAsCustomer(order, token, principal));
        model.addAttribute("canPayOrSwitch", order.isAwaitingMobileMoney() && canActAsCustomer(order, token, principal));
        return "track-order";
    }

    @PostMapping("/track/{ref}/cancel")
    public String cancelOrder(@PathVariable String ref,
                              @RequestParam(value = "t", required = false) String token,
                              @RequestParam(required = false) String reason,
                              @AuthenticationPrincipal AppUserPrincipal principal,
                              RedirectAttributes ra) {
        Order order = orderService.requireByReference(ref);
        try {
            if (principal != null && order.getConsumer() != null && order.getConsumer().getId().equals(principal.getId())) {
                orderService.cancelByCustomer(order.getId(), principal.getId(), reason);
            } else {
                orderService.cancelByGuest(ref, token, reason);
            }
            ra.addFlashAttribute("success", "Order " + order.getReference() + " has been cancelled.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return redirectTrack(order, token);
    }

    @PostMapping("/track/{ref}/switch-cod")
    public String switchToCash(@PathVariable String ref,
                               @RequestParam(value = "t", required = false) String token,
                               @AuthenticationPrincipal AppUserPrincipal principal,
                               RedirectAttributes ra) {
        Order order = orderService.requireByReference(ref);
        if (!canActAsCustomer(order, token, principal)) {
            ra.addFlashAttribute("error", "Invalid tracking link.");
            return "redirect:/track";
        }
        try {
            orderService.switchToCashOnDelivery(order, order.getCustomerName());
            ra.addFlashAttribute("success", "Payment switched to Cash on Delivery.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return redirectTrack(order, token);
    }

    @PostMapping("/track/{ref}/pay")
    public String retryMobileMoney(@PathVariable String ref,
                                   @RequestParam(value = "t", required = false) String token,
                                   @AuthenticationPrincipal AppUserPrincipal principal,
                                   HttpServletRequest request,
                                   RedirectAttributes ra) {
        Order order = orderService.requireByReference(ref);
        if (!canActAsCustomer(order, token, principal)) {
            ra.addFlashAttribute("error", "Invalid tracking link.");
            return "redirect:/track";
        }
        try {
            String url = paymentService.startMobileMoneyPayment(order, CartAndCheckoutController.requestBaseUrl(request));
            return "redirect:" + url;
        } catch (RuntimeException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return redirectTrack(order, token);
        }
    }

    @GetMapping("/payments/paystack/callback")
    public String paystackCallback(@RequestParam(required = false) String reference,
                                   @RequestParam(required = false) String trxref,
                                   RedirectAttributes ra) {
        String ref = reference != null && !reference.isBlank() ? reference : trxref;
        try {
            Order order = paymentService.verifyCallback(ref);
            if (order.isPaid()) {
                ra.addFlashAttribute("success", "Mobile Money payment confirmed! Your water is being prepared.");
            } else {
                ra.addFlashAttribute("error", "Payment was not completed yet. You can try again or switch to Cash on Delivery.");
            }
            return "redirect:/track/" + order.getReference() + "?t=" + order.getTrackingToken();
        } catch (RuntimeException e) {
            ra.addFlashAttribute("error", "Could not verify payment: " + e.getMessage());
            return "redirect:/track";
        }
    }

    @PostMapping("/payments/paystack/webhook")
    @ResponseBody
    public ResponseEntity<String> paystackWebhook(@RequestBody byte[] rawBody,
                                                  @RequestHeader(value = "x-paystack-signature", required = false) String signature) {
        boolean ok = paymentService.handleWebhook(rawBody, signature);
        return ok ? ResponseEntity.ok("ok") : ResponseEntity.status(400).body("invalid");
    }

    private boolean canView(Order order, String token, AppUserPrincipal principal) {
        if (token != null && order.getTrackingToken() != null && order.getTrackingToken().equals(token)) return true;
        if (principal == null) return false;
        if (principal.getRole() == Role.ADMIN) return true;
        if (order.getConsumer() != null && order.getConsumer().getId().equals(principal.getId())) return true;
        if (order.getSupplier() != null && order.getSupplier().getUsers().getId().equals(principal.getId())) return true;
        return order.getDriver() != null && order.getDriver().getId().equals(principal.getId());
    }

    private boolean canActAsCustomer(Order order, String token, AppUserPrincipal principal) {
        if (token != null && order.getTrackingToken() != null && order.getTrackingToken().equals(token)) return true;
        return principal != null && order.getConsumer() != null && order.getConsumer().getId().equals(principal.getId());
    }

    private String redirectTrack(Order order, String token) {
        return "redirect:/track/" + order.getReference() + (token != null && !token.isBlank() ? "?t=" + token : "");
    }
}
