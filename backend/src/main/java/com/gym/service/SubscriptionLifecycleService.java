package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.BillingDTOs.*;
import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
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
    private final AuditService auditService;
    private final InvoiceNumberGenerator invoiceNumberGenerator;
    private final EmailService emailService;

    /** Renewal reminder is emailed this many days before a membership ends (and on the day). */
    static final int REMINDER_DAYS_BEFORE = 3;

    @Value("${gym.lifecycle.reminder-days-before:3}")
    private int reminderDaysBefore = REMINDER_DAYS_BEFORE;

    @Value("${gym.payment.currency:KES}")
    private String currency = BillingService.CURRENCY;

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

        // M-Pesa and cash both settle in whole shillings: round the charge up
        BigDecimal netCharge = newPlan.getPrice().subtract(unusedCredit).setScale(0, RoundingMode.CEILING);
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
     * Plan change paid in cash or via M-Pesa confirmation code.
     */
    @Transactional
    public SubscriptionResponse upgradeWithCash(UUID subscriptionId, UpgradePlanRequest request, String actorEmail) {
        MemberSubscription sub = subscriptionRepository.findById(subscriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("Subscription not found"));
        MembershipPlan newPlan = planRepository.findById(request.getNewPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Target plan not found"));
        BigDecimal charge = previewProration(subscriptionId, request.getNewPlanId()).getNetChargeToday();

        PaymentMethod method = request.getPaymentMethod() != null ? request.getPaymentMethod() : PaymentMethod.CASH;
        String receipt = null;
        if (method == PaymentMethod.MPESA && charge.compareTo(BigDecimal.ZERO) > 0) {
            receipt = request.getMpesaReceipt() != null ? request.getMpesaReceipt().trim().toUpperCase() : "";
            if (!receipt.matches("^[A-Z0-9]{10}$")) {
                throw new IllegalArgumentException("Enter the 10-character M-Pesa confirmation code (e.g. QKJ4ABC123).");
            }
            if (paymentRepository.existsByPaymentMethodAndTransactionIdIgnoreCase(PaymentMethod.MPESA, receipt)) {
                throw new BusinessRuleException("DUPLICATE_MPESA_RECEIPT",
                        "M-Pesa code " + receipt + " has already been used for a payment.");
            }
        }

        applyUpgrade(sub, newPlan, charge, method, receipt, actorEmail);
        return mapToSubscriptionResponse(sub);
    }

    /**
     * Moves the subscription to {@code newPlan} after {@code amountPaid} has been collected,
     * recording a payment and an itemised invoice (plan price minus unused-days credit).
     * Returns the payment, or null when nothing was charged.
     */
    @Transactional
    public Payment applyUpgrade(MemberSubscription sub, MembershipPlan newPlan, BigDecimal amountPaid,
                                           PaymentMethod method, String transactionId, String actorEmail) {
        if (sub.getStatus() == SubscriptionStatus.CANCELLED || sub.getStatus() == SubscriptionStatus.EXPIRED) {
            throw new IllegalStateException("Only active or frozen subscriptions can change plan.");
        }
        String previousPlanName = sub.getPlan().getName();
        BigDecimal paid = amountPaid != null ? amountPaid : BigDecimal.ZERO;
        Payment payment = null;

        if (paid.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal credit = newPlan.getPrice().subtract(paid).max(BigDecimal.ZERO);
            String invoiceNumber = invoiceNumberGenerator.next();
            payment = paymentRepository.save(Payment.builder()
                    .memberProfile(sub.getMemberProfile())
                    .subscription(sub)
                    .amount(paid)
                    .paymentMethod(method)
                    .invoiceNumber(invoiceNumber)
                    .gateway(method == PaymentMethod.MPESA ? "MPESA" : "CASH")
                    .transactionId(transactionId)
                    .status("COMPLETED")
                    .currency(currency)
                    .notes("Plan change from " + previousPlanName + " to " + newPlan.getName())
                    .build());

            Invoice invoice = Invoice.builder()
                    .invoiceNumber(invoiceNumber)
                    .memberProfile(sub.getMemberProfile())
                    .subscription(sub)
                    .payment(payment)
                    .subtotal(newPlan.getPrice())
                    .discountAmount(credit)
                    .totalAmount(paid)
                    .currency(currency)
                    .status(InvoiceStatus.PAID)
                    .paidAt(LocalDateTime.now())
                    .notes("Upgrade from " + previousPlanName + " to " + newPlan.getName())
                    .build();
            invoice.getLineItems().add(InvoiceLineItem.builder()
                    .invoice(invoice)
                    .description(newPlan.getName() + " Membership (" + newPlan.getDurationDays() + " days)")
                    .quantity(1)
                    .unitPrice(newPlan.getPrice())
                    .amount(newPlan.getPrice())
                    .isProratedCredit(false)
                    .build());
            if (credit.compareTo(BigDecimal.ZERO) > 0) {
                invoice.getLineItems().add(InvoiceLineItem.builder()
                        .invoice(invoice)
                        .description("Credit for unused days of " + previousPlanName)
                        .quantity(1)
                        .unitPrice(credit.negate())
                        .amount(credit.negate())
                        .isProratedCredit(true)
                        .build());
            }
            invoiceRepository.save(invoice);
        }

        sub.setPlan(newPlan);
        sub.setCurrentPeriodStart(LocalDate.now());
        sub.setCurrentPeriodEnd(LocalDate.now().plusDays(newPlan.getDurationDays()));
        sub.setEndDate(sub.getCurrentPeriodEnd());
        sub.setStatus(SubscriptionStatus.ACTIVE);
        MemberSubscription saved = subscriptionRepository.save(sub);

        auditService.log("SUBSCRIPTION_PLAN_UPGRADE", "SUBSCRIPTION", saved.getId().toString(),
                String.format("Changed plan from %s to %s. Charged %s %s via %s%s",
                        previousPlanName, newPlan.getName(), currency, paid, method, transactionId != null ? " [ref " + transactionId + "]" : ""),
                actorEmail != null ? actorEmail : "SYSTEM", "MEMBER/STAFF");
        return payment;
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
     * Daily membership housekeeping (06:00 EAT). M-Pesa cannot be charged without the
     * member entering their PIN, so there is no automatic charging: instead memberships
     * that ended are expired, finished freezes are lifted, and members are reminded to renew.
     */
    @Scheduled(cron = "${gym.lifecycle.daily-cron:0 0 6 * * ?}", zone = "${gym.lifecycle.timezone:Africa/Nairobi}")
    @Transactional
    public void processDailyLifecycle() {
        LocalDate today = LocalDate.now();

        // 1. Scheduled freezes that have reached their resume date
        for (MemberSubscription frozen : subscriptionRepository.findByStatusAndFreezeEndDateLessThanEqual(SubscriptionStatus.FROZEN, today)) {
            unfreezeSubscription(frozen.getId(), "SYSTEM");
        }

        // 2. Memberships whose last day has passed
        int expired = 0;
        for (MemberSubscription sub : subscriptionRepository.findByStatusAndEndDateLessThan(SubscriptionStatus.ACTIVE, today)) {
            sub.setStatus(Boolean.TRUE.equals(sub.getCancelAtPeriodEnd()) ? SubscriptionStatus.CANCELLED : SubscriptionStatus.EXPIRED);
            subscriptionRepository.save(sub);
            expired++;
        }

        // 3. Renewal reminders: a few days before, and on the final day
        int reminded = 0;
        for (LocalDate endDate : List.of(today.plusDays(reminderDaysBefore), today)) {
            for (MemberSubscription sub : subscriptionRepository.findByStatusAndEndDate(SubscriptionStatus.ACTIVE, endDate)) {
                if (Boolean.TRUE.equals(sub.getCancelAtPeriodEnd()) || !Boolean.TRUE.equals(sub.getAutoRenew())) continue;
                if (hasChainedRenewal(sub)) continue;
                User user = sub.getMemberProfile().getUser();
                emailService.sendRenewalReminder(user.getEmail(), user.getFullName(), sub.getPlan().getName(),
                        sub.getEndDate(), sub.getPlan().getPrice());
                reminded++;
            }
        }

        log.info("[LIFECYCLE] {}: expired {} membership(s), sent {} renewal reminder(s)", today, expired, reminded);
    }

    private boolean hasChainedRenewal(MemberSubscription sub) {
        return subscriptionRepository.findByMemberProfileIdOrderByCreatedAtDesc(sub.getMemberProfile().getId()).stream()
                .anyMatch(other -> !other.getId().equals(sub.getId())
                        && other.getStatus() == SubscriptionStatus.ACTIVE
                        && other.getStartDate().isAfter(sub.getEndDate().minusDays(1)));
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

