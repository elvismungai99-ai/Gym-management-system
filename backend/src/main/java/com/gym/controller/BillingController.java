package com.gym.controller;

import com.gym.dto.BillingDTOs.*;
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
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MembershipPlan> createPlan(@Valid @RequestBody CreatePlanRequest request) {
        return ResponseEntity.ok(billingService.createPlan(request));
    }

    @PostMapping("/payments")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PaymentResponse> recordPayment(@Valid @RequestBody RecordPaymentRequest request,
                                                         @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(billingService.recordPayment(request, staffEmail));
    }

    @GetMapping("/payments")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<PaymentResponse>> getPaymentHistory() {
        return ResponseEntity.ok(billingService.getPaymentHistory());
    }
}
