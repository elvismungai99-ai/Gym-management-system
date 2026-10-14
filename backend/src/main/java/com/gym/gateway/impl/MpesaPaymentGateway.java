package com.gym.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.gateway.PaymentGateway;
import com.gym.gateway.dto.PaymentGatewayDTOs.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class MpesaPaymentGateway implements PaymentGateway {

    @Value("${gym.payment.mpesa.business-short-code:174379}")
    private String businessShortCode;

    @Value("${gym.payment.mpesa.passkey:bfb279f9aa9bdbcf158e97dd71a467cd2e0c893059b10f78e6b72ada1ed2c919}")
    private String passkey;

    @Value("${gym.payment.mpesa.security-credential:demo_mpesa_secret}")
    private String securityCredential;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public String getGatewayId() {
        return "MPESA";
    }

    @Override
    public HostedCheckoutResponse createHostedCheckoutSession(CheckoutSessionRequest request) {
        String phone = normalizePhoneNumber(request.getCustomerPhone());
        String checkoutRequestId = "ws_CO_" + DateTimeFormatter.ofPattern("ddMMyyyyHHmmss").format(LocalDateTime.now()) +
                "_" + (System.currentTimeMillis() % 100000);

        log.info("Initiated M-Pesa STK Push / checkout {} for phone {} amount {} {}",
                checkoutRequestId, phone, request.getAmount(), request.getCurrency());

        return HostedCheckoutResponse.builder()
                .sessionId(checkoutRequestId)
                .checkoutUrl("/api/v1/billing/mpesa/pay?checkoutRequestId=" + checkoutRequestId)
                .gateway(getGatewayId())
                .currency("KES")
                .amount(request.getAmount())
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .instructions(String.format("Please check your mobile phone (%s) and enter your M-Pesa PIN to complete payment of KES %s",
                        phone, request.getAmount()))
                .build();
    }

    @Override
    public PaymentResult chargeToken(ChargeTokenRequest request) {
        String phone = normalizePhoneNumber(request.getCustomerEmail() != null && request.getCustomerEmail().matches(".*\\d{9,}.*")
                ? request.getCustomerEmail() : "254712345678");

        log.info("Charging M-Pesa mobile money token/wallet {} for amount {}", phone, request.getAmount());

        boolean isSimulatedFail = request.getPaymentMethodToken() != null && request.getPaymentMethodToken().contains("fail");
        if (isSimulatedFail) {
            return PaymentResult.builder()
                    .success(false)
                    .gateway(getGatewayId())
                    .amount(request.getAmount())
                    .currency("KES")
                    .errorMessage("M-Pesa transaction cancelled by user or insufficient M-Pesa balance")
                    .processedAt(LocalDateTime.now())
                    .build();
        }

        String mpesaReceipt = "QK" + (System.currentTimeMillis() % 100000000) + "AB";
        return PaymentResult.builder()
                .success(true)
                .transactionId(mpesaReceipt)
                .amount(request.getAmount())
                .currency("KES")
                .gateway(getGatewayId())
                .paymentMethodDetails("M-Pesa Mobile Money (" + phone + ")")
                .receiptReference("MPESA-" + mpesaReceipt)
                .processedAt(LocalDateTime.now())
                .build();
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        log.info("Processing M-Pesa B2C reversal for transaction {}", request.getTransactionId());
        String reversalId = "REV" + (System.currentTimeMillis() % 1000000);
        return RefundResult.builder()
                .success(true)
                .refundId(reversalId)
                .amountRefunded(request.getAmount())
                .build();
    }

    @Override
    public WebhookValidationResult validateWebhook(String rawPayload, Map<String, String> headers) {
        String signature = headers.entrySet().stream()
                .filter(e -> "x-mpesa-signature".equalsIgnoreCase(e.getKey()) || "authorization".equalsIgnoreCase(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);

        // Parse Daraja STK Callback payload
        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            JsonNode body = root.path("Body").path("stkCallback");

            String checkoutRequestId = body.path("CheckoutRequestID").asText();
            int resultCode = body.path("ResultCode").asInt(-1);
            String resultDesc = body.path("ResultDesc").asText("Unknown M-Pesa response");

            if (checkoutRequestId == null || checkoutRequestId.isEmpty()) {
                // If it's a generic JSON test event
                checkoutRequestId = root.path("id").asText("mpesa_evt_" + UUID.randomUUID());
            }

            boolean isSuccess = (resultCode == 0);
            String eventType = isSuccess ? "mpesa.stk_callback.success" : "mpesa.stk_callback.failed";

            return WebhookValidationResult.builder()
                    .valid(true)
                    .eventId(checkoutRequestId)
                    .eventType(eventType)
                    .resourceId(checkoutRequestId)
                    .payload(rawPayload)
                    .errorMessage(isSuccess ? null : resultDesc)
                    .build();
        } catch (Exception e) {
            return WebhookValidationResult.builder()
                    .valid(false)
                    .errorMessage("Failed to parse M-Pesa callback JSON: " + e.getMessage())
                    .build();
        }
    }

    private String normalizePhoneNumber(String phone) {
        if (phone == null || phone.trim().isEmpty()) {
            return "254700000000";
        }
        String clean = phone.replaceAll("[^0-9]", "");
        if (clean.startsWith("0")) {
            clean = "254" + clean.substring(1);
        } else if (clean.startsWith("7") || clean.startsWith("1")) {
            clean = "254" + clean;
        }
        return clean;
    }
}

