package com.example.Learn.WaterDeliveryApp.config;

import com.example.Learn.WaterDeliveryApp.Services.CustomUserDetailsService;
import com.example.Learn.WaterDeliveryApp.Services.UserService;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.security.LoginAttemptService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.HexFormat;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    static final String CSP = String.join("; ",
            "default-src 'self'",
            "img-src 'self' data:",
            "style-src 'self' 'unsafe-inline'",
            "script-src 'self'",
            "connect-src 'self'",
            "font-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "frame-ancestors 'none'",
            // Paystack hosted checkout is reached via redirect after a form POST.
            "form-action 'self' https://checkout.paystack.com https://*.paystack.com https://*.paystack.co");

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   AppProperties props,
                                                   CustomUserDetailsService userDetailsService,
                                                   LoginAttemptService loginAttempts,
                                                   UserService userService) throws Exception {
        String configuredKey = props.security().rememberMeKey();
        final String rememberMeKey;
        if (configuredKey == null || configuredKey.isBlank()) {
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            rememberMeKey = HexFormat.of().formatHex(bytes);
            log.warn("REMEMBER_ME_KEY is not set: 'keep me signed in' cookies will be invalid after a restart.");
        } else {
            rememberMeKey = configuredKey;
        }

        http
                .csrf(csrf -> csrf.ignoringRequestMatchers("/payments/paystack/webhook"))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/suppliers", "/suppliers/**", "/cart", "/cart/**",
                                "/checkout", "/checkout/**", "/track", "/track/**", "/group/*", "/group/*/join",
                                "/payments/paystack/**", "/order/*", "/orders/order",
                                "/register", "/login", "/how-it-works", "/offline.html",
                                "/css/**", "/js/**", "/images/**", "/uploads/**", "/favicon.ico",
                                "/manifest.webmanifest", "/sw.js", "/actuator/health", "/error", "/error/**").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/supplier-dashboard", "/supplier/**", "/orders/supplier/**",
                                "/orders/confirm/**", "/orders/update-status/**").hasRole("SUPPLIER")
                        .requestMatchers("/driver/**").hasRole("DRIVER")
                        .requestMatchers("/customer-dashboard", "/orders/my-orders", "/orders/success", "/orders/*/reorder",
                                "/reviews", "/addReview", "/profile/**", "/account/**", "/subscriptions/**",
                                "/groups/**").hasRole("CUSTOMER")
                        .anyRequest().authenticated())
                .formLogin(login -> login
                        .loginPage("/login")
                        .loginProcessingUrl("/perform_login")
                        .usernameParameter("username")
                        .successHandler(successHandler(loginAttempts, userService))
                        .failureHandler(failureHandler(loginAttempts))
                        .permitAll())
                .rememberMe(rm -> rm
                        .key(rememberMeKey)
                        .userDetailsService(userDetailsService)
                        .rememberMeParameter("remember")
                        .tokenValiditySeconds(60 * 60 * 24 * 30))
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID", "remember-me"))
                .exceptionHandling(ex -> ex.accessDeniedPage("/error/403"))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CSP))
                        .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .frameOptions(f -> f.deny())
                        .permissionsPolicyHeader(p -> p.policy("geolocation=(self), camera=(), microphone=()")));

        return http.build();
    }

    private AuthenticationSuccessHandler successHandler(LoginAttemptService loginAttempts, UserService userService) {
        SavedRequestAwareAuthenticationSuccessHandler savedRequestHandler = new SavedRequestAwareAuthenticationSuccessHandler();
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        return (HttpServletRequest request, HttpServletResponse response, Authentication authentication) -> {
            loginAttempts.recordSuccess(request.getParameter("username"));
            AppUserPrincipal principal = (AppUserPrincipal) authentication.getPrincipal();
            userService.updateLastLogin(principal.getId());
            String target = switch (principal.getRole()) {
                case ADMIN -> "/admin";
                case SUPPLIER -> "/supplier-dashboard";
                case DRIVER -> "/driver";
                case CUSTOMER -> null;
            };
            SavedRequest saved = requestCache.getRequest(request, response);
            if (target == null && saved != null) {
                savedRequestHandler.onAuthenticationSuccess(request, response, authentication);
                return;
            }
            requestCache.removeRequest(request, response);
            String next = request.getParameter("next");
            if (target == null && next != null && next.startsWith("/") && !next.startsWith("//")) {
                target = next;
            }
            response.sendRedirect(request.getContextPath() + (target == null ? "/customer-dashboard" : target));
        };
    }

    private AuthenticationFailureHandler failureHandler(LoginAttemptService loginAttempts) {
        return (HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) -> {
            String username = request.getParameter("username");
            String reason = "error";
            if (exception instanceof LockedException) {
                reason = "locked";
            } else if (exception instanceof DisabledException) {
                reason = "disabled";
            } else {
                loginAttempts.recordFailure(username);
                if (loginAttempts.isLocked(username)) reason = "locked";
            }
            redirect(response, request.getContextPath() + "/login?" + reason);
        };
    }

    private static void redirect(HttpServletResponse response, String url) throws IOException {
        response.sendRedirect(url);
    }
}
