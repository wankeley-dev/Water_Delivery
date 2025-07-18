package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.*;
import com.example.Learn.WaterDeliveryApp.Repository.OrderRepository;
import com.example.Learn.WaterDeliveryApp.Services.OrderService;
import com.example.Learn.WaterDeliveryApp.Services.ReviewService;
import com.example.Learn.WaterDeliveryApp.Repository.SupplierRepository;
import com.example.Learn.WaterDeliveryApp.Repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.util.List;

@Controller
@RequiredArgsConstructor
public class ReviewController {

    private final SupplierRepository supplierRepository;
    private final UserRepository userRepository;
    private final ReviewService reviewService;
    private final OrderService orderService;
    private final OrderRepository orderRepository;


    @GetMapping("/reviews")
    public String showReviewForm(Model model, Principal principal) {
        if (principal == null) {
            return "redirect:/login";
        }

        Users user = userRepository.findByEmail(principal.getName())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        List<Supplier> suppliers = supplierRepository.findAll();

        model.addAttribute("suppliers", suppliers);
        model.addAttribute("deliveredOrders", List.of()); // Empty initially, populated via AJAX
        return "review";
    }

    @PostMapping("/addReview")
    public String addReview(@RequestParam("supplierId") Long supplierId,
                            @RequestParam("rating") int rating,
                            @RequestParam("content") String content,
                            @RequestParam(value = "orderId", required = false) Long orderId,
                            Principal principal,
                            RedirectAttributes redirectAttributes) {
        String email = principal.getName();
        Users user = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalStateException("User not found"));

        try {
            Review review = new Review();
            review.setUsers(user);
            review.setSupplier(supplierRepository.findById(supplierId)
                    .orElseThrow(() -> new IllegalArgumentException("Supplier not found")));
            review.setRating(rating);
            review.setContent(content);
            if (orderId != null) {
                Order order = orderService.getCustomerOrders(user.getId())
                        .stream()
                        .filter(o -> o.getId().equals(orderId))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Order not found"));
                review.setOrder(order);
            }

            reviewService.submitReview(review);
            redirectAttributes.addFlashAttribute("success", "Review submitted successfully!");
            return "redirect:/reviews";
        } catch (IllegalStateException | IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/reviews";
        }
    }

    @GetMapping("/orders/supplier/{supplierId}/delivered")
    public ResponseEntity<List<Order>> getDeliveredOrdersForSupplier(@PathVariable Long supplierId, Principal principal) {
        if (principal == null) {
            return ResponseEntity.status(401).build();
        }

        Users user = userRepository.findByEmail(principal.getName())
                .orElseThrow(() -> new IllegalStateException("User not found"));
        Supplier supplier = supplierRepository.findById(supplierId)
                .orElseThrow(() -> new IllegalArgumentException("Supplier not found"));

        List<Order> deliveredOrders = orderRepository.findByConsumerAndSupplierAndOrderStatus(user, supplier, OrderStatus.DELIVERED);
        return ResponseEntity.ok(deliveredOrders);
    }
}