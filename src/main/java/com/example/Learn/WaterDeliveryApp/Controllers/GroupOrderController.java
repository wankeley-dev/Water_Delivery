package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.*;
import com.example.Learn.WaterDeliveryApp.Services.GroupOrderService;
import com.example.Learn.WaterDeliveryApp.Services.UserService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Controller
public class GroupOrderController {

    private final GroupOrderService groupOrderService;
    private final GroupOrderRepository groupOrderRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final DeliveryZoneRepository zoneRepository;
    private final UserService userService;
    private final Clock clock;

    public GroupOrderController(GroupOrderService groupOrderService, GroupOrderRepository groupOrderRepository,
                                SupplierRepository supplierRepository, ProductRepository productRepository,
                                DeliveryZoneRepository zoneRepository, UserService userService, Clock clock) {
        this.groupOrderService = groupOrderService;
        this.groupOrderRepository = groupOrderRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.zoneRepository = zoneRepository;
        this.userService = userService;
        this.clock = clock;
    }

    @GetMapping("/groups")
    @Transactional(readOnly = true)
    public String myGroups(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        Users user = userService.require(principal.getId());
        model.addAttribute("groups", groupOrderRepository.findByOrganizerOrderByCreatedAtDesc(user));
        model.addAttribute("suppliers", supplierRepository.findOrderable());
        model.addAttribute("zones", zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc());
        model.addAttribute("slots", DeliverySlot.values());
        model.addAttribute("defaultDate", LocalDate.now(clock));
        return "groups";
    }

    @PostMapping("/groups/new")
    public String create(@RequestParam String title,
                         @RequestParam Long supplierId,
                         @RequestParam Long zoneId,
                         @RequestParam String landmark,
                         @RequestParam(required = false) String addressDetails,
                         @RequestParam(required = false) String ghanaPostGps,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate deliveryDate,
                         @RequestParam String timeSlot,
                         @RequestParam(defaultValue = "6") int openHours,
                         @AuthenticationPrincipal AppUserPrincipal principal,
                         RedirectAttributes ra) {
        try {
            GroupOrder group = groupOrderService.create(principal.getId(), title, supplierId, zoneId,
                    landmark, addressDetails, ghanaPostGps, deliveryDate, timeSlot, openHours);
            ra.addFlashAttribute("success", "Compound order created! Share the link with your neighbours.");
            return "redirect:/group/" + group.getCode();
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/groups";
        }
    }

    @GetMapping("/group/{code}")
    @Transactional(readOnly = true)
    public String viewGroup(@PathVariable String code,
                            @AuthenticationPrincipal AppUserPrincipal principal,
                            HttpServletRequest request,
                            Model model) {
        GroupOrder group = groupOrderService.requireByCode(code);
        boolean isOrganizer = principal != null && group.getOrganizer().getId().equals(principal.getId());
        String shareUrl = CartAndCheckoutController.requestBaseUrl(request) + "/group/" + group.getCode();
        model.addAttribute("group", group);
        model.addAttribute("products", productRepository.findBySupplierAndActiveTrueOrderByCategoryAscUnitPriceAsc(group.getSupplier()));
        model.addAttribute("shares", groupOrderService.breakdown(group).values());
        model.addAttribute("isOrganizer", isOrganizer);
        model.addAttribute("joinable", group.isJoinable(LocalDateTime.now(clock)));
        model.addAttribute("shareUrl", shareUrl);
        return "group-detail";
    }

    @PostMapping("/group/{code}/join")
    public String join(@PathVariable String code,
                       @RequestParam String participantName,
                       @RequestParam String participantPhone,
                       @RequestParam Long productId,
                       @RequestParam(defaultValue = "1") int quantity,
                       @AuthenticationPrincipal AppUserPrincipal principal,
                       RedirectAttributes ra) {
        Users user = principal == null ? null : userService.require(principal.getId());
        try {
            groupOrderService.join(code, participantName, participantPhone, productId, quantity, user);
            ra.addFlashAttribute("success", "Added your water to the compound order!");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/group/" + code;
    }

    @PostMapping("/groups/{code}/remove/{entryId}")
    public String removeEntry(@PathVariable String code,
                              @PathVariable Long entryId,
                              @AuthenticationPrincipal AppUserPrincipal principal,
                              RedirectAttributes ra) {
        try {
            groupOrderService.removeEntry(code, entryId, principal.getId());
            ra.addFlashAttribute("success", "Entry removed.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/group/" + code;
    }

    @PostMapping("/groups/{code}/submit")
    public String submit(@PathVariable String code,
                         @RequestParam(defaultValue = "CASH_ON_DELIVERY") PaymentMethod paymentMethod,
                         @AuthenticationPrincipal AppUserPrincipal principal,
                         RedirectAttributes ra) {
        try {
            Order order = groupOrderService.submit(code, principal.getId(), paymentMethod);
            ra.addFlashAttribute("success", "Group order submitted as " + order.getReference() + "!");
            return "redirect:/track/" + order.getReference();
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/group/" + code;
        }
    }

    @PostMapping("/groups/{code}/cancel")
    public String cancel(@PathVariable String code,
                         @AuthenticationPrincipal AppUserPrincipal principal,
                         RedirectAttributes ra) {
        try {
            groupOrderService.cancel(code, principal.getId());
            ra.addFlashAttribute("success", "Group order cancelled.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/group/" + code;
    }
}
