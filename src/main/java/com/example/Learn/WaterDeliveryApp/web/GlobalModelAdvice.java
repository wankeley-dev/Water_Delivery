package com.example.Learn.WaterDeliveryApp.web;

import com.example.Learn.WaterDeliveryApp.Entity.Role;
import com.example.Learn.WaterDeliveryApp.Repository.UserRepository;
import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import com.example.Learn.WaterDeliveryApp.notifications.NotificationService;
import com.example.Learn.WaterDeliveryApp.payments.PaymentService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.util.Fmt;
import com.example.Learn.WaterDeliveryApp.util.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.Clock;
import java.time.LocalDate;

@ControllerAdvice
public class GlobalModelAdvice {

    private final AppProperties props;
    private final PaymentService paymentService;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final Fmt fmt;
    private final Clock clock;

    public GlobalModelAdvice(AppProperties props, PaymentService paymentService,
                             NotificationService notificationService, UserRepository userRepository,
                             Fmt fmt, Clock clock) {
        this.props = props;
        this.paymentService = paymentService;
        this.notificationService = notificationService;
        this.userRepository = userRepository;
        this.fmt = fmt;
        this.clock = clock;
    }

    @ModelAttribute
    public void commonAttributes(Model model, Authentication auth, HttpServletRequest request) {
        model.addAttribute("appName", props.name());
        model.addAttribute("fmt", fmt);
        model.addAttribute("momoEnabled", paymentService.mobileMoneyEnabled());
        model.addAttribute("smsEnabled", notificationService.smsEnabled());
        model.addAttribute("today", LocalDate.now(clock));
        model.addAttribute("currentPath", request.getRequestURI());

        HttpSession session = request.getSession(false);
        Cart cart = session == null ? null : (Cart) session.getAttribute(Cart.SESSION_KEY);
        model.addAttribute("cartCount", cart == null ? 0 : cart.getTotalCount());

        if (auth != null && auth.getPrincipal() instanceof AppUserPrincipal principal) {
            model.addAttribute("currentUser", principal);
            model.addAttribute("isCustomer", principal.getRole() == Role.CUSTOMER);
            model.addAttribute("isSupplier", principal.getRole() == Role.SUPPLIER);
            model.addAttribute("isDriver", principal.getRole() == Role.DRIVER);
            model.addAttribute("isAdmin", principal.getRole() == Role.ADMIN);
            long unread = userRepository.findById(principal.getId())
                    .map(notificationService::unread).orElse(0L);
            model.addAttribute("unreadCount", unread);
        } else {
            model.addAttribute("currentUser", null);
            model.addAttribute("isCustomer", false);
            model.addAttribute("isSupplier", false);
            model.addAttribute("isDriver", false);
            model.addAttribute("isAdmin", false);
            model.addAttribute("unreadCount", 0L);
        }
    }

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String handleNotFound(NotFoundException ex, Model model) {
        model.addAttribute("status", 404);
        model.addAttribute("title", "Page not found");
        model.addAttribute("message", ex.getMessage());
        return "error";
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    public String handleTooLarge(Model model) {
        model.addAttribute("status", 413);
        model.addAttribute("title", "File too large");
        model.addAttribute("message", "Please upload an image smaller than 2 MB.");
        return "error";
    }
}
