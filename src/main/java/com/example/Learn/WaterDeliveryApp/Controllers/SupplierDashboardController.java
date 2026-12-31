package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.Services.*;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;

@Controller
public class SupplierDashboardController {

    private final SupplierService supplierService;
    private final OrderService orderService;
    private final UserService userService;
    private final AnalyticsService analyticsService;
    private final OrderRepository orderRepository;
    private final ReviewRepository reviewRepository;
    private final UserRepository userRepository;

    public SupplierDashboardController(SupplierService supplierService, OrderService orderService,
                                       UserService userService, AnalyticsService analyticsService,
                                       OrderRepository orderRepository, ReviewRepository reviewRepository,
                                       UserRepository userRepository) {
        this.supplierService = supplierService;
        this.orderService = orderService;
        this.userService = userService;
        this.analyticsService = analyticsService;
        this.orderRepository = orderRepository;
        this.reviewRepository = reviewRepository;
        this.userRepository = userRepository;
    }

    @GetMapping("/supplier-dashboard")
    @Transactional(readOnly = true)
    public String dashboard(@RequestParam(defaultValue = "30") int days,
                            @AuthenticationPrincipal AppUserPrincipal principal,
                            Model model) {
        Supplier supplier = supplierService.requireForUser(principal.getId());
        AnalyticsService.DashboardMetrics metrics = analyticsService.compute(supplier, days);
        List<Review> recentReviews = reviewRepository.findTop5BySupplierIdOrderByCreatedAtDesc(supplier.getId());
        List<Product> products = supplierService.allProducts(supplier);

        model.addAttribute("supplier", supplier);
        model.addAttribute("metrics", metrics);
        model.addAttribute("recentReviews", recentReviews);
        model.addAttribute("productCount", products.size());
        model.addAttribute("drivers", userRepository.findByEmployerAndRoleOrderByFullNameAsc(supplier, Role.DRIVER));
        return "supplier-dashboard";
    }

