package com.gym.service;

import com.gym.entity.*;
import com.gym.gateway.PaymentGateway;
import com.gym.gateway.PaymentGatewayRegistry;
import com.gym.gateway.dto.PaymentGatewayDTOs.ChargeTokenRequest;
import com.gym.gateway.dto.PaymentGatewayDTOs.PaymentResult;
import com.gym.repository.DunningAttemptRepository;
import com.gym.repository.InvoiceRepository;
import com.gym.repository.MemberSubscriptionRepository;
import com.gym.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DunningService {

    private final DunningAttemptRepository dunningAttemptRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final EmailService emailService;
    private final AuditService auditService;
    private final InvoiceNumberGenerator invoiceNumberGenerator;

    @Transactional
    public DunningAttempt initiateDunning(MemberSubscription subscription, Invoice invoice, String failureReason) {
        subscription.setStatus(SubscriptionStatus.PAST_DUE);
        subscriptionRepository.save(subscription);

        if (invoice != null) {
            invoice.setStatus(InvoiceStatus.PAST_DUE);
            invoiceRepository.save(invoice);
        }

        // Retry 1 in 2 days
        LocalDate nextRetry = LocalDate.now().plusDays(2);

        DunningAttempt attempt = DunningAttempt.builder()
                .subscription(subscription)
                .invoice(invoice)
                .attemptNumber(1)
                .maxAttempts(3)
                .nextRetryDate(nextRetry)
                .status(DunningStatus.SCHEDULED)
                .failureReason(failureReason)
                .build();

        DunningAttempt saved = dunningAttemptRepository.save(attempt);

        // Notify member of failed charge and dunning schedule
        String memberEmail = subscription.getMemberProfile().getUser().getEmail();
        String memberName = subscription.getMemberProfile().getUser().getFullName();
        String planName = subscription.getPlan().getName();

        emailService.sendPaymentFailedNotice(memberEmail, memberName, planName, nextRetry);
        log.warn("Initiated dunning for member {} on plan {}: reason='{}', next retry={}",
                memberEmail, planName, failureReason, nextRetry);

        auditService.log("DUNNING_INITIATED", "SUBSCRIPTION", subscription.getId().toString(),
                String.format("Payment failed for %s (%s). Dunning process initiated with 3 retry attempts scheduled.",
                        memberName, planName));

        return saved;
    }

    @Scheduled(cron = "0 0 4 * * ?") // Runs daily at 4:00 AM
    @Transactional
    public void processScheduledDunningRetries() {
        LocalDate today = LocalDate.now();
        List<DunningAttempt> dueAttempts = dunningAttemptRepository
                .findByStatusAndNextRetryDateLessThanEqual(DunningStatus.SCHEDULED, today);

        log.info("Processing {} scheduled dunning retries for {}", dueAttempts.size(), today);

        for (DunningAttempt attempt : dueAttempts) {
            executeRetry(attempt, "SYSTEM_SCHEDULER");
        }
    }

    @Transactional
    public DunningAttempt manualRetry(UUID attemptId, String staffEmail) {
        DunningAttempt attempt = dunningAttemptRepository.findById(attemptId)
                .orElseThrow(() -> new com.gym.exception.ResourceNotFoundException("Dunning attempt not found"));

        return executeRetry(attempt, staffEmail != null ? staffEmail : "ADMIN");
    }

    private DunningAttempt executeRetry(DunningAttempt attempt, String actor) {
        MemberSubscription sub = attempt.getSubscription();
        Invoice invoice = attempt.getInvoice();
        String token = sub.getPaymentMethodToken();

        attempt.setStatus(DunningStatus.PROCESSING);
        dunningAttemptRepository.save(attempt);

        if (token == null || token.trim().isEmpty()) {
            token = "pm_default_token";
        }

        PaymentGateway gateway = gatewayRegistry.getGateway("STRIPE");
        PaymentResult result = gateway.chargeToken(ChargeTokenRequest.builder()
                .paymentMethodToken(token)
                .amount(invoice != null ? invoice.getTotalAmount() : sub.getPlan().getPrice())
                .currency(invoice != null ? invoice.getCurrency() : "USD")
                .customerEmail(sub.getMemberProfile().getUser().getEmail())
                .description("Dunning Recovery Attempt #" + attempt.getAttemptNumber() + " for " + sub.getPlan().getName())
                .idempotencyKey("dunning_" + attempt.getId() + "_" + attempt.getAttemptNumber())
                .build());

        if (result.isSuccess()) {
            attempt.setStatus(DunningStatus.SUCCESSFUL);
            sub.setStatus(SubscriptionStatus.ACTIVE);
            sub.setCurrentPeriodStart(LocalDate.now());
            sub.setCurrentPeriodEnd(LocalDate.now().plusDays(sub.getPlan().getDurationDays()));
            sub.setEndDate(sub.getCurrentPeriodEnd());
            subscriptionRepository.save(sub);

            if (invoice != null) {
                invoice.setStatus(InvoiceStatus.PAID);
                invoice.setPaidAt(LocalDateTime.now());
                invoiceRepository.save(invoice);
            }

            // Create payment receipt record
            Payment payment = Payment.builder()
                    .memberProfile(sub.getMemberProfile())
                    .subscription(sub)
                    .amount(result.getAmount())
                    .paymentMethod(PaymentMethod.CARD)
                    .invoiceNumber(invoice != null ? invoice.getInvoiceNumber() : invoiceNumberGenerator.next())
                    .gateway("STRIPE")
                    .transactionId(result.getTransactionId())
                    .status("COMPLETED")
                    .notes("Dunning recovery successful on attempt #" + attempt.getAttemptNumber())
                    .build();
            paymentRepository.save(payment);

            auditService.log("DUNNING_RECOVERED", "SUBSCRIPTION", sub.getId().toString(),
                    String.format("Payment recovered on attempt #%d for member %s. Subscription restored to ACTIVE.",
                            attempt.getAttemptNumber(), sub.getMemberProfile().getUser().getFullName()),
                    actor, "STAFF");

        } else {
            int nextAttemptNum = attempt.getAttemptNumber() + 1;
            if (nextAttemptNum <= attempt.getMaxAttempts()) {
                // Exponential backoff retry: attempt 2 in 4 days, attempt 3 in 7 days
                int backoffDays = nextAttemptNum == 2 ? 4 : 7;
                attempt.setStatus(DunningStatus.SCHEDULED);
                attempt.setAttemptNumber(nextAttemptNum);
                attempt.setNextRetryDate(LocalDate.now().plusDays(backoffDays));
                attempt.setFailureReason(result.getErrorMessage());

                auditService.log("DUNNING_RETRY_FAILED", "SUBSCRIPTION", sub.getId().toString(),
                        String.format("Dunning attempt #%d failed (%s). Next retry scheduled for %s.",
                                attempt.getAttemptNumber() - 1, result.getErrorMessage(), attempt.getNextRetryDate()),
                        actor, "STAFF");
            } else {
                // Max attempts reached -> Exhausted
                attempt.setStatus(DunningStatus.EXHAUSTED);
                attempt.setFailureReason("All " + attempt.getMaxAttempts() + " retries failed: " + result.getErrorMessage());
                sub.setStatus(SubscriptionStatus.EXPIRED);
                subscriptionRepository.save(sub);

                auditService.log("DUNNING_EXHAUSTED", "SUBSCRIPTION", sub.getId().toString(),
                        String.format("All %d dunning retries failed for member %s. Subscription status set to EXPIRED.",
                                attempt.getMaxAttempts(), sub.getMemberProfile().getUser().getFullName()),
                        actor, "STAFF");
            }
        }

        return dunningAttemptRepository.save(attempt);
    }

    @Transactional(readOnly = true)
    public List<DunningAttempt> getActiveDunningList() {
        return dunningAttemptRepository.findAllByOrderByCreatedAtDesc();
    }

    /** DTO view for the admin UI: never serialises entities (which reach the User row). */
    @Transactional(readOnly = true)
    public List<com.gym.dto.BillingDTOs.DunningAttemptResponse> getActiveDunningResponses() {
        return dunningAttemptRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(com.gym.dto.BillingDTOs.DunningAttemptResponse::from)
                .toList();
    }

    @Transactional
    public com.gym.dto.BillingDTOs.DunningAttemptResponse manualRetryAsResponse(UUID attemptId, String staffEmail) {
        return com.gym.dto.BillingDTOs.DunningAttemptResponse.from(manualRetry(attemptId, staffEmail));
    }

    @Transactional(readOnly = true)
    public Page<DunningAttempt> getDunningPaged(Pageable pageable) {
        return dunningAttemptRepository.findAllByOrderByCreatedAtDesc(pageable);
    }
}

