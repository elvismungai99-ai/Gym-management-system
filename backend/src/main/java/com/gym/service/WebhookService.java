package com.gym.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.entity.*;
import com.gym.exception.WebhookVerificationException;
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
    private final InvoiceNumberGenerator invoiceNumberGenerator;
    private final WebhookEventRecorder webhookEventRecorder;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Transactional
    public WebhookProcessResult processWebhook(String gatewayName, String rawPayload, Map<String, String> headers, String clientProvidedIdempotencyKey) {
        PaymentGateway gateway;
        try {
            gateway = gatewayRegistry.getGateway(gatewayName);
        } catch (IllegalArgumentException e) {
            throw new WebhookVerificationException("Unknown webhook gateway: " + gatewayName);
        }
        if (!gateway.supportsWebhooks()) {
            log.warn("[SECURITY] Rejected webhook addressed to non-webhook gateway {}", gatewayName);
            throw new WebhookVerificationException("Gateway " + gatewayName + " does not accept webhooks");
        }

        // 1. Validate authenticity (signature / callback secret)
        WebhookValidationResult validation = gateway.validateWebhook(rawPayload, headers);
        if (validation == null || !validation.isValid()) {
            String reason = validation != null ? validation.getErrorMessage() : "no validation result";
            log.warn("[SECURITY] Webhook validation failed for {}: {}", gatewayName, reason);
            auditService.log("WEBHOOK_REJECTED", "WEBHOOK", gatewayName,
                    "Rejected unauthenticated webhook: " + reason);
            throw new WebhookVerificationException(reason);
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
            // Recorded in its own transaction: this one is about to roll back so the gateway
            // retries the delivery and no partial business state is committed.
            webhookEventRecorder.markFailed(gatewayName, eventId, validation.getEventType(), rawPayload,
                    idempotencyKey, e.getMessage());
            throw new IllegalStateException("Webhook event could not be processed", e);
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
        // Stripe reports amounts in minor units (cents)
        long minorUnits = dataObj.path("amount_total").asLong(dataObj.path("amount").asLong(0L));

        if (metadataMemberId != null && metadataPlanId != null) {
            UUID memberId = UUID.fromString(metadataMemberId);
            UUID planId = UUID.fromString(metadataPlanId);

            MemberProfile profile = memberProfileRepository.findById(memberId).orElse(null);
            MembershipPlan plan = planRepository.findById(planId).orElse(null);

            if (profile != null && plan != null) {
                BigDecimal amount = minorUnits > 0
                        ? BigDecimal.valueOf(minorUnits).movePointLeft(2)
                        : plan.getPrice();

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
                String invNum = invoiceNumberGenerator.next();
                Payment payment = Payment.builder()
                        .memberProfile(profile)
                        .subscription(savedSub)
                        .amount(amount)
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
                        .subtotal(amount)
                        .totalAmount(amount)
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
            subscriptionRepository.findFirstByGatewaySubscriptionId(subscriptionId)
                    .ifPresent(sub -> {
                        dunningService.initiateDunning(sub, null, "Webhook payment failure notification from " + gatewayName);
                    });
        }
    }

    private void handleSubscriptionCancelled(String gatewayName, JsonNode root) {
        JsonNode dataObj = root.path("data").path("object");
        String subscriptionId = dataObj.path("id").asText(null);

        if (subscriptionId != null) {
            subscriptionRepository.findFirstByGatewaySubscriptionId(subscriptionId)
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

