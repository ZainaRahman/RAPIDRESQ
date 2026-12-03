package com.rapidresq.common.service;

import static com.rapidresq.admin.service.AuditService.details;

import java.time.Clock;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.dto.UserDtos.ChangePasswordRequest;
import com.rapidresq.admin.dto.UserDtos.RegisterRequest;
import com.rapidresq.admin.dto.UserDtos.UpdateProfileRequest;
import com.rapidresq.admin.dto.UserDtos.UserResponse;
import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.security.AuthRateLimiter;
import com.rapidresq.common.security.UserPrincipal;

/**
 * Account actions: self-registration, the signed-in user's own profile and password, and the audit entries
 * for sign-in and sign-out. Checking the password itself is done by Spring Security's form login.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final AuthRateLimiter rateLimiter;
    private final Clock clock;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, AuditService auditService,
                       AuthRateLimiter rateLimiter, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /** Public self-registration. The role is always CITIZEN, whatever the request says. */
    @Transactional
    public UserResponse register(RegisterRequest request, String clientIp) {
        String key = "register:" + clientIp;
        rateLimiter.assertAllowed(key);
        rateLimiter.recordAttempt(key);

        String email = User.normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new BusinessRuleException("EMAIL_IN_USE", "An account with this email already exists");
        }
        User user = new User(request.fullName().trim(), email, passwordEncoder.encode(request.password()),
                blankToNull(request.phone()), Role.CITIZEN);
        userRepository.save(user);
        auditService.record(user, AuditAction.USER_REGISTERED, AuditEntity.USER, user.getId(),
                details("role", Role.CITIZEN));
        return UserResponse.from(user);
    }

    public void recordLoginSuccess(UserPrincipal user) {
        userRepository.updateLastLogin(user.id(), clock.instant());
        auditService.record(user, AuditAction.LOGIN_SUCCEEDED, AuditEntity.AUTH, user.id(), null);
    }

    public void recordLoginFailure(String email, String reason) {
        auditService.recordAnonymous(User.normalizeEmail(email), AuditAction.LOGIN_FAILED, AuditEntity.AUTH,
                details("reason", reason));
    }

    public void recordRoleMismatch(String email, Role chosenRole) {
        auditService.recordAnonymous(email, AuditAction.LOGIN_FAILED, AuditEntity.AUTH,
                details("reason", "ROLE_MISMATCH", "selectedRole", chosenRole));
    }

    public void recordLogout(UserPrincipal user) {
        auditService.record(user, AuditAction.LOGOUT, AuditEntity.AUTH, user.id(), null);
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
        auditService.record(principal, AuditAction.PROFILE_UPDATED, AuditEntity.USER, user.getId(), null);
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse changePassword(UserPrincipal principal, ChangePasswordRequest request) {
        User user = load(principal.id());
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("CURRENT_PASSWORD_INCORRECT", "Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        auditService.record(principal, AuditAction.PASSWORD_CHANGED, AuditEntity.USER, user.getId(), null);
        return UserResponse.from(user);
    }

    private User load(Long id) {
        return userRepository.findWithTeamById(id).orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
