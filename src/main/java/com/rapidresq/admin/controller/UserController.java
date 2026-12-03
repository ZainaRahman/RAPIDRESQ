package com.rapidresq.admin.controller;

import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.rapidresq.admin.dto.UserDtos.AuthResponse;
import com.rapidresq.admin.dto.UserDtos.ChangePasswordRequest;
import com.rapidresq.admin.dto.UserDtos.CreateUserRequest;
import com.rapidresq.admin.dto.UserDtos.UpdateProfileRequest;
import com.rapidresq.admin.dto.UserDtos.UpdateUserRequest;
import com.rapidresq.admin.dto.UserDtos.UserResponse;
import com.rapidresq.admin.dto.UserDtos.UserStatusRequest;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.service.UserService;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.service.AuthService;
import com.rapidresq.common.web.PageRequests;
import com.rapidresq.common.web.PageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "Own profile management and administrator user management")
public class UserController {

    private static final Set<String> SORTABLE = Set.of("createdAt", "fullName", "email", "role", "lastLoginAt", "id");

    private final UserService userService;
    private final AuthService authService;

    public UserController(UserService userService, AuthService authService) {
        this.userService = userService;
        this.authService = authService;
    }

    @GetMapping("/me")
    @Operation(summary = "Get own profile")
    public UserResponse me(@AuthenticationPrincipal UserPrincipal principal) {
        return authService.me(principal);
    }

    @PutMapping("/me")
    @Operation(summary = "Update own name and phone")
    public UserResponse updateMe(@AuthenticationPrincipal UserPrincipal principal,
                                 @Valid @RequestBody UpdateProfileRequest request) {
        return authService.updateProfile(principal, request);
    }

    @PutMapping("/me/password")
    @Operation(summary = "Change own password (revokes other sessions)")
    public AuthResponse changePassword(@AuthenticationPrincipal UserPrincipal principal,
                                       @Valid @RequestBody ChangePasswordRequest request) {
        return authService.changePassword(principal, request);
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Search users (admin)")
    public PageResponse<UserResponse> search(@RequestParam(required = false) String q,
                                             @RequestParam(required = false) Role role,
                                             @RequestParam(required = false) Boolean active,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size,
                                             @RequestParam(required = false) String sort) {
        return userService.search(q, role, active, PageRequests.of(page, size, sort, SORTABLE, "createdAt"));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Get a user (admin)")
    public UserResponse get(@PathVariable Long id) {
        return userService.get(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a user with any role (admin)")
    public ResponseEntity<UserResponse> create(@AuthenticationPrincipal UserPrincipal principal,
                                               @Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.create(principal, request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update a user's details, role and team (admin)")
    public UserResponse update(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id,
                               @Valid @RequestBody UpdateUserRequest request) {
        return userService.update(principal, id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activate or deactivate a user (admin)")
    public UserResponse setStatus(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id,
                                  @Valid @RequestBody UserStatusRequest request) {
        return userService.setActive(principal, id, request.active());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Deactivate a user (admin); user records are retained for audit history")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        userService.setActive(principal, id, false);
        return ResponseEntity.noContent().build();
    }
}
