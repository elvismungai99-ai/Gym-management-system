package com.gym.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.time.LocalDate;
import java.util.UUID;

public class MemberDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreateMemberRequest {
        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        private String email;

        @NotBlank(message = "Password is required")
        private String password;

        @NotBlank(message = "First name is required")
        private String firstName;

        @NotBlank(message = "Last name is required")
        private String lastName;

        private String phone;
        private LocalDate dateOfBirth;
        private String gender;
        private String emergencyContactName;
        private String emergencyContactPhone;
        private UUID assignedTrainerId;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MemberDetailResponse {
        private UUID memberProfileId;
        private UUID userId;
        private String memberCode;
        private String firstName;
        private String lastName;
        private String fullName;
        private String email;
        private String phone;
        private String avatarUrl;
        private LocalDate dateOfBirth;
        private String gender;
        private String emergencyContactName;
        private String emergencyContactPhone;
        private UUID assignedTrainerId;
        private String assignedTrainerName;
        private LocalDate joinDate;
        private String subscriptionStatus;
        private String currentPlanName;
        private LocalDate currentPlanEndDate;
        private Long daysRemaining;
        private long totalCheckIns;
    }
}
