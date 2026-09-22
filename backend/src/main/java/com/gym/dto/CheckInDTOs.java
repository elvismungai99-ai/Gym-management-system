package com.gym.dto;

import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

public class CheckInDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CheckInRequest {
        @NotNull(message = "Member profile ID is required")
        private UUID memberProfileId;
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CheckInResponse {
        private UUID id;
        private UUID memberProfileId;
        private String memberCode;
        private String memberName;
        private String phone;
        private LocalDateTime checkInTime;
        private String checkedInBy;
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MemberSearchResponse {
        private UUID memberProfileId;
        private UUID userId;
        private String memberCode;
        private String fullName;
        private String phone;
        private String email;
        private String avatarUrl;
        private String subscriptionStatus; // ACTIVE, EXPIRING_SOON, EXPIRED, NO_PLAN
        private String planName;
        private LocalDate planEndDate;
        private Long daysRemaining;
        private String assignedTrainerName;
        private LocalDateTime lastCheckIn;
    }
}
