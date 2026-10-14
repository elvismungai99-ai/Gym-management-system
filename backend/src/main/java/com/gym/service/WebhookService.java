package com.gym.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.entity.*;
import com.gym.gateway.PaymentGateway;
import com.gym.gateway.PaymentGatewayRegistry;
import com.gym.gateway.dto.PaymentGatewayDTOs.WebhookValidationResult;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    private final PaymentGatewayRegistry gatewayRegistry;
    private final WebhookEventRepository webhookEventRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final MembershipPlanRepository planRepository;
    private final PaymentRepository paymentRepository;
    private final InvoiceRepository invoiceRepository;
    private final DunningService dunningService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional
    public WebhookProcessResult processWebhook(String gatewayName, String rawPayload, Map<String, String> headers, String clientProvidedIdempotencyKey) {
        PaymentGateway gateway = gatewayRegistry.getGateway(gatewayName);

        // 1. Validate Cryptographic Signature
        WebhookValidationResult validation = gateway.validateWebhook(rawPayload, headers);
        if (!validation.isValid()) {
            log.warn("Webhook validation failed for {}: {}", gatewayName, validation.getErrorMessage());
            throw new SecurityException("Webhook signature verification failed: " + validation.getErrorMessage());
        }

        String eventId = validation.getEventId();
        String idempotencyKey = clientProvidedIdempotencyKey != null ? clientProvidedIdempotencyKey : eventId;

        // 2. Check Idempotency - Has this event already been processed?
        Optional<WebhookEvent> existingEvent = webhookEventRepository.findByGatewayAndEventId(gatewayName, eventId);
        if (existingEvent.isPresent() && "PROCESSED".equalsIgnoreCase(existingEvent.get().getStatus())) {
            log.info("Idempotent duplicate webhook received for gateway {} eventId {}. Skipping duplicate execution.",
                    gatewayName, eventId);
            return WebhookProcessResult.builder()
                    .success(true)
                    .eventId(eventId)
                    .eventType(validation.getEventType())
                    .idempotentDuplicate(true)
                    .message("Event already processed successfully (Idempotent response)")
                    .build();
        }

        // 3. Record Webhook Event in Audit Table
        WebhookEvent webhookEvent = existingEvent.orElseGet(() -> WebhookEvent.builder()
                .gateway(gatewayName)
                .eventId(eventId)
                .idempotencyKey(idempotencyKey)
                .eventType(validation.getEventType())
                .payload(rawPayload)
                .status("RECEIVED")
                .build());

        webhookEventRepository.save(webhookEvent);

        // 4. Dispatch Event Handling
        try {
            handleEvent(gatewayName, validation.getEventType(), rawPayload, validation);
            webhookEvent.setStatus("PROCESSED");
            webhookEvent.setProcessedAt(LocalDateTime.now());
            webhookEventRepository.save(webhookEvent);

            auditService.log("WEBHOOK_PROCESSED", "WEBHOOK", eventId,
                    String.format("Processed %s webhook event '%s' (%s)", gatewayName, validation.getEventType(), eventId));

            return WebhookProcessResult.builder()
                    .success(true)
                    .eventId(eventId)
                    .eventType(validation.getEventType())
                    .idempotentDuplicate(false)
                    .message("Event processed successfully")
                    .build();

        } catch (Exception e) {
            log.error("Error processing webhook {} event {}", gatewayName, eventId, e);
            webhookEvent.setStatus("FAILED");
            webhookEvent.setErrorMessage(e.getMessage());
            webhookEventRepository.save(webhookEvent);
            throw new RuntimeException("Webhook processing error: " + e.getMessage(), e);
        }
    }

    private void handleEvent(String gatewayName, String eventType, String rawPayload, WebhookValidationResult validation) throws Exception {
        JsonNode root = objectMapper.readTree(rawPayload);

        switch (eventType) {
            case "checkout.session.completed":
            case "payment_intent.succeeded":
                handlePaymentSucceeded(gatewayName, root);
                break;

            case "invoice.payment_failed":
                handlePaymentFailed(gatewayName, root);
                break;

            case "customer.subscription.deleted":
                handleSubscriptionCancelled(gatewayName, root);
                break;

            case "mpesa.stk_callback.success":
                handleMpesaSuccess(root);
                break;

            case "mpesa.stk_callback.failed":
                handleMpesaFailed(root);
                break;

            default:
                log.info("Unhandled webhook event type: {}", eventType);
                break;
        }
    }

    private void handlePaymentSucceeded(String gatewayName, JsonNode root) {
        JsonNode dataObj = root.path("data").path("object");
        String metadataMemberId = dataObj.path("metadata").path("memberProfileId").asText(null);
        String metadataPlanId = dataObj.path("metadata").path("planId").asText(null);
        double amount = dataObj.path("amount_total").asDouble(dataObj.path("amount").asDouble(0.0)) / 100.0;
        if (amount == 0.0) {
            amount = dataObj.path("amount").asDouble(49.99);
        }

        if (metadataMemberId != null && metadataPlanId != null) {
            UUID memberId = UUID.fromString(metadataMemberId);
            UUID planId = UUID.fromString(metadataPlanId);

            MemberProfile profile = memberProfileRepository.findById(memberId).orElse(null);
            MembershipPlan plan = planRepository.findById(planId).orElse(null);

            if (profile != null && plan != null) {
                // Activate or renew subscription
                MemberSubscription sub = subscriptionRepository.findTopByMemberProfileIdOrderByEndDateDesc(memberId)
                        .orElse(null);

                LocalDate start = LocalDate.now();
                if (sub != null && sub.getEndDate().isAfter(LocalDate.now())) {
                    start = sub.getEndDate().plusDays(1);
                }
                LocalDate end = start.plusDays(plan.getDurationDays());

                MemberSubscription newSub = MemberSubscription.builder()
                        .memberProfile(profile)
                        .plan(plan)
                        .startDate(start)
                        .endDate(end)
                        .currentPeriodStart(start)
                        .currentPeriodEnd(end)
                        .status(SubscriptionStatus.ACTIVE)
                        .autoRenew(true)
                        .gatewaySubscriptionId(dataObj.path("subscription").asText(null))
                        .gatewayCustomerId(dataObj.path("customer").asText(null))
                        .build();

                MemberSubscription savedSub = subscriptionRepository.save(newSub);

                // Save Payment and Invoice
                String invNum = "INV-" + (System.currentTimeMillis() % 10000000);
                Payment payment = Payment.builder()
                        .memberProfile(profile)
                        .subscription(savedSub)
                        .amount(BigDecimal.valueOf(amount))
                        .paymentMethod(PaymentMethod.STRIPE)
                        .invoiceNumber(invNum)
                        .gateway(gatewayName)
                        .transactionId(dataObj.path("id").asText("tx_" + System.currentTimeMillis()))
                        .status("COMPLETED")
                        .notes("Automated payment from webhook: " + gatewayName)
                        .build();
                paymentRepository.save(payment);

                Invoice invoice = Invoice.builder()
                        .invoiceNumber(invNum)
                        .memberProfile(profile)
                        .subscription(savedSub)
                        .payment(payment)
                        .subtotal(BigDecimal.valueOf(amount))
                        .totalAmount(BigDecimal.valueOf(amount))
                        .status(InvoiceStatus.PAID)
                        .paidAt(LocalDateTime.now())
                        .notes("Paid via " + gatewayName + " webhook")
                        .build();
                invoiceRepository.save(invoice);
            }
        }
    }

    private void handlePaymentFailed(String gatewayName, JsonNode root) {
        JsonNode dataObj = root.path("data").path("object");
        String subscriptionId = dataObj.path("subscription").asText(null);

        if (subscriptionId != null) {
            // Find subscription by gatewaySubscriptionId
            subscriptionRepository.findAll().stream()
                    .filter(s -> subscriptionId.equals(s.getGatewaySubscriptionId()))
                    .findFirst()
                    .ifPresent(sub -> {
                        dunningService.initiateDunning(sub, null, "Webhook payment failure notification from " + gatewayName);
                    });
        }
    }

    private void handleSubscriptionCancelled(String gatewayName, JsonNode root) {
        JsonNode dataObj = root.path("data").path("object");
        String subscriptionId = dataObj.path("id").asText(null);

        if (subscriptionId != null) {
            subscriptionRepository.findAll().stream()
                    .filter(s -> subscriptionId.equals(s.getGatewaySubscriptionId()))
                    .findFirst()
                    .ifPresent(sub -> {
                        sub.setStatus(SubscriptionStatus.CANCELLED);
                        sub.setCancelledAt(LocalDateTime.now());
                        sub.setCancellationReason("Cancelled remotely at gateway (" + gatewayName + ")");
                        subscriptionRepository.save(sub);
                    });
        }
    }

    private void handleMpesaSuccess(JsonNode root) {
        JsonNode callback = root.path("Body").path("stkCallback");
        String checkoutRequestId = callback.path("CheckoutRequestID").asText();
        log.info("Processing successful M-Pesa STK callback for CheckoutRequestID: {}", checkoutRequestId);
    }

    private void handleMpesaFailed(JsonNode root) {
        JsonNode callback = root.path("Body").path("stkCallback");
        String checkoutRequestId = callback.path("CheckoutRequestID").asText();
        String desc = callback.path("ResultDesc").asText();
        log.warn("M-Pesa STK callback reported failure for {}: {}", checkoutRequestId, desc);
    }

    @Transactional(readOnly = true)
    public Page<WebhookEvent> getWebhookEventsPaged(Pageable pageable) {
        return webhookEventRepository.findAllByOrderByCreatedAtDesc(pageable);
    }

    @lombok.Getter
    @lombok.Setter
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    @lombok.Builder
    public static class WebhookProcessResult {
        private boolean success;
        private String eventId;
        private String eventType;
        private boolean idempotentDuplicate;
        private String message;
    }
}

