package com.gym.dto;

import com.gym.entity.InvitationStatus;
import com.gym.entity.Role;
import com.gym.entity.UserStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

public class StaffDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StaffResponse {
        private UUID id;
        private String email;
        private String firstName;
        private String lastName;
        private String fullName;
        private String phone;
        private Role role;
        private UserStatus status;
        private LocalDateTime lastLoginAt;
        private LocalDateTime createdAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class InviteStaffRequest {
        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        private String email;

        @NotBlank(message = "First name is required")
        private String firstName;

        @NotBlank(message = "Last name is required")
        private String lastName;

        @NotNull(message = "Role is required")
        private Role role;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StaffInvitationResponse {
        private UUID id;
        private String email;
        private String firstName;
        private String lastName;
        private Role role;
        private String token;
        private InvitationStatus status;
        private String invitedByName;
        private String invitedByEmail;
        private LocalDateTime expiresAt;
        private LocalDateTime createdAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateStaffRoleRequest {
        @NotNull(message = "Role is required")
        private Role role;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateStaffStatusRequest {
        @NotNull(message = "Status is required")
        private UserStatus status;
    }
}