    @GetMapping({"/supplier/orders", "/orders/supplier/pending-orders"})
    @Transactional(readOnly = true)
    public String orders(@RequestParam(defaultValue = "active") String filter,
                         @RequestParam(defaultValue = "0") int page,
                         @AuthenticationPrincipal AppUserPrincipal principal,
                         Model model) {
        Supplier supplier = supplierService.requireForUser(principal.getId());
        PageRequest pageable = PageRequest.of(Math.max(0, page), 20);
        Page<Order> orderPage = switch (filter.toLowerCase()) {
            case "all" -> orderRepository.findBySupplierOrderByOrderDateDesc(supplier, pageable);
            case "delivered" -> orderRepository.findBySupplierAndOrderStatusInOrderByOrderDateDesc(
                    supplier, List.of(OrderStatus.DELIVERED), pageable);
            case "cancelled" -> orderRepository.findBySupplierAndOrderStatusInOrderByOrderDateDesc(
                    supplier, List.of(OrderStatus.CANCELLED), pageable);
            default -> orderRepository.findBySupplierAndOrderStatusInOrderByOrderDateDesc(
                    supplier, List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.OUT_FOR_DELIVERY), pageable);
        };
        model.addAttribute("supplier", supplier);
        model.addAttribute("orders", orderPage.getContent());
        model.addAttribute("page", orderPage);
        model.addAttribute("filter", filter);
        model.addAttribute("drivers", userRepository.findByEmployerAndRoleOrderByFullNameAsc(supplier, Role.DRIVER)
                .stream().filter(Users::isActive).toList());
        return "supplier-orders";
    }

    @PostMapping({"/orders/confirm/{id}", "/supplier/orders/{id}/confirm"})
    public String confirm(@PathVariable Long id,
                          @AuthenticationPrincipal AppUserPrincipal principal,
                          RedirectAttributes ra) {
        try {
            orderService.confirmBySupplier(id, principal.getId());
            ra.addFlashAttribute("success", "Order confirmed.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier/orders";
    }

    @PostMapping("/supplier/orders/{id}/assign")
    public String assignDriver(@PathVariable Long id,
                               @RequestParam Long driverId,
                               @AuthenticationPrincipal AppUserPrincipal principal,
                               RedirectAttributes ra) {
        try {
            orderService.assignDriver(id, principal.getId(), driverId);
            ra.addFlashAttribute("success", "Rider assigned and notified.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier/orders";
    }

    @PostMapping({"/orders/update-status/{id}", "/supplier/orders/{id}/status"})
    public String updateStatus(@PathVariable Long id,
                               @RequestParam("orderStatus") String statusStr,
                               @RequestParam(defaultValue = "false") boolean cashCollected,
                               @AuthenticationPrincipal AppUserPrincipal principal,
                               RedirectAttributes ra) {
        try {
            OrderStatus status = OrderStatus.valueOf(statusStr.trim().toUpperCase());
            switch (status) {
                case CONFIRMED -> orderService.confirmBySupplier(id, principal.getId());
                case OUT_FOR_DELIVERY -> orderService.markOutForDelivery(id, principal.getId());
                case DELIVERED -> orderService.markDelivered(id, principal.getId(), cashCollected);
                case CANCELLED -> orderService.cancelBySupplier(id, principal.getId(), "Cancelled by supplier");
                default -> throw new BusinessException("Unsupported status transition.");
            }
            ra.addFlashAttribute("success", "Order updated to " + status.getLabel() + ".");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", "Invalid order status.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier/orders";
    }

    @PostMapping("/supplier/orders/{id}/cash")
    public String recordCash(@PathVariable Long id,
                             @AuthenticationPrincipal AppUserPrincipal principal,
                             RedirectAttributes ra) {
        try {
            orderService.recordCashCollected(id, principal.getId());
            ra.addFlashAttribute("success", "Cash payment recorded.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier/orders?filter=delivered";
    }

    @PostMapping("/supplier/orders/{id}/cancel")
    public String cancelOrder(@PathVariable Long id,
                              @RequestParam(required = false) String reason,
                              @AuthenticationPrincipal AppUserPrincipal principal,
                              RedirectAttributes ra) {
        try {
            orderService.cancelBySupplier(id, principal.getId(), reason);
            ra.addFlashAttribute("success", "Order cancelled.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier/orders";
    }

    @GetMapping("/supplier/products")
    @Transactional(readOnly = true)
    public String products(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        Supplier supplier = supplierService.requireForUser(principal.getId());
        model.addAttribute("supplier", supplier);
        model.addAttribute("products", supplierService.allProducts(supplier));
        model.addAttribute("categories", ProductCategory.values());
        return "supplier-products";
    }

    @PostMapping("/supplier/products/save")
    public String saveProduct(@RequestParam(required = false) Long id,
                              @RequestParam String name,
                              @RequestParam ProductCategory category,
                              @RequestParam String unitLabel,
                              @RequestParam BigDecimal unitPrice,
                              @RequestParam(required = false) BigDecimal volumeLitres,
                              @RequestParam(required = false) Integer stockQuantity,
                              @RequestParam(required = false) Integer lowStockThreshold,
                              @RequestParam(required = false) String description,
                              @RequestParam(defaultValue = "true") boolean active,
                              @AuthenticationPrincipal AppUserPrincipal principal,
                              RedirectAttributes ra) {
        try {
            supplierService.saveProduct(principal.getId(), id, name, category, unitLabel, unitPrice,
                    volumeLitres, stockQuantity, lowStockThreshold, description, active);
            ra.addFlashAttribute("success", "Product saved.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier/products";
    }

    @PostMapping("/supplier/products/{id}/stock")
    public String adjustStock(@PathVariable Long id,
                              @RequestParam int delta,
                              @AuthenticationPrincipal AppUserPrincipal principal,
                              RedirectAttributes ra) {
        try {
            supplierService.adjustStock(principal.getId(), id, delta);
            ra.addFlashAttribute("success", "Stock updated.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier/products";
    }

    @GetMapping("/supplier/drivers")
    @Transactional(readOnly = true)
    public String drivers(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        Supplier supplier = supplierService.requireForUser(principal.getId());
        model.addAttribute("supplier", supplier);
        model.addAttribute("drivers", userRepository.findByEmployerAndRoleOrderByFullNameAsc(supplier, Role.DRIVER));
        return "supplier-drivers";
    }

    @PostMapping("/supplier/drivers/add")
    public String addDriver(@RequestParam String fullName,
                            @RequestParam String phone,
                            @RequestParam String password,
                            @AuthenticationPrincipal AppUserPrincipal principal,
                            RedirectAttributes ra) {
        try {
            Supplier supplier = supplierService.requireForUser(principal.getId());
            userService.createDriver(supplier, fullName, phone, password);
            ra.addFlashAttribute("success", "Rider account created. They can sign in with their phone number.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier/drivers";
    }

    @PostMapping("/supplier/drivers/{id}/toggle")
    @Transactional
    public String toggleDriver(@PathVariable Long id,
                               @AuthenticationPrincipal AppUserPrincipal principal,
                               RedirectAttributes ra) {
        Supplier supplier = supplierService.requireForUser(principal.getId());
        Users driver = userRepository.findById(id)
                .filter(u -> u.getRole() == Role.DRIVER && u.getEmployer() != null
                        && u.getEmployer().getId().equals(supplier.getId()))
                .orElse(null);
        if (driver == null) {
            ra.addFlashAttribute("error", "Rider not found.");
        } else {
            driver.setEnabled(!driver.isActive());
            ra.addFlashAttribute("success", driver.getFullName() + " is now " + (driver.isActive() ? "active" : "disabled") + ".");
        }
        return "redirect:/supplier/drivers";
    }
}
