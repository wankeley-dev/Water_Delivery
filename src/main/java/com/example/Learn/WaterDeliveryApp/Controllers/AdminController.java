package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.Services.*;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private final AnalyticsService analyticsService;
    private final OrderService orderService;
    private final SupplierService supplierService;
    private final UserService userService;
    private final OrderRepository orderRepository;
    private final SupplierRepository supplierRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final Clock clock;

    public AdminController(AnalyticsService analyticsService, OrderService orderService,
                           SupplierService supplierService, UserService userService,
                           OrderRepository orderRepository, SupplierRepository supplierRepository,
                           DeliveryZoneRepository zoneRepository, UserRepository userRepository,
                           NotificationRepository notificationRepository, Clock clock) {
        this.analyticsService = analyticsService;
        this.orderService = orderService;
        this.supplierService = supplierService;
        this.userService = userService;
        this.orderRepository = orderRepository;
        this.supplierRepository = supplierRepository;
        this.zoneRepository = zoneRepository;
        this.userRepository = userRepository;
        this.notificationRepository = notificationRepository;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public String dashboard(@RequestParam(defaultValue = "30") int days, Model model) {
        model.addAttribute("metrics", analyticsService.compute(null, days));
        model.addAttribute("refundOrders", orderRepository.findByPaymentStatusOrderByOrderDateDesc(PaymentStatus.REFUND_DUE));
        model.addAttribute("pendingSuppliers", supplierRepository.findAwaitingApproval());
        return "admin/dashboard";
    }

    @GetMapping("/orders")
    @Transactional(readOnly = true)
    public String orders(@RequestParam(required = false) String status,
                         @RequestParam(required = false) Long supplierId,
                         @RequestParam(required = false) String q,
                         @RequestParam(defaultValue = "30") int days,
                         @RequestParam(defaultValue = "0") int page,
                         Model model) {
        OrderStatus st = null;
        if (status != null && !status.isBlank()) {
            try { st = OrderStatus.valueOf(status.trim().toUpperCase()); } catch (IllegalArgumentException ignored) {}
        }
        String query = (q == null || q.isBlank()) ? null : "%" + q.trim().toLowerCase() + "%";
        LocalDate today = LocalDate.now(clock);
        LocalDateTime from = today.minusDays(Math.max(1, Math.min(365, days))).atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();

        Page<Order> orderPage = orderRepository.adminSearch(st, supplierId, from, to, query, PageRequest.of(Math.max(0, page), 25));
        model.addAttribute("orders", orderPage.getContent());
        model.addAttribute("page", orderPage);
        model.addAttribute("statuses", OrderStatus.values());
        model.addAttribute("suppliers", supplierRepository.findAllByOrderByNameAsc());
        model.addAttribute("selectedStatus", status == null ? "" : status);
        model.addAttribute("selectedSupplierId", supplierId);
        model.addAttribute("q", q);
        model.addAttribute("days", days);
        return "admin/orders";
    }

    @PostMapping("/orders/{id}/cancel")
    public String cancelOrder(@PathVariable Long id,
                              @RequestParam(required = false) String reason,
                              @AuthenticationPrincipal AppUserPrincipal principal,
                              RedirectAttributes ra) {
        try {
            orderService.cancelByAdmin(id, principal.getFullName(), reason);
            ra.addFlashAttribute("success", "Order cancelled.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/orders";
    }

    @PostMapping("/orders/{id}/refund")
    public String markRefunded(@PathVariable Long id,
                               @AuthenticationPrincipal AppUserPrincipal principal,
                               RedirectAttributes ra) {
        try {
            orderService.markRefunded(id, principal.getFullName());
            ra.addFlashAttribute("success", "Refund marked as completed.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin";
    }

    @GetMapping("/suppliers")
    @Transactional(readOnly = true)
    public String suppliers(Model model) {
        model.addAttribute("suppliers", supplierRepository.findAllByOrderByNameAsc());
        return "admin/suppliers";
    }

    @PostMapping("/suppliers/{id}/approve")
    public String approveSupplier(@PathVariable Long id,
                                  @RequestParam boolean approved,
                                  RedirectAttributes ra) {
        supplierService.setApproved(id, approved);
        ra.addFlashAttribute("success", approved ? "Supplier approved." : "Supplier suspended.");
        return "redirect:/admin/suppliers";
    }

    @GetMapping("/zones")
    @Transactional(readOnly = true)
    public String zones(Model model) {
        model.addAttribute("zones", zoneRepository.findAllByOrderBySortOrderAscNameAsc());
        return "admin/zones";
    }

    @PostMapping("/zones/save")
    @Transactional
    public String saveZone(@RequestParam(required = false) Long id,
                           @RequestParam String name,
                           @RequestParam(required = false) String description,
                           @RequestParam BigDecimal deliveryFee,
                           @RequestParam(defaultValue = "100") int sortOrder,
                           @RequestParam(defaultValue = "false") boolean active,
                           RedirectAttributes ra) {
        if (name == null || name.isBlank()) {
            ra.addFlashAttribute("error", "Zone name is required.");
            return "redirect:/admin/zones";
        }
        if (deliveryFee == null || deliveryFee.compareTo(BigDecimal.ZERO) < 0) {
            ra.addFlashAttribute("error", "Delivery fee cannot be negative.");
            return "redirect:/admin/zones";
        }
        DeliveryZone zone = id != null ? zoneRepository.findById(id).orElse(new DeliveryZone()) : new DeliveryZone();
        if (zone.getId() == null && zoneRepository.existsByNameIgnoreCase(name.trim())) {
            ra.addFlashAttribute("error", "A delivery zone with that name already exists.");
            return "redirect:/admin/zones";
        }
        zone.setName(name.trim());
        zone.setDescription(description == null ? null : description.trim());
        zone.setDeliveryFee(deliveryFee.setScale(2, RoundingMode.HALF_UP));
        zone.setSortOrder(sortOrder);
        zone.setActive(active);
        zoneRepository.save(zone);
        ra.addFlashAttribute("success", "Delivery zone \"" + zone.getName() + "\" saved.");
        return "redirect:/admin/zones";
    }

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public String users(@RequestParam(required = false) String role,
                        @RequestParam(required = false) String q,
                        @RequestParam(defaultValue = "0") int page,
                        Model model) {
        Role r = null;
        if (role != null && !role.isBlank()) {
            try { r = Role.valueOf(role.trim().toUpperCase()); } catch (IllegalArgumentException ignored) {}
        }
        String query = (q == null || q.isBlank()) ? null : "%" + q.trim().toLowerCase() + "%";
        Page<Users> userPage = userRepository.search(r, query, PageRequest.of(Math.max(0, page), 25));
        model.addAttribute("users", userPage.getContent());
        model.addAttribute("page", userPage);
        model.addAttribute("roles", Role.values());
        model.addAttribute("selectedRole", role == null ? "" : role);
        model.addAttribute("q", q);
        return "admin/users";
    }

    @PostMapping("/users/{id}/toggle")
    public String toggleUser(@PathVariable Long id,
                             @RequestParam boolean enabled,
                             RedirectAttributes ra) {
        try {
            userService.setEnabled(id, enabled);
            ra.addFlashAttribute("success", enabled ? "Account enabled." : "Account disabled.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users";
    }

    @GetMapping("/notifications")
    @Transactional(readOnly = true)
    public String notifications(@RequestParam(defaultValue = "0") int page, Model model) {
        Page<Notification> p = notificationRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(Math.max(0, page), 30));
        model.addAttribute("notifications", p.getContent());
        model.addAttribute("page", p);
        return "admin/notifications";
    }

    /** Real CSV financial & operations export for Excel / accounting. */
    @GetMapping("/reports/orders.csv")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> exportCsv(@RequestParam(defaultValue = "30") int days) {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime from = today.minusDays(Math.max(1, Math.min(365, days))).atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();
        List<Order> orders = orderRepository.findInPeriod(from, to);

        StringBuilder csv = new StringBuilder();
        csv.append("Reference,Date,Supplier,Zone,Status,PaymentMethod,PaymentStatus,SubtotalGHS,DeliveryFeeGHS,DiscountGHS,TotalGHS\n");
        for (Order o : orders) {
            csv.append(csvCell(o.getReference() != null ? o.getReference() : "#" + o.getId())).append(',')
               .append(csvCell(o.getOrderDate() == null ? "" : o.getOrderDate().toString())).append(',')
               .append(csvCell(o.getSupplier() == null ? "" : o.getSupplier().getName())).append(',')
               .append(csvCell(o.getZone() == null ? "" : o.getZone().getName())).append(',')
               .append(csvCell(o.getOrderStatus().name())).append(',')
               .append(csvCell(o.getPaymentMethodOrDefault().name())).append(',')
               .append(csvCell(o.getPaymentStatus() == null ? "" : o.getPaymentStatus().name())).append(',')
               .append(o.getSubtotal() == null ? "" : o.getSubtotal()).append(',')
               .append(o.getDeliveryFee() == null ? "" : o.getDeliveryFee()).append(',')
               .append(o.getDiscount() == null ? "" : o.getDiscount()).append(',')
               .append(o.getGrandTotal()).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"aquaflow-orders-" + today + ".csv\"")
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** Guards against CSV formula injection in Excel. */
    private static String csvCell(String s) {
        if (s == null) return "";
        String clean = s.replace("\r", " ").replace("\n", " ");
        if (!clean.isEmpty() && "=+-@".indexOf(clean.charAt(0)) >= 0) {
            clean = "'" + clean;
        }
        if (clean.contains(",") || clean.contains("\"")) {
            return "\"" + clean.replace("\"", "\"\"") + "\"";
        }
        return clean;
    }
}
