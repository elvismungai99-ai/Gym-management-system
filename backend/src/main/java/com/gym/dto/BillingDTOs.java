package com.gym.dto;

import com.gym.entity.DunningAttempt;
import com.gym.entity.DunningStatus;
import com.gym.entity.MemberSubscription;
import com.gym.entity.User;
import com.gym.entity.InvoiceStatus;
import com.gym.entity.PaymentMethod;
import com.gym.entity.SubscriptionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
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
        private String gateway;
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
        private String gateway;
        private String transactionId;
        private String status;
        private String currency;
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ProrationPreviewResponse {
        private UUID subscriptionId;
        private String currentPlanName;
        private BigDecimal currentPlanPrice;
        private Integer remainingDays;
        private BigDecimal dailyRate;
        private BigDecimal unusedCredit;
        private String newPlanName;
        private BigDecimal newPlanPrice;
        private BigDecimal netChargeToday;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UpgradePlanRequest {
        @NotNull(message = "New plan ID is required")
        private UUID newPlanId;
        private String paymentMethodToken;
        private String gateway;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class FreezeSubscriptionRequest {
        private LocalDate freezeStartDate;
        private LocalDate expectedResumeDate;
        @NotBlank(message = "Reason is required")
        private String reason;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CancelSubscriptionRequest {
        private Boolean immediately;
        @NotBlank(message = "Reason is required")
        private String reason;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SubscriptionResponse {
        private UUID id;
        private UUID memberProfileId;
        private String memberName;
        private String memberCode;
        private UUID planId;
        private String planName;
        private BigDecimal planPrice;
        private LocalDate startDate;
        private LocalDate endDate;
        private SubscriptionStatus status;
        private Boolean autoRenew;
        private String billingCycle;
        private LocalDate freezeStartDate;
        private LocalDate freezeEndDate;
        private String freezeReason;
        private Boolean cancelAtPeriodEnd;
        private LocalDateTime cancelledAt;
        private Integer daysRemaining;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class HostedCheckoutRequest {
        @NotNull(message = "Plan ID is required")
        private UUID planId;
        private String gateway; // "STRIPE", "MPESA", "MANUAL"
        private String phone;
        private String currency;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TokenizeCardRequest {
        @NotNull(message = "Plan ID is required")
        private UUID planId;
        @NotBlank(message = "Payment method token is required")
        private String paymentMethodToken;
        private String cardBrand;
        private String cardLast4;
        private Integer expMonth;
        private Integer expYear;
        private String gateway;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class InvoiceResponse {
        private UUID id;
        private String invoiceNumber;
        private UUID memberProfileId;
        private String memberName;
        private String memberCode;
        private String planName;
        private BigDecimal subtotal;
        private BigDecimal discountAmount;
        private BigDecimal taxAmount;
        private BigDecimal totalAmount;
        private String currency;
        private InvoiceStatus status;
        private LocalDateTime issueDate;
        private LocalDateTime paidAt;
        private String paymentMethod;
        private List<InvoiceLineItemResponse> lineItems;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class InvoiceLineItemResponse {
        private UUID id;
        private String description;
        private Integer quantity;
        private BigDecimal unitPrice;
        private BigDecimal amount;
        private Boolean isProratedCredit;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class DunningAttemptResponse {
        private UUID id;
        private UUID subscriptionId;
        private String memberName;
        private String memberEmail;
        private String planName;
        private Integer attemptNumber;
        private Integer maxAttempts;
        private LocalDateTime attemptDate;
        private LocalDate nextRetryDate;
        private DunningStatus status;
        private String failureReason;

        public static DunningAttemptResponse from(DunningAttempt attempt) {
            MemberSubscription sub = attempt.getSubscription();
            User user = sub != null && sub.getMemberProfile() != null ? sub.getMemberProfile().getUser() : null;
            return DunningAttemptResponse.builder()
                    .id(attempt.getId())
                    .subscriptionId(sub != null ? sub.getId() : null)
                    .memberName(user != null ? user.getFullName() : "Unknown member")
                    .memberEmail(user != null ? user.getEmail() : null)
                    .planName(sub != null && sub.getPlan() != null ? sub.getPlan().getName() : null)
                    .attemptNumber(attempt.getAttemptNumber())
                    .maxAttempts(attempt.getMaxAttempts())
                    .attemptDate(attempt.getAttemptDate())
                    .nextRetryDate(attempt.getNextRetryDate())
                    .status(attempt.getStatus())
                    .failureReason(attempt.getFailureReason())
                    .build();
        }
    }
}
