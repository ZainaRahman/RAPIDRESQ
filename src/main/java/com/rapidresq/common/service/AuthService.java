package com.rapidresq.common.service;

import com.rapidresq.admin.dto.UserDtos.*;
import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.InvalidCredentialsException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.exception.RoleMismatchException;
import com.rapidresq.common.security.AuthRateLimiter;
import com.rapidresq.common.security.JwtService;
import com.rapidresq.common.security.UserPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

import static com.rapidresq.admin.service.AuditService.details;

@Service
public class AuthService {


    private final String dummyHash;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;
    private final AuthRateLimiter rateLimiter;
    private final Clock clock;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
                       AuditService auditService, AuthRateLimiter rateLimiter, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("timing-equalisation-placeholder");
    }

    /** Public self-registration. The role is always CITIZEN, regardless of the request. */
    @Transactional
    public AuthResponse register(RegisterRequest request, String clientIp) {
        String key = "register:" + clientIp;
        rateLimiter.assertAllowed(key);
        rateLimiter.recordAttempt(key);
        String email = User.normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new BusinessRuleException("EMAIL_IN_USE", "An account with this email already exists");
        }
        User user = new User(request.fullName().trim(), email, passwordEncoder.encode(request.password()),
                blankToNull(request.phone()), Role.CITIZEN);
        user.setLastLoginAt(clock.instant());
        userRepository.save(user);
        auditService.record(user, AuditAction.USER_REGISTERED, AuditEntity.USER, user.getId(),
                details("role", Role.CITIZEN));
        return issue(user);
    }

    /**
     * Not transactional on purpose: failed attempts must be audited even though the request fails.
     */
    public AuthResponse login(LoginRequest request, String clientIp) {
        String key = "login:" + clientIp;
        rateLimiter.assertAllowed(key);
        String email = User.normalizeEmail(request.email());
        User user = userRepository.findByEmail(email).orElse(null);
        boolean passwordMatches = passwordEncoder.matches(request.password(),
                user == null ? dummyHash : user.getPasswordHash());
        if (user == null || !passwordMatches || !user.isActive()) {
            rateLimiter.recordAttempt(key);
            String reason = user == null ? "UNKNOWN_ACCOUNT" : !passwordMatches ? "BAD_PASSWORD" : "ACCOUNT_DISABLED";
            auditService.recordAnonymous(email, AuditAction.LOGIN_FAILED, AuditEntity.AUTH, details("reason", reason));
            throw new InvalidCredentialsException();
        }
        if (request.role() != null && request.role() != user.getRole()) {
            auditService.recordAnonymous(email, AuditAction.LOGIN_FAILED, AuditEntity.AUTH,
                    details("reason", "ROLE_MISMATCH", "selectedRole", request.role()));
            throw new RoleMismatchException(roleLabel(user.getRole()));
        }
        rateLimiter.reset(key);
        user.setLastLoginAt(clock.instant());
        userRepository.updateLastLogin(user.getId(), user.getLastLoginAt());
        auditService.record(user, AuditAction.LOGIN_SUCCEEDED, AuditEntity.AUTH, user.getId(), null);
        return issue(user);
    }

    /** Revokes every token issued to the user so far (stateless JWTs are invalidated by version). */
    @Transactional
    public void logout(UserPrincipal principal) {
        User user = load(principal.id());
        user.revokeTokens();
        auditService.record(principal, AuditAction.LOGOUT, AuditEntity.AUTH, user.getId(), null);
    }

    @Transactional(readOnly = true)
    public UserResponse me(UserPrincipal principal) {
        return UserResponse.from(userRepository.findWithTeamById(principal.id())
                .orElseThrow(() -> new ResourceNotFoundException("User", principal.id())));
    }

    @Transactional
    public UserResponse updateProfile(UserPrincipal principal, UpdateProfileRequest request) {
        User user = userRepository.findWithTeamById(principal.id())
                .orElseThrow(() -> new ResourceNotFoundException("User", principal.id()));
        user.setFullName(request.fullName().trim());
        user.setPhone(blankToNull(request.phone()));
        auditService.record(principal, AuditAction.PROFILE_UPDATED, AuditEntity.USER, user.getId(), null);
        return UserResponse.from(user);
    }

    /** Changes the password, revokes existing sessions and returns a fresh token for the current client. */
    @Transactional
    public AuthResponse changePassword(UserPrincipal principal, ChangePasswordRequest request) {
        User user = userRepository.findWithTeamById(principal.id())
                .orElseThrow(() -> new ResourceNotFoundException("User", principal.id()));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("CURRENT_PASSWORD_INCORRECT", "Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.revokeTokens();
        auditService.record(principal, AuditAction.PASSWORD_CHANGED, AuditEntity.USER, user.getId(), null);
        userRepository.flush();
        return issue(user);
    }

    private AuthResponse issue(User user) {
        JwtService.IssuedToken token = jwtService.issue(user);
        return new AuthResponse(token.token(), "Bearer", token.expiresAt(), UserResponse.from(user));
    }

    private User load(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    public static String roleLabel(Role role) {
        return switch (role) {
            case CITIZEN -> "Citizen";
            case OPERATOR -> "Operator";
            case RESCUE_TEAM -> "Rescue team";
            case ADMIN -> "Administrator";
        };
    }

    public static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
