package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.Services.OrderService;
import com.example.Learn.WaterDeliveryApp.Services.SupplierService;
import com.example.Learn.WaterDeliveryApp.Services.UserService;
import com.example.Learn.WaterDeliveryApp.notifications.NotificationService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.util.GhanaPostGps;
import com.example.Learn.WaterDeliveryApp.web.Cart;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Controller
public class CustomerController {

    private final UserService userService;
    private final SupplierService supplierService;
    private final OrderService orderService;
    private final NotificationService notificationService;
    private final SupplierRepository supplierRepository;
    private final OrderRepository orderRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final SavedAddressRepository addressRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final Clock clock;

    public CustomerController(UserService userService, SupplierService supplierService, OrderService orderService,
                              NotificationService notificationService, SupplierRepository supplierRepository,
                              OrderRepository orderRepository, DeliveryZoneRepository zoneRepository,
                              SavedAddressRepository addressRepository, SubscriptionRepository subscriptionRepository,
                              Clock clock) {
        this.userService = userService;
        this.supplierService = supplierService;
        this.orderService = orderService;
        this.notificationService = notificationService;
        this.supplierRepository = supplierRepository;
        this.orderRepository = orderRepository;
        this.zoneRepository = zoneRepository;
        this.addressRepository = addressRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.clock = clock;
    }

    @GetMapping("/customer-dashboard")
    @Transactional(readOnly = true)
    public String dashboard(@RequestParam(required = false) Long zoneId,
                            @RequestParam(required = false) String q,
                            @AuthenticationPrincipal AppUserPrincipal principal,
                            Model model) {
        Users user = userService.require(principal.getId());
        List<Order> activeOrders = orderRepository.findByConsumerAndOrderStatusInOrderByOrderDateDesc(
                user, List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.OUT_FOR_DELIVERY));
        Order lastOrder = orderRepository.findFirstByConsumerOrderByOrderDateDesc(user).orElse(null);

        Supplier preferredSupplier = user.getPreferredSupplierId() == null ? null
                : supplierRepository.findById(user.getPreferredSupplierId()).orElse(null);

