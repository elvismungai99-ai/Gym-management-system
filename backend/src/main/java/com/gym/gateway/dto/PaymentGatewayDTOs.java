package com.gym.gateway.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

public class PaymentGatewayDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CheckoutSessionRequest {
        private UUID memberProfileId;
        private UUID planId;
        private String planName;
        private BigDecimal amount;
        private String currency; // "USD", "KES", "EUR"
        private String customerEmail;
        private String customerName;
        private String customerPhone;
        private String successUrl;
        private String cancelUrl;
        private String idempotencyKey;
        private Map<String, String> metadata;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class HostedCheckoutResponse {
        private String sessionId;
        private String checkoutUrl;
        private String gateway;
        private String currency;
        private BigDecimal amount;
        private LocalDateTime expiresAt;
        private String instructions;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ChargeTokenRequest {
        private String paymentMethodToken;
        private String customerToken;
        private BigDecimal amount;
        private String currency;
        private String customerEmail;
        private String description;
        private String idempotencyKey;
        private Map<String, String> metadata;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaymentResult {
        private boolean success;
        private String transactionId;
        private BigDecimal amount;
        private String currency;
        private String gateway;
        private String paymentMethodDetails; // e.g. "Visa **** 4242" or "M-Pesa 2547***123"
        private String receiptReference;
        private String errorMessage;
        private LocalDateTime processedAt;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RefundRequest {
        private String transactionId;
        private BigDecimal amount;
        private String reason;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RefundResult {
        private boolean success;
        private String refundId;
        private BigDecimal amountRefunded;
        private String errorMessage;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WebhookValidationResult {
        private boolean valid;
        private String eventId;
        private String eventType;
        private String resourceId;
        private String payload;
        private String errorMessage;
        private Map<String, Object> eventData;
    }
}

