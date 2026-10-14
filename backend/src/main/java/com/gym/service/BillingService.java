package com.gym.service;

import com.gym.dto.BillingDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BillingService {

    private final MembershipPlanRepository planRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final PaymentRepository paymentRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    public List<MembershipPlan> getAllPlans() {
        return planRepository.findByIsActiveTrue();
    }

    @Transactional
    public MembershipPlan createPlan(CreatePlanRequest request) {
        MembershipPlan plan = MembershipPlan.builder()
                .name(request.getName())
                .description(request.getDescription())
                .durationDays(request.getDurationDays())
                .price(request.getPrice())
                .isPopular(request.getIsPopular() != null && request.getIsPopular())
                .isActive(true)
                .build();
        MembershipPlan saved = planRepository.save(plan);

        auditService.log("MEMBERSHIP_PLAN_CREATED", "MEMBERSHIP_PLAN", saved.getId().toString(),
                String.format("Created membership plan '%s' ($%s for %d days)", saved.getName(), saved.getPrice(), saved.getDurationDays()));

        return saved;
    }

    @Transactional
    public PaymentResponse recordPayment(RecordPaymentRequest request, String staffEmail) {
        MemberProfile profile = memberProfileRepository.findById(request.getMemberProfileId())
                .orElseThrow(() -> new RuntimeException("Member not found"));

        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new RuntimeException("Membership plan not found"));

        User staff = null;
        if (staffEmail != null) {
            staff = userRepository.findByEmail(staffEmail).orElse(null);
        }

        // Determine subscription start and end date
        Optional<MemberSubscription> currentSub = subscriptionRepository.findTopByMemberProfileIdOrderByEndDateDesc(profile.getId());
        LocalDate startDate = request.getStartDate() != null ? request.getStartDate() : LocalDate.now();

        if (currentSub.isPresent() && currentSub.get().getEndDate().isAfter(LocalDate.now())) {
            // Member is renewing early, chain the new subscription to start the day after current ends
            startDate = currentSub.get().getEndDate().plusDays(1);
        }

        LocalDate endDate = startDate.plusDays(plan.getDurationDays());

        MemberSubscription subscription = MemberSubscription.builder()
                .memberProfile(profile)
                .plan(plan)
                .startDate(startDate)
                .endDate(endDate)
                .status(SubscriptionStatus.ACTIVE)
                .build();

        MemberSubscription savedSub = subscriptionRepository.save(subscription);

        String invoiceNumber = "INV-" + (System.currentTimeMillis() % 10000000);

        Payment payment = Payment.builder()
                .memberProfile(profile)
                .subscription(savedSub)
                .amount(request.getAmount())
                .paymentMethod(request.getPaymentMethod())
                .invoiceNumber(invoiceNumber)
                .recordedByUser(staff)
                .notes(request.getNotes())
                .build();

        Payment savedPayment = paymentRepository.save(payment);

        auditService.log("PAYMENT_RECORDED", "PAYMENT", savedPayment.getId().toString(),
                String.format("Recorded payment invoice %s of $%s for member %s (%s) on plan %s",
                        savedPayment.getInvoiceNumber(), savedPayment.getAmount(), profile.getUser().getFullName(),
                        profile.getMemberCode(), plan.getName()),
                staff != null ? staff.getEmail() : "SYSTEM", staff != null ? staff.getRole().name() : "SYSTEM");

        return mapToPaymentResponse(savedPayment);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getPaymentHistory() {
        return paymentRepository.findAllByOrderByPaymentDateDesc().stream()
                .map(this::mapToPaymentResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PagedResponse<PaymentResponse> getPaymentsPaged(int page, int size, String search) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<Payment> paymentPage;

        if (search != null && !search.trim().isEmpty()) {
            paymentPage = paymentRepository.searchPaymentsPaged(search.trim(), pageable);
        } else {
            paymentPage = paymentRepository.findAllByOrderByPaymentDateDesc(pageable);
        }

        List<PaymentResponse> mapped = paymentPage.getContent().stream()
                .map(this::mapToPaymentResponse)
                .collect(Collectors.toList());

        return PagedResponse.fromPage(paymentPage, mapped);
    }

    private PaymentResponse mapToPaymentResponse(Payment p) {
        return PaymentResponse.builder()
                .id(p.getId())
                .memberProfileId(p.getMemberProfile().getId())
                .memberName(p.getMemberProfile().getUser().getFullName())
                .memberCode(p.getMemberProfile().getMemberCode())
                .planName(p.getSubscription() != null ? p.getSubscription().getPlan().getName() : "Direct Payment")
                .amount(p.getAmount())
                .paymentMethod(p.getPaymentMethod())
                .invoiceNumber(p.getInvoiceNumber())
                .paymentDate(p.getPaymentDate())
                .recordedByName(p.getRecordedByUser() != null ? p.getRecordedByUser().getFullName() : "Admin")
                .notes(p.getNotes())
                .build();
    }
}
