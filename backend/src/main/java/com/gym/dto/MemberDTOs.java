package com.gym.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

public class MemberDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UpdateMyProfileRequest {
        @Size(max = 50)
        private String phone;
        private LocalDate dateOfBirth;
        @Size(max = 20)
        private String gender;
        @Size(max = 100)
        private String emergencyContactName;
        @Size(max = 50)
        private String emergencyContactPhone;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SignWaiverRequest {
        @NotBlank(message = "Full legal name signature is required")
        @Size(max = 200)
        private String signedFullName;

        @Size(max = 100)
        private String emergencyContactName;

        @Size(max = 50)
        private String emergencyContactPhone;

        @Size(max = 2000)
        private String medicalConditions;

        private boolean parqCleared;

        @AssertTrue(message = "You must accept the liability waiver terms")
        private boolean acceptedTerms;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WaiverStatusResponse {
        private boolean signed;
        private String currentVersion;
        private String signedFullName;
        private String emergencyContactName;
        private String emergencyContactPhone;
        private String medicalConditions;
        private boolean parqCleared;
        private LocalDateTime signedAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class QrPassResponse {
        private String memberCode;
        private String fullName;
        private String qrPayload;
        private long expiresAtEpochSeconds;
        private String subscriptionStatus;
        private String planName;
        private boolean waiverSigned;
    }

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
        private boolean waiverSigned;
    }
}
