package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.Product;
import com.example.Learn.WaterDeliveryApp.Entity.Review;
import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import com.example.Learn.WaterDeliveryApp.Repository.DeliveryZoneRepository;
import com.example.Learn.WaterDeliveryApp.Repository.ReviewRepository;
import com.example.Learn.WaterDeliveryApp.Services.SupplierService;
import com.example.Learn.WaterDeliveryApp.util.NotFoundException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Controller
public class HomeController {

    private final SupplierService supplierService;
    private final DeliveryZoneRepository zoneRepository;
    private final ReviewRepository reviewRepository;
    private final Clock clock;

    public HomeController(SupplierService supplierService, DeliveryZoneRepository zoneRepository,
                          ReviewRepository reviewRepository, Clock clock) {
        this.supplierService = supplierService;
        this.zoneRepository = zoneRepository;
        this.reviewRepository = reviewRepository;
        this.clock = clock;
    }

    @GetMapping("/")
    public String home(@RequestParam(required = false) Long zoneId,
                       @RequestParam(required = false) String q,
                       Model model) {
        model.addAttribute("zones", zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc());
        model.addAttribute("selectedZoneId", zoneId);
        model.addAttribute("query", q);
        model.addAttribute("suppliers", supplierService.browse(zoneId, q, false));
        return "home";
    }

    @GetMapping("/suppliers")
    public String listSuppliers(@RequestParam(required = false) Long zoneId,
                                @RequestParam(required = false) String q,
                                Model model) {
        model.addAttribute("zones", zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc());
        model.addAttribute("selectedZoneId", zoneId);
        model.addAttribute("query", q);
        model.addAttribute("suppliers", supplierService.browse(zoneId, q, true));
        return "suppliers";
    }

    @GetMapping("/suppliers/{id}")
    public String supplierDetail(@PathVariable Long id, Model model) {
        Supplier supplier = supplierService.require(id);
        if (!supplier.isApproved()) throw new NotFoundException("Supplier not found");
        List<Product> products = supplierService.activeProducts(supplier);
        List<Review> reviews = reviewRepository.findTop10BySupplierOrderByCreatedAtDesc(supplier);
        double avg = reviews.stream().mapToInt(Review::getRating).average().orElse(0.0);
        model.addAttribute("supplier", supplier);
        model.addAttribute("products", products);
        model.addAttribute("reviews", reviews);
        model.addAttribute("averageRating", Math.round(avg * 10.0) / 10.0);
        model.addAttribute("hasPromo", supplier.hasActivePromotion(LocalDateTime.now(clock)));
        return "supplier-detail";
    }

    /** Preserved v1 URLs so old bookmarks keep working. */
    @GetMapping("/order/{id}")
    public String legacyOrderRedirect(@PathVariable Long id) {
        return "redirect:/suppliers/" + id;
    }

    @GetMapping("/orders/order")
    public String legacyOrderQueryRedirect(@RequestParam Long supplierId) {
        return "redirect:/suppliers/" + supplierId;
    }

    @GetMapping("/how-it-works")
    public String howItWorks(Model model) {
        model.addAttribute("zones", zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc());
        return "how-it-works";
    }

    @GetMapping("/error/403")
    public String forbidden(Model model) {
        model.addAttribute("status", 403);
        model.addAttribute("title", "Access denied");
        model.addAttribute("message", "Your account does not have permission to open this page.");
        return "error";
    }
}
