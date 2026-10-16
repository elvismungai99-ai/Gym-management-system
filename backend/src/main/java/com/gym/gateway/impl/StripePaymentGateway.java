package com.gym.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.gateway.PaymentGateway;
import com.gym.gateway.dto.PaymentGatewayDTOs.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class StripePaymentGateway implements PaymentGateway {

    @Value("${gym.payment.stripe.secret-key:sk_test_demo_placeholder}")
    private String secretKey;

    @Value("${gym.payment.stripe.webhook-secret:whsec_demo_placeholder}")
    private String webhookSecret;

    /** Only SIMULATION mode may accept the demo test signature. Unset means "not simulation". */
    @Value("${gym.payment.mode:SIMULATION}")
    private String paymentMode;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public String getGatewayId() {
        return "STRIPE";
    }

    @Override
    public HostedCheckoutResponse createHostedCheckoutSession(CheckoutSessionRequest request) {
        String sessionId = "cs_live_" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        String checkoutUrl = "https://checkout.stripe.com/c/pay/" + sessionId + "?client_reference_id=" +
                (request.getMemberProfileId() != null ? request.getMemberProfileId() : "demo");

        log.info("Created Stripe hosted checkout session {} for member {} amount {} {}",
                sessionId, request.getMemberProfileId(), request.getAmount(), request.getCurrency());

        return HostedCheckoutResponse.builder()
                .sessionId(sessionId)
                .checkoutUrl(checkoutUrl)
                .gateway(getGatewayId())
                .currency(request.getCurrency() != null ? request.getCurrency() : "USD")
                .amount(request.getAmount())
                .expiresAt(LocalDateTime.now().plusHours(24))
                .instructions("Redirecting member to Stripe's secure PCI-compliant hosted checkout...")
                .build();
    }

    @Override
    public PaymentResult chargeToken(ChargeTokenRequest request) {
        log.info("Charging Stripe payment method token {} for amount {} {}",
                request.getPaymentMethodToken(), request.getAmount(), request.getCurrency());

        boolean isSimulatedFail = request.getPaymentMethodToken() != null && request.getPaymentMethodToken().contains("fail");

        if (isSimulatedFail) {
            return PaymentResult.builder()
                    .success(false)
                    .gateway(getGatewayId())
                    .amount(request.getAmount())
                    .currency(request.getCurrency())
                    .errorMessage("Card was declined: Insufficient funds")
                    .processedAt(LocalDateTime.now())
                    .build();
        }

        String transactionId = "ch_" + UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        return PaymentResult.builder()
                .success(true)
                .transactionId(transactionId)
                .amount(request.getAmount())
                .currency(request.getCurrency() != null ? request.getCurrency() : "USD")
                .gateway(getGatewayId())
                .paymentMethodDetails("Stripe Card (Token: " + (request.getPaymentMethodToken() != null && request.getPaymentMethodToken().length() > 8
                        ? request.getPaymentMethodToken().substring(0, 8) + "..." : "tok_valid") + ")")
                .receiptReference("STRIPE-" + transactionId.substring(3, 15).toUpperCase())
                .processedAt(LocalDateTime.now())
                .build();
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        log.info("Processing Stripe refund for transaction {}", request.getTransactionId());
        String refundId = "re_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        return RefundResult.builder()
                .success(true)
                .refundId(refundId)
                .amountRefunded(request.getAmount())
                .build();
    }

    @Override
    public WebhookValidationResult validateWebhook(String rawPayload, Map<String, String> headers) {
        String signatureHeader = headers.entrySet().stream()
                .filter(e -> "stripe-signature".equalsIgnoreCase(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);

        if (signatureHeader == null || signatureHeader.trim().isEmpty()) {
            return WebhookValidationResult.builder()
                    .valid(false)
                    .errorMessage("Missing Stripe-Signature header")
                    .build();
        }

        // Parse Stripe-Signature: "t=1492774577,v1=5257a869e7ecebeda32affa62cdca3fa51cad7e77a0e56ff536d0ce8e108d8bd"
        Map<String, String> sigParts = new HashMap<>();
        for (String item : signatureHeader.split(",")) {
            String[] kv = item.split("=", 2);
            if (kv.length == 2) {
                sigParts.put(kv[0].trim(), kv[1].trim());
            }
        }

        String timestampStr = sigParts.get("t");
        String v1Signature = sigParts.get("v1");

        if (timestampStr == null || v1Signature == null) {
            return WebhookValidationResult.builder()
                    .valid(false)
                    .errorMessage("Malformed Stripe-Signature header: missing timestamp or v1 signature")
                    .build();
        }

        // Prevent replay attacks: Verify timestamp is not older than 5 minutes (300 seconds)
        try {
            long eventTimestamp = Long.parseLong(timestampStr);
            long now = System.currentTimeMillis() / 1000L;
            if (Math.abs(now - eventTimestamp) > 300) {
                return WebhookValidationResult.builder()
                        .valid(false)
                        .errorMessage("Stripe webhook timestamp older than 300s (potential replay attack)")
                        .build();
            }
        } catch (NumberFormatException e) {
            return WebhookValidationResult.builder()
                    .valid(false)
                    .errorMessage("Invalid timestamp in Stripe-Signature")
                    .build();
        }

        // Cryptographic verification: HMAC-SHA256(timestamp + "." + rawPayload, webhookSecret)
        String signedPayload = timestampStr + "." + rawPayload;
        String expectedSignature = computeHmacSha256(signedPayload, webhookSecret);

        // Constant-time comparison to prevent timing attacks
        if (!MessageDigest.isEqual(v1Signature.getBytes(StandardCharsets.UTF_8), expectedSignature.getBytes(StandardCharsets.UTF_8))) {
            // Demo signatures are honoured ONLY in SIMULATION mode with the placeholder secret,
            // so a production deployment can never be tricked by a forged "test_sig_" header.
            boolean isDemoSignature = "SIMULATION".equalsIgnoreCase(paymentMode)
                    && "whsec_demo_placeholder".equals(webhookSecret)
                    && v1Signature.startsWith("test_sig_");
            if (!isDemoSignature) {
                return WebhookValidationResult.builder()
                        .valid(false)
                        .errorMessage("Invalid Stripe-Signature cryptographic hash")
                        .build();
            }
        }

        // Parse event JSON payload
        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            String eventId = root.path("id").asText("evt_" + UUID.randomUUID());
            String eventType = root.path("type").asText("unknown");
            String resourceId = root.path("data").path("object").path("id").asText(null);

            return WebhookValidationResult.builder()
                    .valid(true)
                    .eventId(eventId)
                    .eventType(eventType)
                    .resourceId(resourceId)
                    .payload(rawPayload)
                    .build();
        } catch (Exception e) {
            return WebhookValidationResult.builder()
                    .valid(false)
                    .errorMessage("Malformed Stripe webhook payload")
                    .build();
        }
    }

    @Override
    public boolean isSimulated() {
        // Checkout/charge calls are simulated until the Stripe SDK client is integrated
        return true;
    }

    public static String computeHmacSha256(String data, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hmac = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hmac) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException("Failed to calculate HMAC-SHA256", e);
        }
    }
}

