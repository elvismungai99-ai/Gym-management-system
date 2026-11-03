package com.gym.dto;

import com.gym.entity.MpesaPaymentPurpose;
import com.gym.entity.MpesaPaymentStatus;
import com.gym.entity.InvoiceStatus;
import com.gym.entity.PaymentMethod;
import com.gym.entity.SubscriptionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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
    public static class UpdatePlanRequest {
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
        private Boolean isActive;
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

        /** Defaults to the plan price. */
        @Positive(message = "Amount must be positive")
        private BigDecimal amount;

        /** CASH, or MPESA for a Paybill/Till payment the member already made. */
        @NotNull(message = "Payment method is required")
        private PaymentMethod paymentMethod;

        /** Required for MPESA: receipt code from the confirmation SMS, e.g. QKJ4ABC123. */
        @Size(max = 20, message = "M-Pesa code is too long")
        private String mpesaReceipt;

        private LocalDate startDate;

        @Size(max = 500, message = "Notes must be 500 characters or fewer")
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CashPaymentRequest {
        private UUID memberProfileId;

        @NotNull(message = "Plan ID is required")
        private UUID planId;

        @Size(max = 500, message = "Notes must be 500 characters or fewer")
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MpesaDirectPaymentRequest {
        private UUID memberProfileId;

        @NotNull(message = "Plan ID is required")
        private UUID planId;

        @NotBlank(message = "M-Pesa confirmation code is required")
        @Size(max = 20, message = "M-Pesa code is too long")
        private String mpesaReceipt;

        @Size(max = 20, message = "Phone number is too long")
        private String phone;

        @Size(max = 500, message = "Notes must be 500 characters or fewer")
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

        private PaymentMethod paymentMethod;

        @Size(max = 20, message = "M-Pesa code is too long")
        private String mpesaReceipt;

        public UpgradePlanRequest(UUID newPlanId) {
            this.newPlanId = newPlanId;
        }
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

    /** Send an M-Pesa STK push prompt to the member's phone. */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class InitiateMpesaPaymentRequest {
        @NotNull(message = "Payment purpose is required")
        private MpesaPaymentPurpose purpose;

        /** Staff only; members always pay for themselves. */
        private UUID memberProfileId;

        /** MEMBERSHIP: plan to buy. UPGRADE: target plan. */
        @NotNull(message = "Plan is required")
        private UUID planId;

        /** UPGRADE only. */
        private UUID subscriptionId;

        @NotBlank(message = "M-Pesa phone number is required")
        @Size(max = 20, message = "Phone number is too long")
        private String phone;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class MpesaPaymentStatusResponse {
        private UUID id;
        private MpesaPaymentStatus status;
        private MpesaPaymentPurpose purpose;
        private UUID memberProfileId;
        private String memberName;
        private String memberCode;
        private String planName;
        private BigDecimal amount;
        /** Masked, e.g. 2547****5678. */
        private String phone;
        private String mpesaReceipt;
        /** Human-readable outcome suitable for the screen. */
        private String message;
        private Integer resultCode;
        private String invoiceNumber;
        private LocalDateTime createdAt;
        private LocalDateTime completedAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaymentOptionsResponse {
        private boolean cash;
        private boolean mpesa;
        /** sandbox | production (null when M-Pesa is not configured). */
        private String mpesaEnvironment;
        private String currency;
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
}
