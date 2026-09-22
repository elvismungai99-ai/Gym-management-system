package com.gym.dto;

import com.gym.entity.PaymentMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

public class BillingDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreatePlanRequest {
        @NotBlank(message = "Plan name is required")
        private String name;
        private String description;

        @NotNull(message = "Duration in days is required")
        @Positive(message = "Duration must be positive")
        private Integer durationDays;

        @NotNull(message = "Price is required")
        @Positive(message = "Price must be positive")
        private BigDecimal price;

        private Boolean isPopular;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RecordPaymentRequest {
        @NotNull(message = "Member profile ID is required")
        private UUID memberProfileId;

        @NotNull(message = "Plan ID is required")
        private UUID planId;

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be positive")
        private BigDecimal amount;

        @NotNull(message = "Payment method is required")
        private PaymentMethod paymentMethod;

        private LocalDate startDate;
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaymentResponse {
        private UUID id;
        private UUID memberProfileId;
        private String memberName;
        private String memberCode;
        private String planName;
        private BigDecimal amount;
        private PaymentMethod paymentMethod;
        private String invoiceNumber;
        private LocalDateTime paymentDate;
        private String recordedByName;
        private String notes;
    }
}
