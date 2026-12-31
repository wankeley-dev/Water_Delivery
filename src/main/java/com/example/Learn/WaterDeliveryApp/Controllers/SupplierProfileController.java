package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import com.example.Learn.WaterDeliveryApp.Repository.DeliveryZoneRepository;
import com.example.Learn.WaterDeliveryApp.Services.SupplierService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.util.List;

@Controller
@RequestMapping("/supplier/profile")
public class SupplierProfileController {

    private final SupplierService supplierService;
    private final DeliveryZoneRepository zoneRepository;

    public SupplierProfileController(SupplierService supplierService, DeliveryZoneRepository zoneRepository) {
        this.supplierService = supplierService;
        this.zoneRepository = zoneRepository;
    }

    @GetMapping("/edit")
    @Transactional(readOnly = true)
    public String showProfileForm(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        Supplier supplier = supplierService.requireForUser(principal.getId());
        model.addAttribute("supplier", supplier);
        model.addAttribute("zones", zoneRepository.findByActiveTrueOrderBySortOrderAscNameAsc());
        model.addAttribute("selectedZoneIds", supplier.getZones().stream().map(z -> z.getId()).toList());
        return "manage-profile";
    }

    @PostMapping("/update")
    public String updateProfile(@RequestParam String name,
                                @RequestParam String location,
                                @RequestParam(required = false) String contactDetails,
                                @RequestParam(required = false) String description,
                                @RequestParam(defaultValue = "10") double deliveryRadiusKm,
                                @RequestParam(required = false) List<Long> zoneIds,
                                @RequestParam(required = false) String promotionCode,
                                @RequestParam(required = false) Double promotionDiscount,
                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime promotionExpiry,
                                @RequestParam(value = "image", required = false) MultipartFile image,
                                @AuthenticationPrincipal AppUserPrincipal principal,
                                RedirectAttributes ra) {
        try {
            supplierService.updateProfile(principal.getId(), name, location, contactDetails, description,
                    deliveryRadiusKm, zoneIds, promotionCode, promotionDiscount, promotionExpiry, image);
            ra.addFlashAttribute("success", "Depot profile saved.");
            return "redirect:/supplier-dashboard";
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/supplier/profile/edit";
        }
    }

    @PostMapping("/toggle-availability")
    public String toggleAvailability(@AuthenticationPrincipal AppUserPrincipal principal, RedirectAttributes ra) {
        try {
            boolean nowOnline = supplierService.toggleAvailability(principal.getId());
            ra.addFlashAttribute("success", nowOnline
                    ? "You are now online and accepting orders."
                    : "You are now offline. Customers will not be able to place new orders.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/supplier-dashboard";
    }
}
