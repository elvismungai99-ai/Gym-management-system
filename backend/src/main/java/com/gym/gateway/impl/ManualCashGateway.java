package com.gym.gateway.impl;

import com.gym.gateway.PaymentGateway;
import com.gym.gateway.dto.PaymentGatewayDTOs.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class ManualCashGateway implements PaymentGateway {

    @Override
    public String getGatewayId() {
        return "MANUAL";
    }

    @Override
    public HostedCheckoutResponse createHostedCheckoutSession(CheckoutSessionRequest request) {
        String receiptId = "CSH-" + (System.currentTimeMillis() % 10000000);
        return HostedCheckoutResponse.builder()
                .sessionId(receiptId)
                .checkoutUrl("/check-in?cashReceipt=" + receiptId)
                .gateway(getGatewayId())
                .currency(request.getCurrency() != null ? request.getCurrency() : "USD")
                .amount(request.getAmount())
                .expiresAt(LocalDateTime.now().plusDays(7))
                .instructions("Please present this receipt reference at the gym front desk counter to pay with Cash, Physical POS card, or Bank Transfer.")
                .build();
    }

    @Override
    public PaymentResult chargeToken(ChargeTokenRequest request) {
        String txId = "MAN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return PaymentResult.builder()
                .success(true)
                .transactionId(txId)
                .amount(request.getAmount())
                .currency(request.getCurrency() != null ? request.getCurrency() : "USD")
                .gateway(getGatewayId())
                .paymentMethodDetails("Front Desk Counter / Cash")
                .receiptReference("REC-" + txId)
                .processedAt(LocalDateTime.now())
                .build();
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        return RefundResult.builder()
                .success(true)
                .refundId("REF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .amountRefunded(request.getAmount())
                .build();
    }

    /**
     * Counter payments are recorded by authenticated staff, never by an inbound webhook.
     * Accepting unauthenticated callbacks here would let anyone fabricate payments.
     */
    @Override
    public WebhookValidationResult validateWebhook(String rawPayload, Map<String, String> headers) {
        return WebhookValidationResult.builder()
                .valid(false)
                .errorMessage("MANUAL gateway does not accept webhooks")
                .build();
    }

    @Override
    public boolean supportsSelfService() {
        return false;
    }

    @Override
    public boolean supportsWebhooks() {
        return false;
    }
}

