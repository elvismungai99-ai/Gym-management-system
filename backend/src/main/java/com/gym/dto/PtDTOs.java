package com.gym.dto;

import com.gym.entity.PaymentMethod;
import com.gym.entity.PtPackageStatus;
import com.gym.entity.PtSessionStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

public class PtDTOs {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreatePtPackageRequest {
        @NotNull(message = "Member profile ID is required")
        private UUID memberProfileId;

        @NotNull(message = "Trainer ID is required")
        private UUID trainerId;

        @NotBlank(message = "Package name is required")
        private String packageName;

        @Min(value = 1, message = "At least 1 session is required")
        private int totalSessions;

        @NotNull(message = "Price is required")
        @Min(value = 0, message = "Price cannot be negative")
        private BigDecimal pricePaid;

        @Builder.Default
        private PaymentMethod paymentMethod = PaymentMethod.CASH;

        private String mpesaReceipt;
        private LocalDate expiresAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PtPackageResponse {
        private UUID id;
        private UUID memberProfileId;
        private String memberName;
        private String memberCode;
        private UUID trainerId;
        private String trainerName;
        private String packageName;
        private int totalSessions;
        private int remainingSessions;
        private BigDecimal pricePaid;
        private String currency;
        private PaymentMethod paymentMethod;
        private PtPackageStatus status;
        private LocalDate expiresAt;
        private LocalDateTime createdAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SchedulePtSessionRequest {
        @NotNull(message = "PT Package ID is required")
        private UUID ptPackageId;

        @NotNull(message = "Scheduled date/time is required")
        private LocalDateTime scheduledAt;

        @Min(value = 15, message = "Duration must be at least 15 minutes")
        @Builder.Default
        private int durationMinutes = 60;

        private String notes;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PtSessionResponse {
        private UUID id;
        private UUID ptPackageId;
        private String packageName;
        private UUID memberProfileId;
        private String memberName;
        private String memberCode;
        private UUID trainerId;
        private String trainerName;
        private LocalDateTime scheduledAt;
        private int durationMinutes;
        private PtSessionStatus status;
        private String notes;
        private LocalDateTime completedAt;
    }
}
