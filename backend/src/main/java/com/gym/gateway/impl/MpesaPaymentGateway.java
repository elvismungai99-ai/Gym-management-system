package com.gym.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.gateway.PaymentGateway;
import com.gym.gateway.WebhookHeaders;
import com.gym.gateway.dto.PaymentGatewayDTOs.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Component
public class MpesaPaymentGateway implements PaymentGateway {

    @Value("${gym.payment.mpesa.business-short-code:174379}")
    private String businessShortCode;

    @Value("${gym.payment.mpesa.passkey:bfb279f9aa9bdbcf158e97dd71a467cd2e0c893059b10f78e6b72ada1ed2c919}")
    private String passkey;

    @Value("${gym.payment.mpesa.security-credential:demo_mpesa_secret}")
    private String securityCredential;

    @Value("${gym.payment.mpesa.callback-token:}")
    private String callbackToken;

    @Value("${gym.payment.mpesa.allowed-ips:}")
    private String allowedIpsCsv;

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

    /**
     * Safaricom Daraja does not sign STK callbacks, so authenticity is established by:
     *  1. a high-entropy secret token embedded in the registered CallBackURL, compared in
     *     constant time, and
     *  2. optionally, an allowlist of Safaricom callback source IPs.
     * Callbacks without a CheckoutRequestID are rejected (no synthetic IDs, which would
     * defeat idempotency).
     */
    @Override
    public WebhookValidationResult validateWebhook(String rawPayload, Map<String, String> headers) {
        if (callbackToken == null || callbackToken.isBlank()) {
            return invalid("M-Pesa callback token is not configured");
        }

        String presentedToken = header(headers, WebhookHeaders.CALLBACK_TOKEN);
        if (presentedToken == null || !MessageDigest.isEqual(
                presentedToken.getBytes(StandardCharsets.UTF_8), callbackToken.getBytes(StandardCharsets.UTF_8))) {
            return invalid("Invalid M-Pesa callback token");
        }

        Set<String> allowedIps = parseAllowedIps();
        if (!allowedIps.isEmpty()) {
            String sourceIp = header(headers, WebhookHeaders.CLIENT_IP);
            if (sourceIp == null || !allowedIps.contains(sourceIp)) {
                return invalid("M-Pesa callback from non-allowlisted IP " + sourceIp);
            }
        }

        try {
            JsonNode body = objectMapper.readTree(rawPayload).path("Body").path("stkCallback");
            String checkoutRequestId = body.path("CheckoutRequestID").asText("");
            if (checkoutRequestId.isBlank()) {
                return invalid("M-Pesa callback is missing CheckoutRequestID");
            }

            int resultCode = body.path("ResultCode").asInt(-1);
            String resultDesc = body.path("ResultDesc").asText("Unknown M-Pesa response");
            boolean isSuccess = (resultCode == 0);

            return WebhookValidationResult.builder()
                    .valid(true)
                    .eventId(checkoutRequestId)
                    .eventType(isSuccess ? "mpesa.stk_callback.success" : "mpesa.stk_callback.failed")
                    .resourceId(checkoutRequestId)
                    .payload(rawPayload)
                    .errorMessage(isSuccess ? null : resultDesc)
                    .build();
        } catch (Exception e) {
            return invalid("Malformed M-Pesa callback payload");
        }
    }

    @Override
    public boolean isSimulated() {
        // STK push / charge calls are simulated until the Daraja HTTP client is integrated
        return true;
    }

    private Set<String> parseAllowedIps() {
        if (allowedIpsCsv == null || allowedIpsCsv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(allowedIpsCsv.split(","))
                .map(String::trim)
                .filter(ip -> !ip.isEmpty())
                .collect(Collectors.toSet());
    }

    private static String header(Map<String, String> headers, String name) {
        if (headers == null) return null;
        return headers.entrySet().stream()
                .filter(e -> name.equalsIgnoreCase(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    private static WebhookValidationResult invalid(String reason) {
        return WebhookValidationResult.builder().valid(false).errorMessage(reason).build();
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

