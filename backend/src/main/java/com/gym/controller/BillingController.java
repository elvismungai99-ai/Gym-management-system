package com.gym.controller;

import com.gym.dto.BillingDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.entity.MembershipPlan;
import com.gym.gateway.PaymentGatewayRegistry;
import com.gym.gateway.dto.PaymentGatewayDTOs.HostedCheckoutResponse;
import com.gym.service.BillingService;
import com.gym.service.DunningService;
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

@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class BillingController {

    /** Members may only act on their own subscriptions; staff may act on any. */
    private static final String SUBSCRIPTION_OWNER_OR_STAFF =
            "hasAnyRole('ADMIN', 'SUPER_ADMIN') or (hasRole('MEMBER') and @resourceSecurity.canAccessSubscription(authentication, #id))";

    private final BillingService billingService;
    private final SubscriptionLifecycleService lifecycleService;
    private final DunningService dunningService;
    private final PaymentGatewayRegistry gatewayRegistry;

    // 1. PLANS
    @GetMapping("/plans")
    public ResponseEntity<List<MembershipPlan>> getPlans() {
        return ResponseEntity.ok(billingService.getAllPlans());
    }

    @PostMapping("/plans")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<MembershipPlan> createPlan(@Valid @RequestBody CreatePlanRequest request) {
        return ResponseEntity.ok(billingService.createPlan(request));
    }

    // 2. GATEWAYS
    @GetMapping("/gateways")
    public ResponseEntity<List<String>> getAvailableGateways() {
        return ResponseEntity.ok(gatewayRegistry.getAvailableGateways());
    }

    // 3. CHECKOUT & PAYMENTS
    @PostMapping("/checkout/hosted")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<HostedCheckoutResponse> createHostedCheckout(
            @Valid @RequestBody HostedCheckoutRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(billingService.createHostedCheckout(request, userDetails.getUsername()));
    }

    @PostMapping("/checkout/tokenize")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<PaymentResponse> chargeTokenizedCard(
            @Valid @RequestBody TokenizeCardRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(billingService.chargeTokenizedCard(request, userDetails.getUsername()));
    }

    @PostMapping("/payments")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PaymentResponse> recordPayment(
            @Valid @RequestBody RecordPaymentRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(billingService.recordPayment(request, staffEmail));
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

    @PostMapping("/subscriptions/{id}/upgrade")
    @PreAuthorize(SUBSCRIPTION_OWNER_OR_STAFF)
    public ResponseEntity<SubscriptionResponse> upgradePlan(
            @PathVariable UUID id,
            @Valid @RequestBody UpgradePlanRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        if (isMember(userDetails)) {
            // Members pay for upgrades themselves: forbid the staff-only counter gateway
            gatewayRegistry.getSelfServiceGateway(request.getGateway() != null ? request.getGateway() : "STRIPE");
        }
        return ResponseEntity.ok(lifecycleService.upgradePlan(id, request, userDetails.getUsername()));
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

    // 6. DUNNING RETRIES
    @GetMapping("/dunning")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<List<DunningAttemptResponse>> getDunningAttempts() {
        return ResponseEntity.ok(dunningService.getActiveDunningResponses());
    }

    @PostMapping("/dunning/{id}/retry")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<DunningAttemptResponse> retryDunning(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(dunningService.manualRetryAsResponse(id, staffEmail));
    }

    private static boolean isMember(UserDetails userDetails) {
        return userDetails != null && userDetails.getAuthorities().stream()
                .anyMatch(a -> "ROLE_MEMBER".equals(a.getAuthority()));
    }
}
