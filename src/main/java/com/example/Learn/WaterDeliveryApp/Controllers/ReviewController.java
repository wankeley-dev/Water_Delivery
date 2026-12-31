package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Entity.Users;
import com.example.Learn.WaterDeliveryApp.Repository.ReviewRepository;
import com.example.Learn.WaterDeliveryApp.Services.ReviewService;
import com.example.Learn.WaterDeliveryApp.Services.UserService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class ReviewController {

    private final UserService userService;
    private final ReviewService reviewService;
    private final ReviewRepository reviewRepository;

    public ReviewController(UserService userService, ReviewService reviewService, ReviewRepository reviewRepository) {
        this.userService = userService;
        this.reviewService = reviewService;
        this.reviewRepository = reviewRepository;
    }

    @GetMapping("/reviews")
    @Transactional(readOnly = true)
    public String showReviewForm(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        Users user = userService.require(principal.getId());
        model.addAttribute("reviewableOrders", reviewService.reviewableOrders(user));
        model.addAttribute("myReviews", reviewRepository.findByUsers(user));
        return "review";
    }

    @PostMapping("/addReview")
    public String addReview(@RequestParam Long orderId,
                            @RequestParam int rating,
                            @RequestParam String content,
                            @AuthenticationPrincipal AppUserPrincipal principal,
                            RedirectAttributes ra) {
        try {
            reviewService.submitForOrder(principal.getId(), orderId, rating, content);
            ra.addFlashAttribute("success", "Thank you! Your verified review has been published.");
        } catch (BusinessException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/reviews";
    }
}