        model.addAttribute("user", user);
        model.addAttribute("preferredSupplier", preferredSupplier);
        model.addAttribute("activeOrders", activeOrders);
        model.addAttribute("lastOrder", lastOrder);
        model.addAttribute("subscriptionsCount", subscriptionRepository.findByCustomerOrderByCreatedAtDesc(user)
                .stream().filter(s -> s.getStatus() == Subscription.Status.ACTIVE).count());
        model.addAttribute("zones", zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc());
        model.addAttribute("selectedZoneId", zoneId);
        model.addAttribute("query", q);
        model.addAttribute("suppliers", supplierService.browse(zoneId, q, false));
        return "customer-dashboard";
    }

    @GetMapping("/orders/my-orders")
    @Transactional(readOnly = true)
    public String orderHistory(@RequestParam(required = false) String status,
                               @AuthenticationPrincipal AppUserPrincipal principal,
                               Model model) {
        Users user = userService.require(principal.getId());
        List<Order> orders;
        if (status == null || status.isBlank()) {
            orders = orderRepository.findByConsumerOrderByOrderDateDesc(user);
        } else {
            try {
                OrderStatus st = OrderStatus.valueOf(status.trim().toUpperCase());
                orders = orderRepository.findByConsumerAndOrderStatusOrderByOrderDateDesc(user, st);
            } catch (IllegalArgumentException e) {
                orders = orderRepository.findByConsumerOrderByOrderDateDesc(user);
                status = "";
            }
        }
        model.addAttribute("orders", orders);
        model.addAttribute("selectedStatus", status == null ? "" : status.toUpperCase());
        model.addAttribute("statuses", OrderStatus.values());
        return "order-history";
    }

    /** Preserved v1 URL: redirects to the user's latest order tracking page. */
    @GetMapping("/orders/success")
    @Transactional(readOnly = true)
    public String legacySuccess(@AuthenticationPrincipal AppUserPrincipal principal) {
        Users user = userService.require(principal.getId());
        return orderRepository.findFirstByConsumerOrderByOrderDateDesc(user)
                .filter(o -> o.getReference() != null)
                .map(o -> "redirect:/track/" + o.getReference())
                .orElse("redirect:/orders/my-orders");
    }

    /** One-click reorder: refills the shopping cart with the same items and opens checkout. */
    @PostMapping("/orders/{id}/reorder")
    @Transactional(readOnly = true)
    public String reorder(@PathVariable Long id,
                          @AuthenticationPrincipal AppUserPrincipal principal,
                          HttpSession session,
                          RedirectAttributes ra) {
        Order order = orderService.require(id);
        if (order.getConsumer() == null || !order.getConsumer().getId().equals(principal.getId())) {
            ra.addFlashAttribute("error", "Order not found.");
            return "redirect:/orders/my-orders";
        }
        if (order.isLegacy()) {
            ra.addFlashAttribute("error", "Please pick your water packs from " + order.getSupplier().getName() + ".");
            return "redirect:/suppliers/" + order.getSupplier().getId();
        }
        if (!order.getSupplier().isAvailable() || !order.getSupplier().isApproved()) {
            ra.addFlashAttribute("error", order.getSupplier().getName() + " is currently offline.");
            return "redirect:/customer-dashboard";
        }
        Cart cart = CartAndCheckoutController.getOrCreateCart(session);
        cart.clear();
        int added = 0;
        for (OrderItem item : order.getItems()) {
            Product p = item.getProduct();
            if (p != null && p.isActive() && !p.isOutOfStock()) {
                cart.add(order.getSupplier().getId(), p.getId(), item.getQuantity(), p.getMaxOrderQuantity());
                added++;
            }
        }
        if (added == 0) {
            ra.addFlashAttribute("error", "Those items are no longer in stock. Please browse the supplier's catalogue.");
            return "redirect:/suppliers/" + order.getSupplier().getId();
        }
        ra.addFlashAttribute("success", "Previous order loaded into your cart. Review and confirm below.");
        return "redirect:/checkout";
    }

    @GetMapping("/account")
    @Transactional(readOnly = true)
    public String account(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        Users user = userService.require(principal.getId());
        model.addAttribute("user", user);
        model.addAttribute("addresses", addressRepository.findByUserOrderByCreatedAtDesc(user));
        model.addAttribute("zones", zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc());
        model.addAttribute("suppliers", supplierRepository.findListed());
        model.addAttribute("slots", DeliverySlot.values());
        model.addAttribute("notifications", notificationService.inbox(user));
        model.addAttribute("currentMonth", YearMonth.now(clock).toString());
        return "account";
    }

    @GetMapping("/profile/edit")
    public String legacyProfileEdit() {
        return "redirect:/account";
    }

    @PostMapping("/profile/update")
    public String updatePreferences(@RequestParam(required = false) Long preferredSupplierId,
                                    @RequestParam(required = false) String preferredDeliveryTime,
                                    @AuthenticationPrincipal AppUserPrincipal principal,
                                    RedirectAttributes ra) {
        userService.updatePreferences(principal.getId(), preferredSupplierId, preferredDeliveryTime);
        ra.addFlashAttribute("success", "Delivery preferences saved.");
        return "redirect:/account";
    }

    @PostMapping("/account/profile")
    public String updateProfile(@RequestParam String fullName,
                                @RequestParam String phone,
                                @RequestParam(required = false) String email,
                                @RequestParam(required = false) String businessName,
                                @AuthenticationPrincipal AppUserPrincipal principal,
                                RedirectAttributes ra) {
        try {
            userService.updateProfile(principal.getId(), fullName, phone, email, businessName);
            ra.addFlashAttribute("success", "Profile updated.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/account";
    }

    @PostMapping("/account/password")
    public String changePassword(@RequestParam String currentPassword,
                                 @RequestParam String newPassword,
                                 @AuthenticationPrincipal AppUserPrincipal principal,
                                 RedirectAttributes ra) {
        try {
            userService.changePassword(principal.getId(), currentPassword, newPassword);
            ra.addFlashAttribute("success", "Password changed.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/account";
    }

    @PostMapping("/account/addresses")
    @Transactional
    public String addAddress(@RequestParam String label,
                             @RequestParam Long zoneId,
                             @RequestParam String landmark,
                             @RequestParam(required = false) String addressDetails,
                             @RequestParam(required = false) String ghanaPostGps,
                             @AuthenticationPrincipal AppUserPrincipal principal,
                             RedirectAttributes ra) {
        if (label == null || label.isBlank() || landmark == null || landmark.isBlank()) {
            ra.addFlashAttribute("error", "Please enter a label and landmark.");
            return "redirect:/account";
        }
        DeliveryZone zone = zoneRepository.findById(zoneId).orElse(null);
        if (zone == null) {
            ra.addFlashAttribute("error", "Choose a valid area.");
            return "redirect:/account";
        }
        String gps = null;
        if (ghanaPostGps != null && !ghanaPostGps.isBlank()) {
            gps = GhanaPostGps.normalize(ghanaPostGps).orElse(null);
            if (gps == null) {
                ra.addFlashAttribute("error", "GhanaPost GPS should look like GA-183-8164.");
                return "redirect:/account";
            }
        }
        Users user = userService.require(principal.getId());
        SavedAddress addr = new SavedAddress();
        addr.setUser(user);
        addr.setLabel(label.trim());
        addr.setZone(zone);
        addr.setLandmark(landmark.trim());
        addr.setAddressDetails(addressDetails == null || addressDetails.isBlank() ? null : addressDetails.trim());
        addr.setGhanaPostGps(gps);
        addr.setCreatedAt(LocalDateTime.now(clock));
        addressRepository.save(addr);
        ra.addFlashAttribute("success", "Saved address \"" + addr.getLabel() + "\".");
        return "redirect:/account";
    }

    @PostMapping("/account/addresses/{id}/delete")
    @Transactional
    public String deleteAddress(@PathVariable Long id,
                                @AuthenticationPrincipal AppUserPrincipal principal,
                                RedirectAttributes ra) {
        Users user = userService.require(principal.getId());
        addressRepository.findByIdAndUser(id, user).ifPresent(addressRepository::delete);
        ra.addFlashAttribute("success", "Address removed.");
        return "redirect:/account";
    }

    @PostMapping("/account/notifications/read")
    public String markNotificationsRead(@AuthenticationPrincipal AppUserPrincipal principal) {
        Users user = userService.require(principal.getId());
        notificationService.markAllRead(user);
        return "redirect:/account#notifications";
    }

    /** Printable monthly statement for business & household accounts. */
    @GetMapping("/account/statement")
    @Transactional(readOnly = true)
    public String statement(@RequestParam(required = false) String month,
                            @AuthenticationPrincipal AppUserPrincipal principal,
                            Model model) {
        Users user = userService.require(principal.getId());
        YearMonth ym;
        try {
            ym = (month == null || month.isBlank()) ? YearMonth.now(clock) : YearMonth.parse(month);
        } catch (Exception e) {
            ym = YearMonth.now(clock);
        }
        List<Order> orders = orderRepository.findForStatement(user,
                ym.atDay(1).atStartOfDay(), ym.plusMonths(1).atDay(1).atStartOfDay());
        BigDecimal total = orders.stream()
                .filter(o -> o.getOrderStatus() != OrderStatus.CANCELLED)
                .map(Order::getGrandTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = orders.stream()
                .filter(Order::isPaid)
                .map(Order::getGrandTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        model.addAttribute("user", user);
        model.addAttribute("month", ym.toString());
        model.addAttribute("orders", orders);
        model.addAttribute("total", total);
        model.addAttribute("paid", paid);
        return "statement";
    }
}
