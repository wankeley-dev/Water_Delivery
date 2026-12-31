package com.example.Learn.WaterDeliveryApp.Services;

import com.example.Learn.WaterDeliveryApp.Entity.Users;
import com.example.Learn.WaterDeliveryApp.Repository.UserRepository;
import com.example.Learn.WaterDeliveryApp.security.AppUserPrincipal;
import com.example.Learn.WaterDeliveryApp.security.LoginAttemptService;
import com.example.Learn.WaterDeliveryApp.util.PhoneNumbers;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Sign in with e-mail or Ghanaian phone number. */
@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final LoginAttemptService loginAttempts;

    public CustomUserDetailsService(UserRepository userRepository, LoginAttemptService loginAttempts) {
        this.userRepository = userRepository;
        this.loginAttempts = loginAttempts;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String identifier) throws UsernameNotFoundException {
        Users user = findByLogin(identifier)
                .orElseThrow(() -> new UsernameNotFoundException("No account for the given identifier"));
        return new AppUserPrincipal(user, loginAttempts.isLocked(identifier));
    }

    public Optional<Users> findByLogin(String identifier) {
        if (identifier == null || identifier.isBlank()) return Optional.empty();
        String trimmed = identifier.trim();
        if (trimmed.contains("@")) {
            return userRepository.findByEmailIgnoreCase(trimmed);
        }
        List<String> forms = PhoneNumbers.lookupForms(trimmed);
        if (forms.isEmpty()) {
            // Legacy contact values that are not valid Ghana numbers: exact match only.
            forms = List.of(trimmed);
        }
        List<Users> matches = userRepository.findByContactIn(forms);
        // Ambiguous phone (shared by several legacy accounts) -> require e-mail sign-in.
        return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
    }
}
