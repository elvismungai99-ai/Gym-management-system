package com.gym.payment.mpesa;

import com.gym.entity.MpesaPaymentRequest;
import com.gym.entity.MpesaPaymentStatus;
import com.gym.repository.MpesaPaymentRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Confirms pending STK prompts with Daraja in the background, so a payment completes even if
 * the screen that started it was closed and no callback can reach this (local) server.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MpesaReconciliationJob {

    private static final int MIN_AGE_SECONDS = 15;
    private static final int RECHECK_AFTER_SECONDS = 20;

    private final MpesaProperties props;
    private final MpesaPaymentRequestRepository requests;
    private final MpesaPaymentService paymentService;

    @Scheduled(fixedDelayString = "${gym.payment.mpesa.reconcile-interval-ms:30000}",
               initialDelayString = "${gym.payment.mpesa.reconcile-interval-ms:30000}")
    public void reconcilePending() {
        if (!props.isConfigured()) return;
        LocalDateTime now = LocalDateTime.now();
        for (MpesaPaymentRequest pending : requests.findByStatusAndCreatedAtBefore(MpesaPaymentStatus.PENDING, now.minusSeconds(MIN_AGE_SECONDS))) {
            if (pending.getLastCheckedAt() != null && pending.getLastCheckedAt().isAfter(now.minusSeconds(RECHECK_AFTER_SECONDS))) {
                continue;
            }
            try {
                paymentService.refresh(pending.getId());
            } catch (Exception e) {
                log.warn("[MPESA] Reconciliation failed for {}: {}", pending.getCheckoutRequestId(), e.getMessage());
            }
        }
    }
}
