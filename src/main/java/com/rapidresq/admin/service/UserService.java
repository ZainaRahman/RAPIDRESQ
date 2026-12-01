package com.rapidresq.admin.service;

import java.util.Objects;

import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.dto.UserDtos.CreateUserRequest;
import com.rapidresq.admin.dto.UserDtos.UpdateUserRequest;
import com.rapidresq.admin.dto.UserDtos.UserResponse;
import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.common.exception.BadRequestException;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.service.AuthService;
import com.rapidresq.common.web.PageResponse;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

import static com.rapidresq.admin.service.AuditService.details;


@Service
public class UserService {

    private final UserRepository userRepository;
    private final RescueTeamRepository teamRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public UserService(UserRepository userRepository, RescueTeamRepository teamRepository,
                       PasswordEncoder passwordEncoder, AuditService auditService) {
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> search(String q, Role role, Boolean active, Pageable pageable) {
        String pattern = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase() + "%";
        return PageResponse.of(userRepository.search(pattern, role, active, pageable), UserResponse::from);
    }

    @Transactional(readOnly = true)
    public UserResponse get(Long id) {
        return UserResponse.from(load(id));
    }

    @Transactional
    public UserResponse create(UserPrincipal admin, CreateUserRequest request) {
        String email = User.normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new BusinessRuleException("EMAIL_IN_USE", "An account with this email already exists");
        }
        User user = new User(request.fullName().trim(), email, passwordEncoder.encode(request.password()),
                AuthService.blankToNull(request.phone()), request.role());
        user.setTeam(resolveTeam(request.role(), request.teamId()));
        userRepository.save(user);
        auditService.record(admin, AuditAction.USER_CREATED, AuditEntity.USER, user.getId(),
                details("email", email, "role", request.role(), "teamId", request.teamId()));
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse update(UserPrincipal admin, Long id, UpdateUserRequest request) {
        User user = load(id);
        Role previousRole = user.getRole();
        Long previousTeam = user.getTeamIdOrNull();
        if (user.getId().equals(admin.id()) && request.role() != Role.ADMIN) {
            throw new BusinessRuleException("SELF_DEMOTION", "Administrators cannot remove their own admin role");
        }
        user.setFullName(request.fullName().trim());
        user.setPhone(AuthService.blankToNull(request.phone()));
        user.setRole(request.role());
        user.setTeam(resolveTeam(request.role(), request.teamId()));
        if (previousRole != request.role()) {
            user.revokeTokens();
            auditService.record(admin, AuditAction.USER_ROLE_CHANGED, AuditEntity.USER, id,
                    details("from", previousRole, "to", request.role()));
        }
        auditService.record(admin, AuditAction.USER_UPDATED, AuditEntity.USER, id,
                details("teamFrom", previousTeam, "teamTo", request.teamId()));
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse setActive(UserPrincipal admin, Long id, boolean active) {
        User user = load(id);
        if (user.getId().equals(admin.id()) && !active) {
            throw new BusinessRuleException("SELF_DEACTIVATION", "Administrators cannot deactivate their own account");
        }
        if (user.isActive() != active) {
            user.setActive(active);
            if (!active) {
                user.revokeTokens();
            }
            auditService.record(admin, active ? AuditAction.USER_ACTIVATED : AuditAction.USER_DEACTIVATED,
                    AuditEntity.USER, id, null);
        }
        return UserResponse.from(user);
    }

    private RescueTeam resolveTeam(Role role, Long teamId) {
        if (role == Role.RESCUE_TEAM) {
            if (teamId == null) {
                throw new BadRequestException("TEAM_REQUIRED", "Rescue team accounts must belong to a team");
            }
            return teamRepository.findById(teamId).orElseThrow(() -> new ResourceNotFoundException("Rescue team", teamId));
        }
        if (Objects.nonNull(teamId)) {
            throw new BadRequestException("TEAM_NOT_ALLOWED", "Only rescue team accounts can belong to a team");
        }
        return null;
    }

    private User load(Long id) {
        return userRepository.findWithTeamById(id).orElseThrow(() -> new ResourceNotFoundException("User", id));
    }
}
