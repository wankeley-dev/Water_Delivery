package com.example.Learn.WaterDeliveryApp.Controllers;

import com.example.Learn.WaterDeliveryApp.Services.UserService;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.web.forms.RegistrationForm;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AuthController {

    private final UserService userService;

    public AuthController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/register")
    public String showRegistrationForm(@RequestParam(required = false) String role, Model model) {
        RegistrationForm form = new RegistrationForm();
        if ("SUPPLIER".equalsIgnoreCase(role)) form.setRole("SUPPLIER");
        model.addAttribute("form", form);
        return "register";
    }

    @PostMapping("/register")
    public String registerUser(@Valid @ModelAttribute("form") RegistrationForm form,
                               BindingResult binding,
                               Model model,
                               RedirectAttributes ra) {
        if (binding.hasErrors()) {
            return "register";
        }
        try {
            userService.register(form);
            String msg = "SUPPLIER".equals(form.getRole())
                    ? "Supplier account created! Sign in to set up your products and delivery areas."
                    : "Account created! Sign in with your phone number or e-mail.";
            ra.addFlashAttribute("success", msg);
            return "redirect:/login";
        } catch (BusinessException e) {
            model.addAttribute("error", e.getMessage());
            return "register";
        }
    }

    @GetMapping("/login")
    public String showLoginForm(@RequestParam(required = false) String next, Model model) {
        model.addAttribute("next", next);
        return "login";
    }
}
