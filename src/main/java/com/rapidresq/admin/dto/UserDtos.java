package com.rapidresq.admin.dto;

import java.time.Instant;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;


public final class UserDtos {


    public static final String PASSWORD_REGEX = "^(?=.*[A-Za-z])(?=.*\\d).{8,72}$";
    public static final String PASSWORD_MESSAGE = "Password must be 8-72 characters and contain a letter and a digit";
    public static final String PHONE_REGEX = "^$|^[+0-9 ()-]{6,30}$";

    private UserDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Size(min = 2, max = 100) String fullName,
            @NotBlank @Email @Size(max = 160) String email,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE) String password,
            @Pattern(regexp = PHONE_REGEX, message = "Phone number is invalid") String phone) {
    }


    public record LoginRequest(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password, Role role) {
    }

    public record AuthResponse(String accessToken, String tokenType, Instant expiresAt, UserResponse user) {
    }

    public record UpdateProfileRequest(
            @NotBlank @Size(min = 2, max = 100) String fullName,
            @Pattern(regexp = PHONE_REGEX, message = "Phone number is invalid") String phone) {
    }

    public record ChangePasswordRequest(
            @NotBlank @Size(max = 72) String currentPassword,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE) String newPassword) {
    }


    public record CreateUserRequest(
            @NotBlank @Size(min = 2, max = 100) String fullName,
            @NotBlank @Email @Size(max = 160) String email,
            @NotBlank @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE) String password,
            @Pattern(regexp = PHONE_REGEX, message = "Phone number is invalid") String phone,
            @NotNull Role role,
            Long teamId) {
    }

    public record UpdateUserRequest(
            @NotBlank @Size(min = 2, max = 100) String fullName,
            @Pattern(regexp = PHONE_REGEX, message = "Phone number is invalid") String phone,
            @NotNull Role role,
            Long teamId) {
    }

    public record UserStatusRequest(@NotNull Boolean active) {
    }

    public record UserResponse(Long id, String fullName, String email, String phone, Role role, boolean active,
                               Long teamId, String teamName, Instant lastLoginAt, Instant createdAt) {

        public static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                    user.getRole(), user.isActive(), user.getTeamIdOrNull(),
                    user.getTeam() == null ? null : user.getTeam().getName(), user.getLastLoginAt(),
                    user.getCreatedAt());
        }
    }
}
