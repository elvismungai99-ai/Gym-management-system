package com.gym.controller;

import com.gym.dto.BillingDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.entity.MembershipPlan;
import com.gym.service.BillingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService billingService;

    @GetMapping("/plans")
    public ResponseEntity<List<MembershipPlan>> getPlans() {
        return ResponseEntity.ok(billingService.getAllPlans());
    }

    @PostMapping("/plans")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<MembershipPlan> createPlan(@Valid @RequestBody CreatePlanRequest request) {
        return ResponseEntity.ok(billingService.createPlan(request));
    }

    @PostMapping("/payments")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PaymentResponse> recordPayment(@Valid @RequestBody RecordPaymentRequest request,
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
}
