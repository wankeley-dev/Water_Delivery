package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.DeliveryZoneRepository;
import com.example.Learn.WaterDeliveryApp.Repository.ProductRepository;
import com.example.Learn.WaterDeliveryApp.Repository.SupplierRepository;
import com.example.Learn.WaterDeliveryApp.Services.SubscriptionService;
import com.example.Learn.WaterDeliveryApp.Services.UserService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@Controller
@RequestMapping("/subscriptions")
public class SubscriptionController {

    private final SubscriptionService subscriptionService;
    private final UserService userService;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final Clock clock;

    public SubscriptionController(SubscriptionService subscriptionService, UserService userService,
                                  SupplierRepository supplierRepository, ProductRepository productRepository,
                                  DeliveryZoneRepository zoneRepository, Clock clock) {
        this.subscriptionService = subscriptionService;
        this.userService = userService;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.zoneRepository = zoneRepository;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public String list(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        Users user = userService.require(principal.getId());
        List<Product> products = supplierRepository.findOrderable().stream()
                .flatMap(s -> productRepository.findBySupplierAndActiveTrueOrderByCategoryAscUnitPriceAsc(s).stream())
                .toList();
        model.addAttribute("subscriptions", subscriptionService.forCustomer(principal.getId()));
        model.addAttribute("products", products);
        model.addAttribute("zones", zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc());
        model.addAttribute("frequencies", Subscription.Frequency.values());
        model.addAttribute("slots", List.of(DeliverySlot.MORNING, DeliverySlot.AFTERNOON, DeliverySlot.EVENING));
        model.addAttribute("defaultDate", LocalDate.now(clock).plusDays(1));
        model.addAttribute("user", user);
        model.addAttribute("defaultPhone", PhoneNumbers.display(user.getContact()));
        return "subscriptions";
    }

    @PostMapping("/new")
    public String create(@RequestParam Long productId,
                         @RequestParam int quantity,
                         @RequestParam Subscription.Frequency frequency,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate firstDate,
                         @RequestParam String timeSlot,
                         @RequestParam Long zoneId,
                         @RequestParam String landmark,
                         @RequestParam(required = false) String addressDetails,
                         @RequestParam(required = false) String ghanaPostGps,
                         @RequestParam String contactName,
                         @RequestParam String contactPhone,
                         @AuthenticationPrincipal AppUserPrincipal principal,
                         RedirectAttributes ra) {
        try {
            subscriptionService.create(principal.getId(), productId, quantity, frequency, firstDate, timeSlot,
                    zoneId, landmark, addressDetails, ghanaPostGps, contactName, contactPhone);
            ra.addFlashAttribute("success", "Recurring delivery scheduled! You can pause or skip any time.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/subscriptions";
    }

    @PostMapping("/{id}/pause")
    public String pause(@PathVariable Long id, @AuthenticationPrincipal AppUserPrincipal principal, RedirectAttributes ra) {
        try {
            subscriptionService.setStatus(principal.getId(), id, Subscription.Status.PAUSED);
            ra.addFlashAttribute("success", "Subscription paused.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/subscriptions";
    }

    @PostMapping("/{id}/resume")
    public String resume(@PathVariable Long id, @AuthenticationPrincipal AppUserPrincipal principal, RedirectAttributes ra) {
        try {
            subscriptionService.setStatus(principal.getId(), id, Subscription.Status.ACTIVE);
            ra.addFlashAttribute("success", "Subscription resumed.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/subscriptions";
    }

    @PostMapping("/{id}/skip")
    public String skip(@PathVariable Long id, @AuthenticationPrincipal AppUserPrincipal principal, RedirectAttributes ra) {
        try {
            subscriptionService.skipNext(principal.getId(), id);
            ra.addFlashAttribute("success", "Next delivery skipped.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/subscriptions";
    }

    @PostMapping("/{id}/cancel")
    public String cancel(@PathVariable Long id, @AuthenticationPrincipal AppUserPrincipal principal, RedirectAttributes ra) {
        try {
            subscriptionService.setStatus(principal.getId(), id, Subscription.Status.CANCELLED);
            ra.addFlashAttribute("success", "Subscription cancelled.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/subscriptions";
    }
}
