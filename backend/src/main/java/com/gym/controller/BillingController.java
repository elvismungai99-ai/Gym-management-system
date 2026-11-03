package com.gym.controller;

import com.gym.dto.BillingDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.entity.MembershipPlan;
import com.gym.payment.mpesa.MpesaPaymentService;
import com.gym.service.BillingService;
import com.gym.service.SubscriptionLifecycleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Billing: payments are accepted as Cash (recorded by staff) or M-Pesa (STK push prompt,
 * or a Paybill/Till receipt code entered by staff).
 */
@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class BillingController {

    /** Members may only act on their own subscriptions; staff may act on any. */
    private static final String SUBSCRIPTION_OWNER_OR_STAFF =
            "hasAnyRole('ADMIN', 'SUPER_ADMIN') or (hasRole('MEMBER') and @resourceSecurity.canAccessSubscription(authentication, #id))";

    private final BillingService billingService;
    private final SubscriptionLifecycleService lifecycleService;
    private final MpesaPaymentService mpesaPaymentService;

    // 1. PLANS & OPTIONS (Super Admin sets membership plans and prices)
    @GetMapping("/plans")
    public ResponseEntity<List<MembershipPlan>> getPlans() {
        return ResponseEntity.ok(billingService.getAllPlans());
    }

    @PostMapping("/plans")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<MembershipPlan> createPlan(@Valid @RequestBody CreatePlanRequest request) {
        return ResponseEntity.ok(billingService.createPlan(request));
    }

    @PutMapping("/plans/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<MembershipPlan> updatePlan(
            @PathVariable UUID id,
            @Valid @RequestBody UpdatePlanRequest request) {
        return ResponseEntity.ok(billingService.updatePlan(id, request));
    }

    @DeleteMapping("/plans/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<Void> deactivatePlan(@PathVariable UUID id) {
        billingService.deactivatePlan(id);
        return ResponseEntity.noContent().build();
    }

    /** Which payment methods are available (M-Pesa only once Daraja credentials are set). */
    @GetMapping("/payment-options")
    public ResponseEntity<PaymentOptionsResponse> getPaymentOptions() {
        return ResponseEntity.ok(mpesaPaymentService.paymentOptions());
    }

    // 2. COUNTER PAYMENTS (cash, or an M-Pesa code the member already paid)
    @PostMapping("/payments")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PaymentResponse> recordPayment(
            @Valid @RequestBody RecordPaymentRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(billingService.recordPayment(request, userDetails.getUsername()));
    }

    @PostMapping("/payments/cash")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<PaymentResponse> recordCashPayment(
            @Valid @RequestBody CashPaymentRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(billingService.recordCashPayment(request, userDetails.getUsername()));
    }

    @PostMapping("/payments/mpesa")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<PaymentResponse> recordMpesaPayment(
            @Valid @RequestBody MpesaDirectPaymentRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(billingService.recordMpesaPayment(request, userDetails.getUsername()));
    }

    @GetMapping("/payments")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PagedResponse<PaymentResponse>> getPaymentHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(billingService.getPaymentsPaged(page, size, search));
    }

    @GetMapping("/payments/all")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<List<PaymentResponse>> getAllPayments() {
        return ResponseEntity.ok(billingService.getPaymentHistory());
    }

    // 3. M-PESA STK PUSH
    @PostMapping("/mpesa/stk-push")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<MpesaPaymentStatusResponse> sendMpesaPrompt(
            @Valid @RequestBody InitiateMpesaPaymentRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(mpesaPaymentService.initiate(request, userDetails.getUsername()));
    }

    @GetMapping("/mpesa/requests/{id}")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<MpesaPaymentStatusResponse> getMpesaStatus(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(mpesaPaymentService.getStatus(id, userDetails.getUsername()));
    }

    @GetMapping("/mpesa/requests")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PagedResponse<MpesaPaymentStatusResponse>> listMpesaRequests(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(mpesaPaymentService.listRecent(page, size));
    }

    // 4. INVOICES & PDF RECEIPTS
    @GetMapping("/invoices")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PagedResponse<InvoiceResponse>> getInvoices(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok(billingService.getInvoicesPaged(page, size, search));
    }

    @GetMapping("/invoices/my")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<InvoiceResponse>> getMyInvoices(@AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(billingService.getMemberInvoices(userDetails.getUsername()));
    }

    @GetMapping("/invoices/{id}/pdf")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN') or (hasRole('MEMBER') and @resourceSecurity.canAccessInvoice(authentication, #id))")
    public ResponseEntity<byte[]> downloadInvoicePdf(@PathVariable UUID id) throws IOException {
        byte[] pdfBytes = billingService.getInvoicePdf(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"invoice-" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdfBytes);
    }

    // 5. SUBSCRIPTION LIFECYCLE & PRORATION
    @GetMapping("/subscriptions")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PagedResponse<SubscriptionResponse>> getAllSubscriptions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(billingService.getAllSubscriptionsPaged(page, size));
    }

    @GetMapping("/subscriptions/my")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<SubscriptionResponse>> getMySubscriptions(@AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(billingService.getMemberSubscriptions(userDetails.getUsername()));
    }

    @GetMapping("/subscriptions/{id}/proration-preview")
    @PreAuthorize(SUBSCRIPTION_OWNER_OR_STAFF)
    public ResponseEntity<ProrationPreviewResponse> previewProration(
            @PathVariable UUID id,
            @RequestParam UUID newPlanId) {
        return ResponseEntity.ok(lifecycleService.previewProration(id, newPlanId));
    }

    /** Plan change paid in cash. */
    @PostMapping("/subscriptions/{id}/upgrade")
    @PreAuthorize(SUBSCRIPTION_OWNER_OR_STAFF)
    public ResponseEntity<SubscriptionResponse> upgradePlanWithCash(
            @PathVariable UUID id,
            @Valid @RequestBody UpgradePlanRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(lifecycleService.upgradeWithCash(id, request, userDetails.getUsername()));
    }

    @PostMapping("/subscriptions/{id}/freeze")
    @PreAuthorize(SUBSCRIPTION_OWNER_OR_STAFF)
    public ResponseEntity<SubscriptionResponse> freezeSubscription(
            @PathVariable UUID id,
            @Valid @RequestBody FreezeSubscriptionRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(lifecycleService.freezeSubscription(id, request, userDetails.getUsername()));
    }

    @PostMapping("/subscriptions/{id}/unfreeze")
    @PreAuthorize(SUBSCRIPTION_OWNER_OR_STAFF)
    public ResponseEntity<SubscriptionResponse> unfreezeSubscription(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(lifecycleService.unfreezeSubscription(id, userDetails.getUsername()));
    }

    @PostMapping("/subscriptions/{id}/cancel")
    @PreAuthorize(SUBSCRIPTION_OWNER_OR_STAFF)
    public ResponseEntity<SubscriptionResponse> cancelSubscription(
            @PathVariable UUID id,
            @Valid @RequestBody CancelSubscriptionRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(lifecycleService.cancelSubscription(id, request, userDetails.getUsername()));
    }
}
