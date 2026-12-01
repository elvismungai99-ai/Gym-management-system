package com.gym.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import com.gym.entity.UserStatus;

public class CheckInDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CheckInRequest {
        @NotNull(message = "Member profile ID is required")
        private UUID memberProfileId;

        @Size(max = 500, message = "Notes must be 500 characters or fewer")
        private String notes;

        /** Manager override for members whose membership does not currently grant entry. */
        private Boolean override;

        @Size(max = 255, message = "Override reason must be 255 characters or fewer")
        private String overrideReason;

        public CheckInRequest(UUID memberProfileId, String notes) {
            this.memberProfileId = memberProfileId;
            this.notes = notes;
        }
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
        private LocalDateTime checkOutTime;
        private String checkedInBy;
        private String notes;
        private boolean accessOverride;
        private String overrideReason;
        private String subscriptionStatus;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QrCheckInRequest {
        @jakarta.validation.constraints.NotBlank(message = "QR payload or member code is required")
        private String qrPayload;
        private String notes;
        private Boolean override;
        private String overrideReason;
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
        private String subscriptionStatus; // ACTIVE, EXPIRING_SOON, EXPIRED, FROZEN, PAST_DUE, CANCELLED, NOT_STARTED, NO_PLAN
        private String planName;
        private LocalDate planEndDate;
        private Long daysRemaining;
        private String assignedTrainerName;
        private LocalDateTime lastCheckIn;
        /** Whether the member may enter without a manager override. */
        private boolean accessGranted;
        private boolean waiverSigned;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TrainerCheckInRequest {
        @Size(max = 500, message = "Notes must be 500 characters or fewer")
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TrainerRegisterEntry {
        private UUID trainerId;
        private String fullName;
        private String email;
        private String phone;
        private UserStatus status;
        private boolean checkedInToday;
        private UUID checkInId;
        private LocalDateTime checkInTime;
        private LocalDateTime checkOutTime;
        private String checkedInBy;
        private String notes;
        private long monthlyClockIns;
        private long assignedMembersCount;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MemberRegisterEntry {
        private UUID memberProfileId;
        private UUID userId;
        private String memberCode;
        private String fullName;
        private String email;
        private String phone;
        private String assignedTrainerName;
        private String subscriptionStatus;
        private String planName;
        private BigDecimal planPrice;
        private LocalDate planEndDate;
        private Long daysRemaining;
        private boolean accessGranted;
        private boolean checkedInToday;
        private LocalDateTime todayCheckInTime;
        private String checkedInBy;
        private long subscriptionCheckIns;
        private long totalCheckIns;
        private double attendanceRatePercent;
        private BigDecimal costPerVisit;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AttendanceRegisterResponse {
        private LocalDate date;
        private int totalTrainers;
        private int presentTrainers;
        private int totalMembers;
        private int presentMembers;
        private List<TrainerRegisterEntry> trainers;
        private List<MemberRegisterEntry> members;
    }
}
