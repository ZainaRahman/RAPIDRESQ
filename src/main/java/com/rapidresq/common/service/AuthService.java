package com.rapidresq.common.service;

import java.time.Clock;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.dto.UserDtos.ChangePasswordRequest;
import com.rapidresq.admin.dto.UserDtos.RegisterRequest;
import com.rapidresq.admin.dto.UserDtos.UpdateProfileRequest;
import com.rapidresq.admin.dto.UserDtos.UserResponse;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.security.AuthRateLimiter;
import com.rapidresq.common.security.UserPrincipal;

/**
 * Account actions: self-registration, the signed-in user's own profile and password. Checking the password itself
 * is done by Spring Security's form login.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthRateLimiter rateLimiter;
    private final Clock clock;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, AuthRateLimiter rateLimiter,
                       Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /** Public self-registration. The role is always CITIZEN, whatever the request says. */
    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = User.normalizeEmail(request.email());
        String key = "register:" + email;
        rateLimiter.assertAllowed(key);
        rateLimiter.recordAttempt(key);

        if (userRepository.existsByEmail(email)) {
            throw new BusinessRuleException("EMAIL_IN_USE", "An account with this email already exists");
        }
        User user = new User(request.fullName().trim(), email, passwordEncoder.encode(request.password()),
                blankToNull(request.phone()), Role.CITIZEN);
        userRepository.save(user);
        return UserResponse.from(user);
    }

    public void recordLoginSuccess(UserPrincipal user) {
        userRepository.updateLastLogin(user.id(), clock.instant());
    }

    @Transactional(readOnly = true)
    public UserResponse me(UserPrincipal principal) {
        return UserResponse.from(load(principal.id()));
    }

    @Transactional
    public UserResponse updateProfile(UserPrincipal principal, UpdateProfileRequest request) {
        User user = load(principal.id());
        user.setFullName(request.fullName().trim());
        user.setPhone(blankToNull(request.phone()));
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse changePassword(UserPrincipal principal, ChangePasswordRequest request) {
        User user = load(principal.id());
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("CURRENT_PASSWORD_INCORRECT", "Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        return UserResponse.from(user);
    }

    private User load(Long id) {
        return userRepository.findWithTeamById(id).orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
