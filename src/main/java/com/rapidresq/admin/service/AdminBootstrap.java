package com.rapidresq.admin.service;

import static com.rapidresq.admin.service.AuditService.details;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.dto.UserDtos;
import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;

/**
 * Creates the first administrator account on start-up, so a fresh production database is usable.
 * Set ADMIN_EMAIL and ADMIN_PASSWORD (and optionally ADMIN_NAME). It only runs while no administrator
 * exists yet, so restarting never changes an existing account. Runs after the development demo data.
 */
@Component
@Order(2) // after DevDataSeeder
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final String email;
    private final String password;
    private final String fullName;

    public AdminBootstrap(UserRepository userRepository, PasswordEncoder passwordEncoder, AuditService auditService,
                          @Value("${app.admin.email:}") String email,
                          @Value("${app.admin.password:}") String password,
                          @Value("${app.admin.name:System Administrator}") String fullName) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.email = User.normalizeEmail(email);
        this.password = password;
        this.fullName = fullName;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            return; // not configured
        }
        if (userRepository.countByRole(Role.ADMIN) > 0) {
            log.info("An administrator already exists; ADMIN_EMAIL is ignored");
            return;
        }
        if (userRepository.existsByEmail(email)) {
            log.warn("ADMIN_EMAIL {} already belongs to a non-admin account; no administrator was created", email);
            return;
        }
        if (!password.matches(UserDtos.PASSWORD_REGEX)) {
            log.error("ADMIN_PASSWORD is too weak: {}. No administrator was created", UserDtos.PASSWORD_MESSAGE);
            return;
        }
        User admin = userRepository.save(new User(fullName.trim(), email, passwordEncoder.encode(password), null,
                Role.ADMIN));
        auditService.record(admin, AuditAction.USER_CREATED, AuditEntity.USER, admin.getId(),
                details("role", Role.ADMIN, "source", "ADMIN_EMAIL"));
        log.info("Created the first administrator account {}", email);
    }
}
