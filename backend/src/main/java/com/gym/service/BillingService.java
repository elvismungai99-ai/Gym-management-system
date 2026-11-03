package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.BillingDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {

    public static final String CURRENCY = "KES";
    /** M-Pesa transaction codes are 10 upper-case letters/digits, e.g. QKJ4ABC123. */
    private static final java.util.regex.Pattern MPESA_RECEIPT = java.util.regex.Pattern.compile("^[A-Z0-9]{10}$");

    private final MembershipPlanRepository planRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final PaymentRepository paymentRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final UserRepository userRepository;
    private final InvoiceRepository invoiceRepository;
    private final PdfInvoiceGenerator pdfInvoiceGenerator;
    private final AuditService auditService;
    private final SubscriptionLifecycleService lifecycleService;
    private final InvoiceNumberGenerator invoiceNumberGenerator;

    public List<MembershipPlan> getAllPlans() {
        return planRepository.findByIsActiveTrue();
    }

    @Transactional
    public MembershipPlan createPlan(CreatePlanRequest request) {
        BigDecimal price = request.getPrice();
        if (price.stripTrailingZeros().scale() > 0) {
            // M-Pesa only moves whole shillings
            throw new IllegalArgumentException("Plan price must be a whole number of shillings (e.g. 3000).");
        }
        MembershipPlan plan = MembershipPlan.builder()
                .name(request.getName())
                .description(request.getDescription())
                .durationDays(request.getDurationDays())
                .price(price.setScale(2))
                .isPopular(request.getIsPopular() != null && request.getIsPopular())
                .isActive(true)
                .build();
        MembershipPlan saved = planRepository.save(plan);

        auditService.log("MEMBERSHIP_PLAN_CREATED", "MEMBERSHIP_PLAN", saved.getId().toString(),
                String.format("Created membership plan '%s' (KES %s for %d days)", saved.getName(), saved.getPrice(), saved.getDurationDays()));

        return saved;
    }

    @Transactional
    public MembershipPlan updatePlan(UUID planId, UpdatePlanRequest request) {
        MembershipPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership plan not found"));

        BigDecimal price = request.getPrice();
        if (price.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Plan price must be a whole number of shillings (e.g. 3000).");
        }

        plan.setName(request.getName().trim());
        plan.setDescription(request.getDescription());
        plan.setDurationDays(request.getDurationDays());
        plan.setPrice(price.setScale(2));
        if (request.getIsPopular() != null) {
            plan.setIsPopular(request.getIsPopular());
        }
        if (request.getIsActive() != null) {
            plan.setIsActive(request.getIsActive());
        }

        MembershipPlan saved = planRepository.save(plan);
        auditService.log("MEMBERSHIP_PLAN_UPDATED", "MEMBERSHIP_PLAN", saved.getId().toString(),
                String.format("Updated membership plan '%s' (KES %s for %d days)", saved.getName(), saved.getPrice(), saved.getDurationDays()));
        return saved;
    }

    @Transactional
    public void deactivatePlan(UUID planId) {
        MembershipPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new ResourceNotFoundException("Membership plan not found"));
        plan.setIsActive(false);
        planRepository.save(plan);

        auditService.log("MEMBERSHIP_PLAN_DEACTIVATED", "MEMBERSHIP_PLAN", plan.getId().toString(),
                String.format("Deactivated membership plan '%s'", plan.getName()));
    }

    /**
     * Front-desk payment: CASH, or MPESA when the member already paid the Paybill/Till
     * directly and staff enter the M-Pesa receipt code from the confirmation SMS.
     */
    @Transactional
    public PaymentResponse recordPayment(RecordPaymentRequest request, String staffEmail) {
        PaymentMethod method = request.getPaymentMethod();
        if (method == null || !method.isAcceptedForNewPayments()) {
            throw new IllegalArgumentException("Only Cash or M-Pesa payments are accepted.");
        }

        String receipt = null;
        if (method == PaymentMethod.MPESA) {
            receipt = request.getMpesaReceipt() != null ? request.getMpesaReceipt().trim().toUpperCase() : "";
            if (!MPESA_RECEIPT.matcher(receipt).matches()) {
                throw new IllegalArgumentException("Enter the 10-character M-Pesa code from the confirmation SMS (e.g. QKJ4ABC123).");
            }
            if (paymentRepository.existsByPaymentMethodAndTransactionIdIgnoreCase(PaymentMethod.MPESA, receipt)) {
                throw new BusinessRuleException("DUPLICATE_MPESA_RECEIPT",
                        "M-Pesa code " + receipt + " has already been used for a payment.");
            }
        }

        MemberProfile profile = memberProfileRepository.findById(request.getMemberProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Membership plan not found"));
        User staff = staffEmail != null ? userRepository.findByEmail(staffEmail).orElse(null) : null;

        BigDecimal amount = request.getAmount() != null ? request.getAmount() : plan.getPrice();
        Payment payment = activateMembership(profile, plan, amount, method, receipt, staff,
                request.getStartDate(), request.getNotes());
        return mapToPaymentResponse(payment);
    }

    /**
     * Cash payment initiated by a member for their own membership or by staff at the front desk.
     */
    @Transactional
    public PaymentResponse recordCashPayment(CashPaymentRequest request, String actorEmail) {
        User actor = userRepository.findByEmail(actorEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        MemberProfile profile;
        if (actor.getRole() == Role.ROLE_MEMBER) {
            profile = memberProfileRepository.findByUserId(actor.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));
            if (request.getMemberProfileId() != null && !request.getMemberProfileId().equals(profile.getId())) {
                throw new org.springframework.security.access.AccessDeniedException("Members may only pay for their own membership.");
            }
        } else {
            if (request.getMemberProfileId() == null) {
                throw new IllegalArgumentException("Member profile ID is required.");
            }
            profile = memberProfileRepository.findById(request.getMemberProfileId())
                    .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        }

        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Membership plan not found"));

        String notes = request.getNotes() != null && !request.getNotes().isBlank()
                ? request.getNotes().trim()
                : "Cash payment";
        Payment payment = activateMembership(profile, plan, plan.getPrice(), PaymentMethod.CASH, null, actor,
                LocalDate.now(), notes);
        return mapToPaymentResponse(payment);
    }

    /**
     * M-Pesa payment recorded directly by a member (or staff) using the 10-character M-Pesa confirmation code.
     */
    @Transactional
    public PaymentResponse recordMpesaPayment(MpesaDirectPaymentRequest request, String actorEmail) {
        User actor = userRepository.findByEmail(actorEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        MemberProfile profile;
        if (actor.getRole() == Role.ROLE_MEMBER) {
            profile = memberProfileRepository.findByUserId(actor.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));
            if (request.getMemberProfileId() != null && !request.getMemberProfileId().equals(profile.getId())) {
                throw new org.springframework.security.access.AccessDeniedException("Members may only pay for their own membership.");
            }
        } else {
            if (request.getMemberProfileId() == null) {
                throw new IllegalArgumentException("Member profile ID is required.");
            }
            profile = memberProfileRepository.findById(request.getMemberProfileId())
                    .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        }

        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Membership plan not found"));

        String receipt = request.getMpesaReceipt() != null ? request.getMpesaReceipt().trim().toUpperCase() : "";
        if (!MPESA_RECEIPT.matcher(receipt).matches()) {
            throw new IllegalArgumentException("Enter the 10-character M-Pesa confirmation code (e.g. QKJ4ABC123).");
        }
        if (paymentRepository.existsByPaymentMethodAndTransactionIdIgnoreCase(PaymentMethod.MPESA, receipt)) {
            throw new BusinessRuleException("DUPLICATE_MPESA_RECEIPT",
                    "M-Pesa code " + receipt + " has already been used for a payment.");
        }

        String phoneSuffix = request.getPhone() != null && !request.getPhone().isBlank()
                ? " (" + request.getPhone().trim() + ")"
                : "";
        String notes = request.getNotes() != null && !request.getNotes().isBlank()
                ? request.getNotes().trim()
                : "M-Pesa payment" + phoneSuffix;

        Payment payment = activateMembership(profile, plan, plan.getPrice(), PaymentMethod.MPESA, receipt, actor,
                LocalDate.now(), notes);
        return mapToPaymentResponse(payment);
    }

    /**
     * Creates (or chains) a subscription for the plan, plus its payment and invoice.
     * Shared by counter payments and confirmed M-Pesa STK payments.
     */
    @Transactional
    public Payment activateMembership(MemberProfile profile, MembershipPlan plan, BigDecimal amount,
                                      PaymentMethod method, String transactionId, User recordedBy,
                                      LocalDate requestedStart, String notes) {
        Optional<MemberSubscription> currentSub = subscriptionRepository.findTopByMemberProfileIdOrderByEndDateDesc(profile.getId());
        LocalDate startDate = requestedStart != null ? requestedStart : LocalDate.now();
        if (currentSub.isPresent() && currentSub.get().getEndDate().isAfter(LocalDate.now())
                && currentSub.get().getStatus() != SubscriptionStatus.CANCELLED) {
            // Renewing early: the new period starts the day after the current one ends
            startDate = currentSub.get().getEndDate().plusDays(1);
        }
        LocalDate endDate = startDate.plusDays(plan.getDurationDays());

        MemberSubscription subscription = subscriptionRepository.save(MemberSubscription.builder()
                .memberProfile(profile)
                .plan(plan)
                .startDate(startDate)
                .endDate(endDate)
                .currentPeriodStart(startDate)
                .currentPeriodEnd(endDate)
                .status(SubscriptionStatus.ACTIVE)
                .autoRenew(true)
                .build());

        String invoiceNumber = invoiceNumberGenerator.next();
        Payment payment = paymentRepository.save(Payment.builder()
                .memberProfile(profile)
                .subscription(subscription)
                .amount(amount)
                .paymentMethod(method)
                .invoiceNumber(invoiceNumber)
                .gateway(method == PaymentMethod.MPESA ? "MPESA" : "CASH")
                .transactionId(transactionId)
                .status("COMPLETED")
                .currency(CURRENCY)
                .recordedByUser(recordedBy)
                .notes(notes)
                .build());

        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumber)
                .memberProfile(profile)
                .subscription(subscription)
                .payment(payment)
                .subtotal(amount)
                .totalAmount(amount)
                .currency(CURRENCY)
                .status(InvoiceStatus.PAID)
                .paidAt(LocalDateTime.now())
                .notes(notes)
                .build();
        invoice.getLineItems().add(InvoiceLineItem.builder()
                .invoice(invoice)
                .description(plan.getName() + " Membership (" + plan.getDurationDays() + " days)")
                .quantity(1)
                .unitPrice(amount)
                .amount(amount)
                .isProratedCredit(false)
                .build());
        invoiceRepository.save(invoice);

        auditService.log("PAYMENT_RECORDED", "PAYMENT", payment.getId().toString(),
                String.format("%s payment %s of KES %s for %s (%s) on plan %s%s",
                        method, invoiceNumber, amount, profile.getUser().getFullName(), profile.getMemberCode(),
                        plan.getName(), transactionId != null ? " [ref " + transactionId + "]" : ""),
                recordedBy != null ? recordedBy.getEmail() : "SYSTEM", recordedBy != null ? recordedBy.getRole().name() : "SYSTEM");

        return payment;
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

    @Transactional(readOnly = true)
    public PagedResponse<InvoiceResponse> getInvoicesPaged(int page, int size, String search) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<Invoice> invoicePage;

        if (search != null && !search.trim().isEmpty()) {
            invoicePage = invoiceRepository.searchInvoicesPaged(search.trim(), pageable);
        } else {
            invoicePage = invoiceRepository.findAllByOrderByIssueDateDesc(pageable);
        }

        List<InvoiceResponse> mapped = invoicePage.getContent().stream()
                .map(this::mapToInvoiceResponse)
                .collect(Collectors.toList());

        return PagedResponse.fromPage(invoicePage, mapped);
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponse> getMemberInvoices(String userEmail) {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userEmail));
        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Member profile not found for user: " + userEmail));

        return invoiceRepository.findByMemberProfileIdOrderByIssueDateDesc(profile.getId()).stream()
                .map(this::mapToInvoiceResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public byte[] getInvoicePdf(UUID invoiceId) throws IOException {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice not found"));

        return pdfInvoiceGenerator.generateInvoicePdf(invoice);
    }

    @Transactional(readOnly = true)
    public List<SubscriptionResponse> getMemberSubscriptions(String userEmail) {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userEmail));
        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Member profile not found for user: " + userEmail));

        return subscriptionRepository.findByMemberProfileIdOrderByCreatedAtDesc(profile.getId()).stream()
                .map(lifecycleService::mapToSubscriptionResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PagedResponse<SubscriptionResponse> getAllSubscriptionsPaged(int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<MemberSubscription> subPage = subscriptionRepository.findAll(pageable);

        List<SubscriptionResponse> mapped = subPage.getContent().stream()
                .map(lifecycleService::mapToSubscriptionResponse)
                .collect(Collectors.toList());

        return PagedResponse.fromPage(subPage, mapped);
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
                .gateway(p.getGateway())
                .transactionId(p.getTransactionId())
                .status(p.getStatus())
                .currency(p.getCurrency())
                .notes(p.getNotes())
                .build();
    }

    private InvoiceResponse mapToInvoiceResponse(Invoice inv) {
        List<InvoiceLineItemResponse> lineItems = inv.getLineItems().stream()
                .map(li -> InvoiceLineItemResponse.builder()
                        .id(li.getId())
                        .description(li.getDescription())
                        .quantity(li.getQuantity())
                        .unitPrice(li.getUnitPrice())
                        .amount(li.getAmount())
                        .isProratedCredit(li.getIsProratedCredit())
                        .build())
                .collect(Collectors.toList());

        return InvoiceResponse.builder()
                .id(inv.getId())
                .invoiceNumber(inv.getInvoiceNumber())
                .memberProfileId(inv.getMemberProfile().getId())
                .memberName(inv.getMemberProfile().getUser().getFullName())
                .memberCode(inv.getMemberProfile().getMemberCode())
                .planName(inv.getSubscription() != null ? inv.getSubscription().getPlan().getName() : "General Membership")
                .subtotal(inv.getSubtotal())
                .discountAmount(inv.getDiscountAmount())
                .taxAmount(inv.getTaxAmount())
                .totalAmount(inv.getTotalAmount())
                .currency(inv.getCurrency())
                .status(inv.getStatus())
                .issueDate(inv.getIssueDate())
                .paidAt(inv.getPaidAt())
                .paymentMethod(inv.getPayment() != null ? inv.getPayment().getPaymentMethod().name() : "N/A")
                .lineItems(lineItems)
                .build();
    }
}
