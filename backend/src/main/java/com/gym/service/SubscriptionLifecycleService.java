package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.BillingDTOs.*;
import com.gym.entity.*;
import com.gym.gateway.PaymentGateway;
import com.gym.gateway.PaymentGatewayRegistry;
import com.gym.gateway.dto.PaymentGatewayDTOs.ChargeTokenRequest;
import com.gym.gateway.dto.PaymentGatewayDTOs.PaymentResult;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionLifecycleService {

    private final MemberSubscriptionRepository subscriptionRepository;
    private final MembershipPlanRepository planRepository;
    private final PaymentRepository paymentRepository;
    private final InvoiceRepository invoiceRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final DunningService dunningService;
    private final AuditService auditService;
    private final InvoiceNumberGenerator invoiceNumberGenerator;

    /**
     * Previews proration calculation for upgrading or changing a subscription.
     */
    @Transactional(readOnly = true)
    public ProrationPreviewResponse previewProration(UUID subscriptionId, UUID newPlanId) {
        MemberSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));

        MembershipPlan currentPlan = sub.getPlan();
        MembershipPlan newPlan = planRepository.findById(newPlanId)
                .orElseThrow(() -> new ResourceNotFoundException("Target plan not found"));

        LocalDate today = LocalDate.now();
        LocalDate periodStart = sub.getCurrentPeriodStart() != null ? sub.getCurrentPeriodStart() : sub.getStartDate();
        LocalDate periodEnd = sub.getCurrentPeriodEnd() != null ? sub.getCurrentPeriodEnd() : sub.getEndDate();

        long remainingDays = 0;
        if (periodEnd.isAfter(today)) {
            remainingDays = ChronoUnit.DAYS.between(today, periodEnd);
        }

        int totalDays = currentPlan.getDurationDays() > 0 ? currentPlan.getDurationDays() : 30;
        BigDecimal dailyRate = currentPlan.getPrice().divide(BigDecimal.valueOf(totalDays), 4, RoundingMode.HALF_UP);
        BigDecimal unusedCredit = dailyRate.multiply(BigDecimal.valueOf(remainingDays)).setScale(2, RoundingMode.HALF_UP);

        BigDecimal netCharge = newPlan.getPrice().subtract(unusedCredit);
        if (netCharge.compareTo(BigDecimal.ZERO) < 0) {
            netCharge = BigDecimal.ZERO;
        }

        return ProrationPreviewResponse.builder()
                .subscriptionId(sub.getId())
                .currentPlanName(currentPlan.getName())
                .currentPlanPrice(currentPlan.getPrice())
                .remainingDays((int) remainingDays)
                .dailyRate(dailyRate.setScale(2, RoundingMode.HALF_UP))
                .unusedCredit(unusedCredit)
                .newPlanName(newPlan.getName())
                .newPlanPrice(newPlan.getPrice())
                .netChargeToday(netCharge.setScale(2, RoundingMode.HALF_UP))
                .build();
    }

    /**
     * Executes plan upgrade/change with proration credit and invoice generation.
     */
    @Transactional
    public SubscriptionResponse upgradePlan(UUID subscriptionId, UpgradePlanRequest request, String actorEmail) {
        MemberSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));

        MembershipPlan newPlan = planRepository.findById(request.getNewPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Target plan not found"));

        ProrationPreviewResponse proration = previewProration(subscriptionId, request.getNewPlanId());
        BigDecimal amountToCharge = proration.getNetChargeToday();

        Payment payment = null;
        if (amountToCharge.compareTo(BigDecimal.ZERO) > 0) {
            String gatewayId = request.getGateway() != null ? request.getGateway() : "STRIPE";
            PaymentGateway gateway = gatewayRegistry.getGateway(gatewayId);

            String token = request.getPaymentMethodToken() != null ? request.getPaymentMethodToken() : sub.getPaymentMethodToken();
            if (token == null) token = "pm_default_token";

            PaymentResult result = gateway.chargeToken(ChargeTokenRequest.builder()
                    .paymentMethodToken(token)
                    .amount(amountToCharge)
                    .currency("USD")
                    .customerEmail(sub.getMemberProfile().getUser().getEmail())
                    .description("Upgrade from " + proration.getCurrentPlanName() + " to " + newPlan.getName())
                    .idempotencyKey("upg_" + sub.getId() + "_" + System.currentTimeMillis())
                    .build());

            if (!result.isSuccess()) {
                throw new BusinessRuleException("PAYMENT_DECLINED", "Prorated payment failed: " + result.getErrorMessage());
            }

            String invoiceNumber = invoiceNumberGenerator.next();
            payment = Payment.builder()
                    .memberProfile(sub.getMemberProfile())
                    .subscription(sub)
                    .amount(amountToCharge)
                    .paymentMethod(PaymentMethod.CARD)
                    .invoiceNumber(invoiceNumber)
                    .gateway(gatewayId)
                    .transactionId(result.getTransactionId())
                    .status("COMPLETED")
                    .notes("Plan upgrade with $" + proration.getUnusedCredit() + " proration credit")
                    .build();
            paymentRepository.save(payment);

            // Create itemized invoice
            Invoice invoice = Invoice.builder()
                    .invoiceNumber(invoiceNumber)
                    .memberProfile(sub.getMemberProfile())
                    .subscription(sub)
                    .payment(payment)
                    .subtotal(newPlan.getPrice())
                    .discountAmount(proration.getUnusedCredit())
                    .totalAmount(amountToCharge)
                    .status(InvoiceStatus.PAID)
                    .paidAt(LocalDateTime.now())
                    .notes("Upgrade from " + proration.getCurrentPlanName() + " to " + newPlan.getName())
                    .build();

            InvoiceLineItem chargeItem = InvoiceLineItem.builder()
                    .invoice(invoice)
                    .description(newPlan.getName() + " Membership (" + newPlan.getDurationDays() + " days)")
                    .quantity(1)
                    .unitPrice(newPlan.getPrice())
                    .amount(newPlan.getPrice())
                    .isProratedCredit(false)
                    .build();

            InvoiceLineItem creditItem = InvoiceLineItem.builder()
                    .invoice(invoice)
                    .description("Proration credit (" + proration.getRemainingDays() + " unused days of " + proration.getCurrentPlanName() + ")")
                    .quantity(1)
                    .unitPrice(proration.getUnusedCredit().negate())
                    .amount(proration.getUnusedCredit().negate())
                    .isProratedCredit(true)
                    .build();

            invoice.getLineItems().add(chargeItem);
            invoice.getLineItems().add(creditItem);
            invoiceRepository.save(invoice);
        }

        // Apply new plan and reset period dates
        sub.setPlan(newPlan);
        sub.setCurrentPeriodStart(LocalDate.now());
        sub.setCurrentPeriodEnd(LocalDate.now().plusDays(newPlan.getDurationDays()));
        sub.setEndDate(sub.getCurrentPeriodEnd());
        sub.setStatus(SubscriptionStatus.ACTIVE);

        MemberSubscription saved = subscriptionRepository.save(sub);

        auditService.log("SUBSCRIPTION_PLAN_UPGRADE", "SUBSCRIPTION", saved.getId().toString(),
                String.format("Upgraded subscription from %s to %s with $%s credit applied. Total charged: $%s",
                        proration.getCurrentPlanName(), newPlan.getName(), proration.getUnusedCredit(), amountToCharge),
                actorEmail, "MEMBER/STAFF");

        return mapToSubscriptionResponse(saved);
    }

    /**
     * Freezes a subscription, pausing access and preserving remaining days.
     */
    @Transactional
    public SubscriptionResponse freezeSubscription(UUID subscriptionId, FreezeSubscriptionRequest request, String actorEmail) {
        MemberSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));

        if (sub.getStatus() == SubscriptionStatus.FROZEN) {
            throw new IllegalStateException("Subscription is already frozen.");
        }

        LocalDate startDate = request.getFreezeStartDate() != null ? request.getFreezeStartDate() : LocalDate.now();
        sub.setStatus(SubscriptionStatus.FROZEN);
        sub.setFreezeStartDate(startDate);
        sub.setFreezeEndDate(request.getExpectedResumeDate());
        sub.setFreezeReason(request.getReason());

        MemberSubscription saved = subscriptionRepository.save(sub);

        auditService.log("SUBSCRIPTION_FROZEN", "SUBSCRIPTION", saved.getId().toString(),
                String.format("Subscription frozen starting %s (Reason: %s)", startDate, request.getReason()),
                actorEmail, "STAFF");

        return mapToSubscriptionResponse(saved);
    }

    /**
     * Unfreezes a subscription and automatically extends the end date by the days it was frozen.
     */
    @Transactional
    public SubscriptionResponse unfreezeSubscription(UUID subscriptionId, String actorEmail) {
        MemberSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));

        if (sub.getStatus() != SubscriptionStatus.FROZEN) {
            throw new IllegalStateException("Subscription is not currently frozen.");
        }

        LocalDate freezeStart = sub.getFreezeStartDate() != null ? sub.getFreezeStartDate() : LocalDate.now();
        long daysFrozen = Math.max(1, ChronoUnit.DAYS.between(freezeStart, LocalDate.now()));

        // Extend end date by the days frozen
        LocalDate newEnd = sub.getEndDate().plusDays(daysFrozen);
        sub.setEndDate(newEnd);
        if (sub.getCurrentPeriodEnd() != null) {
            sub.setCurrentPeriodEnd(sub.getCurrentPeriodEnd().plusDays(daysFrozen));
        }

        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setFreezeStartDate(null);
        sub.setFreezeEndDate(null);
        sub.setFreezeReason(null);

        MemberSubscription saved = subscriptionRepository.save(sub);

        auditService.log("SUBSCRIPTION_UNFROZEN", "SUBSCRIPTION", saved.getId().toString(),
                String.format("Subscription unfrozen. Preserved %d days of membership; new end date: %s", daysFrozen, newEnd),
                actorEmail, "STAFF");

        return mapToSubscriptionResponse(saved);
    }

    /**
     * Cancels a subscription immediately or schedules cancellation for period end.
     */
    @Transactional
    public SubscriptionResponse cancelSubscription(UUID subscriptionId, CancelSubscriptionRequest request, String actorEmail) {
        MemberSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));

        sub.setAutoRenew(false);
        sub.setCancelledAt(LocalDateTime.now());
        sub.setCancellationReason(request.getReason());

        if (Boolean.TRUE.equals(request.getImmediately())) {
            sub.setStatus(SubscriptionStatus.CANCELLED);
            sub.setCancelAtPeriodEnd(false);
        } else {
            sub.setCancelAtPeriodEnd(true);
            // Stays active until period end date
        }

        MemberSubscription saved = subscriptionRepository.save(sub);

        auditService.log("SUBSCRIPTION_CANCELLED", "SUBSCRIPTION", saved.getId().toString(),
                String.format("Subscription cancelled (Immediate: %s, Reason: %s)", request.getImmediately(), request.getReason()),
                actorEmail, "MEMBER/STAFF");

        return mapToSubscriptionResponse(saved);
    }

    /**
     * Daily auto-renewal job for active subscriptions reaching renewal date.
     */
    @Scheduled(cron = "0 0 2 * * ?") // 2:00 AM daily
    @Transactional
    public void processScheduledRenewals() {
        LocalDate today = LocalDate.now();
        List<MemberSubscription> dueRenewals = subscriptionRepository
                .findByAutoRenewTrueAndStatusAndEndDateLessThanEqual(SubscriptionStatus.ACTIVE, today);

        log.info("Processing {} scheduled subscription renewals for {}", dueRenewals.size(), today);

        for (MemberSubscription sub : dueRenewals) {
            if (Boolean.TRUE.equals(sub.getCancelAtPeriodEnd())) {
                sub.setStatus(SubscriptionStatus.CANCELLED);
                subscriptionRepository.save(sub);
                log.info("Subscription {} cancelled at period end.", sub.getId());
                continue;
            }

            // Attempt automated charge via saved token
            try {
                PaymentGateway gateway = gatewayRegistry.getGateway("STRIPE");
                String token = sub.getPaymentMethodToken() != null ? sub.getPaymentMethodToken() : "pm_card_default";

                PaymentResult result = gateway.chargeToken(ChargeTokenRequest.builder()
                        .paymentMethodToken(token)
                        .amount(sub.getPlan().getPrice())
                        .currency("USD")
                        .customerEmail(sub.getMemberProfile().getUser().getEmail())
                        .description("Automated renewal for " + sub.getPlan().getName())
                        .idempotencyKey("ren_" + sub.getId() + "_" + today)
                        .build());

                if (result.isSuccess()) {
                    LocalDate newStart = sub.getEndDate().plusDays(1);
                    LocalDate newEnd = newStart.plusDays(sub.getPlan().getDurationDays());

                    sub.setCurrentPeriodStart(newStart);
                    sub.setCurrentPeriodEnd(newEnd);
                    sub.setEndDate(newEnd);
                    sub.setStatus(SubscriptionStatus.ACTIVE);
                    subscriptionRepository.save(sub);

                    String invNum = invoiceNumberGenerator.next();
                    Payment payment = Payment.builder()
                            .memberProfile(sub.getMemberProfile())
                            .subscription(sub)
                            .amount(sub.getPlan().getPrice())
                            .paymentMethod(PaymentMethod.CARD)
                            .invoiceNumber(invNum)
                            .gateway("STRIPE")
                            .transactionId(result.getTransactionId())
                            .status("COMPLETED")
                            .notes("Automated subscription renewal")
                            .build();
                    paymentRepository.save(payment);

                    Invoice invoice = Invoice.builder()
                            .invoiceNumber(invNum)
                            .memberProfile(sub.getMemberProfile())
                            .subscription(sub)
                            .payment(payment)
                            .subtotal(sub.getPlan().getPrice())
                            .totalAmount(sub.getPlan().getPrice())
                            .status(InvoiceStatus.PAID)
                            .paidAt(LocalDateTime.now())
                            .notes("Automated renewal invoice")
                            .build();
                    invoiceRepository.save(invoice);

                    log.info("Successfully renewed subscription {} for member {}", sub.getId(), sub.getMemberProfile().getUser().getEmail());

                } else {
                    log.warn("Renewal payment failed for subscription {}: {}. Triggering dunning...", sub.getId(), result.getErrorMessage());
                    dunningService.initiateDunning(sub, null, result.getErrorMessage());
                }

            } catch (Exception e) {
                log.error("Error during automated renewal for subscription {}", sub.getId(), e);
                dunningService.initiateDunning(sub, null, e.getMessage());
            }
        }

        // Also transition expired subscriptions that were not on auto-renew
        List<MemberSubscription> expiredSubs = subscriptionRepository
                .findByStatusAndEndDateLessThan(SubscriptionStatus.ACTIVE, today);
        for (MemberSubscription exp : expiredSubs) {
            if (!Boolean.TRUE.equals(exp.getAutoRenew())) {
                exp.setStatus(SubscriptionStatus.EXPIRED);
                subscriptionRepository.save(exp);
                log.info("Subscription {} expired without renewal.", exp.getId());
            }
        }
    }

    public SubscriptionResponse mapToSubscriptionResponse(MemberSubscription s) {
        long daysRemaining = 0;
        if (s.getEndDate() != null && s.getEndDate().isAfter(LocalDate.now())) {
            daysRemaining = ChronoUnit.DAYS.between(LocalDate.now(), s.getEndDate());
        }

        return SubscriptionResponse.builder()
                .id(s.getId())
                .memberProfileId(s.getMemberProfile().getId())
                .memberName(s.getMemberProfile().getUser().getFullName())
                .memberCode(s.getMemberProfile().getMemberCode())
                .planId(s.getPlan().getId())
                .planName(s.getPlan().getName())
                .planPrice(s.getPlan().getPrice())
                .startDate(s.getStartDate())
                .endDate(s.getEndDate())
                .status(s.getStatus())
                .autoRenew(s.getAutoRenew())
                .billingCycle(s.getBillingCycle())
                .freezeStartDate(s.getFreezeStartDate())
                .freezeEndDate(s.getFreezeEndDate())
                .freezeReason(s.getFreezeReason())
                .cancelAtPeriodEnd(s.getCancelAtPeriodEnd())
                .cancelledAt(s.getCancelledAt())
                .daysRemaining((int) daysRemaining)
                .build();
    }
}

