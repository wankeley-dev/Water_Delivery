package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.Role;
import com.example.Learn.WaterDeliveryApp.Entity.Supplier;
import com.example.Learn.WaterDeliveryApp.Entity.Users;
import com.example.Learn.WaterDeliveryApp.Repository.SupplierRepository;
import com.example.Learn.WaterDeliveryApp.Repository.UserRepository;
import com.example.Learn.WaterDeliveryApp.config.AppProperties;
import com.example.Learn.WaterDeliveryApp.util.BusinessException;
import com.example.Learn.WaterDeliveryApp.util.NotFoundException;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import com.example.Learn.WaterDeliveryApp.web.forms.RegistrationForm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class UserService {

    private static final Logger logger = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    private final SupplierRepository supplierRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;
    private final Clock clock;

    public UserService(UserRepository userRepository, SupplierRepository supplierRepository,
                       PasswordEncoder passwordEncoder, AppProperties props, Clock clock) {
        this.userRepository = userRepository;
        this.supplierRepository = supplierRepository;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
        this.clock = clock;
    }

    /** Self-service sign-up for customers and suppliers (riders are created by suppliers, admins by config). */
    @Transactional
    public Users register(RegistrationForm form) {
        Role role = "SUPPLIER".equals(form.getRole()) ? Role.SUPPLIER : Role.CUSTOMER;
        Users user = newUser(form.getFullName(), form.getPhone(), form.getEmail(), form.getPassword(), role);
        if ("BUSINESS".equals(form.getAccountType())) {
            if (form.getBusinessName() == null || form.getBusinessName().isBlank()) {
                throw new BusinessException("Please enter your business name.");
            }
            user.setAccountType(Users.AccountType.BUSINESS);
            user.setBusinessName(form.getBusinessName().trim());
        } else {
            user.setAccountType(Users.AccountType.PERSONAL);
        }
        Users saved = userRepository.save(user);
        logger.info("Registered user id={} role={}", saved.getId(), role);

        if (role == Role.SUPPLIER) {
            Supplier supplier = new Supplier();
            supplier.setUsers(saved);
            String businessName = saved.getBusinessName();
            supplier.setName(businessName != null && !businessName.isBlank() ? businessName : saved.getFullName());
            supplier.setLocation("Not set");
            supplier.setContactDetails(PhoneNumbers.display(saved.getContact()));
            supplier.setPricing(0.0);
            supplier.setDescription("");
            supplier.setIsAvailable(false);
            supplier.setVerified(!props.suppliers().requireApproval());
            supplier.setCreatedAt(LocalDateTime.now(clock));
            supplierRepository.save(supplier);
        }
        return saved;
    }

    /** Builds (but does not save) a user after validating uniqueness and phone format. */
    public Users newUser(String fullName, String rawPhone, String rawEmail, String rawPassword, Role role) {
        String phone = PhoneNumbers.normalize(rawPhone)
                .orElseThrow(() -> new BusinessException("Enter a valid Ghana mobile number, e.g. 024 412 3456."));
        if (userRepository.existsByContactIn(PhoneNumbers.lookupForms(phone))) {
            throw new BusinessException("An account with this phone number already exists. Try signing in.");
        }
        String email = normalizeEmail(rawEmail);
        if (email != null && userRepository.existsByEmailIgnoreCase(email)) {
            throw new BusinessException("An account with this e-mail already exists. Try signing in.");
        }
        if (rawPassword == null || rawPassword.length() < 8) {
            throw new BusinessException("Password must be at least 8 characters.");
        }
        Users user = new Users();
        user.setFullName(fullName.trim());
        user.setContact(phone);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setRole(role);
        user.setEnabled(true);
        user.setCreatedAt(LocalDateTime.now(clock));
        return user;
    }

    @Transactional
    public Users createDriver(Supplier supplier, String fullName, String phone, String password) {
        Users driver = newUser(fullName, phone, null, password, Role.DRIVER);
        driver.setEmployer(supplier);
        return userRepository.save(driver);
    }

    @Transactional(readOnly = true)
    public Users require(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new NotFoundException("User not found"));
    }

    @Transactional(readOnly = true)
    public Optional<Users> findByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email);
    }

    @Transactional
    public Users updatePreferences(Long userId, Long preferredSupplierId, String preferredDeliveryTime) {
        Users user = require(userId);
        user.setPreferredSupplierId(preferredSupplierId);
        user.setPreferredDeliveryTime(preferredDeliveryTime == null || preferredDeliveryTime.isBlank() ? null : preferredDeliveryTime);
        return userRepository.save(user);
    }

    @Transactional
    public void updateProfile(Long userId, String fullName, String rawPhone, String rawEmail, String businessName) {
        Users user = require(userId);
        if (fullName == null || fullName.isBlank()) throw new BusinessException("Name cannot be empty.");
        String phone = PhoneNumbers.normalize(rawPhone)
                .orElseThrow(() -> new BusinessException("Enter a valid Ghana mobile number."));
        if (!PhoneNumbers.lookupForms(user.getContact()).contains(phone)) {
            List<Users> others = userRepository.findByContactIn(PhoneNumbers.lookupForms(phone));
            if (others.stream().anyMatch(o -> !o.getId().equals(userId))) {
                throw new BusinessException("That phone number is used by another account.");
            }
        }
        String email = normalizeEmail(rawEmail);
        if (email == null && (user.getEmail() != null) && user.getRole() != Role.CUSTOMER) {
            throw new BusinessException("E-mail is required for this account type.");
        }
        if (email != null && !email.equalsIgnoreCase(user.getEmail()) && userRepository.existsByEmailIgnoreCase(email)) {
            throw new BusinessException("That e-mail is used by another account.");
        }
        user.setFullName(fullName.trim());
        user.setContact(phone);
        user.setEmail(email);
        if (user.isBusiness()) {
            user.setBusinessName(businessName == null ? null : businessName.trim());
        }
    }

    @Transactional
    public void changePassword(Long userId, String current, String next) {
        Users user = require(userId);
        if (!passwordEncoder.matches(current, user.getPassword())) {
            throw new BusinessException("Your current password is not correct.");
        }
        if (next == null || next.length() < 8) throw new BusinessException("New password must be at least 8 characters.");
        user.setPassword(passwordEncoder.encode(next));
    }

    @Transactional
    public void setEnabled(Long userId, boolean enabled) {
        Users user = require(userId);
        if (user.getRole() == Role.ADMIN && !enabled && userRepository.countByRole(Role.ADMIN) <= 1) {
            throw new BusinessException("You cannot disable the only administrator.");
        }
        user.setEnabled(enabled);
    }

    @Transactional
    public void updateLastLogin(Long userId) {
        userRepository.findById(userId).ifPresent(u -> u.setLastLogin(LocalDateTime.now(clock)));
    }

    private static String normalizeEmail(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
