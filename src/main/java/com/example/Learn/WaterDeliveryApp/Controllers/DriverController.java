package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.Order;
import com.example.Learn.WaterDeliveryApp.Entity.OrderStatus;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import com.example.Learn.WaterDeliveryApp.Repository.OrderRepository;
import com.example.Learn.WaterDeliveryApp.Services.OrderService;
import com.example.Learn.WaterDeliveryApp.Services.UserService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/driver")
public class DriverController {

    private final UserService userService;
    private final OrderService orderService;
    private final OrderRepository orderRepository;

    public DriverController(UserService userService, OrderService orderService, OrderRepository orderRepository) {
        this.userService = userService;
        this.orderService = orderService;
        this.orderRepository = orderRepository;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public String queue(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        Users driver = userService.require(principal.getId());
        List<Order> active = orderRepository.findByDriverAndOrderStatusInOrderByDeliveryDateAscOrderDateAsc(
                driver, List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.OUT_FOR_DELIVERY));
        List<Order> completed = orderRepository.findTop30ByDriverAndOrderStatusOrderByDeliveredAtDesc(driver, OrderStatus.DELIVERED);
        model.addAttribute("driver", driver);
        model.addAttribute("activeOrders", active);
        model.addAttribute("completedOrders", completed);
        return "driver-dashboard";
    }

    @PostMapping("/orders/{id}/start")
    public String startDelivery(@PathVariable Long id,
                                @AuthenticationPrincipal AppUserPrincipal principal,
                                RedirectAttributes ra) {
        try {
            orderService.markOutForDelivery(id, principal.getId());
            ra.addFlashAttribute("success", "Customer notified that you are on the way.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/driver";
    }

    @PostMapping("/orders/{id}/deliver")
    public String markDelivered(@PathVariable Long id,
                                @RequestParam(defaultValue = "false") boolean cashCollected,
                                @AuthenticationPrincipal AppUserPrincipal principal,
                                RedirectAttributes ra) {
        try {
            orderService.markDelivered(id, principal.getId(), cashCollected);
            ra.addFlashAttribute("success", cashCollected ? "Marked delivered and cash collected." : "Marked delivered.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/driver";
    }

    @PostMapping("/orders/{id}/cash")
    public String collectCash(@PathVariable Long id,
                              @AuthenticationPrincipal AppUserPrincipal principal,
                              RedirectAttributes ra) {
        try {
            orderService.recordCashCollected(id, principal.getId());
            ra.addFlashAttribute("success", "Cash payment recorded.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/driver";
    }
}
