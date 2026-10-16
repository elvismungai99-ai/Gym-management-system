package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.BillingDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.entity.*;
import com.gym.gateway.PaymentGateway;
import com.gym.gateway.PaymentGatewayRegistry;
import com.gym.gateway.dto.PaymentGatewayDTOs.*;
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

    private final MembershipPlanRepository planRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final PaymentRepository paymentRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final UserRepository userRepository;
    private final InvoiceRepository invoiceRepository;
    private final SavedPaymentMethodRepository savedPaymentMethodRepository;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final PdfInvoiceGenerator pdfInvoiceGenerator;
    private final AuditService auditService;
    private final SubscriptionLifecycleService lifecycleService;
    private final InvoiceNumberGenerator invoiceNumberGenerator;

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
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));

        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Membership plan not found"));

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
                .currentPeriodStart(startDate)
                .currentPeriodEnd(endDate)
                .status(SubscriptionStatus.ACTIVE)
                .autoRenew(true)
                .build();

        MemberSubscription savedSub = subscriptionRepository.save(subscription);

        String invoiceNumber = invoiceNumberGenerator.next();

        Payment payment = Payment.builder()
                .memberProfile(profile)
                .subscription(savedSub)
                .amount(request.getAmount())
                .paymentMethod(request.getPaymentMethod())
                .invoiceNumber(invoiceNumber)
                .gateway(request.getGateway() != null ? request.getGateway() : "MANUAL")
                .status("COMPLETED")
                .currency("USD")
                .recordedByUser(staff)
                .notes(request.getNotes())
                .build();

        Payment savedPayment = paymentRepository.save(payment);

        // Create formal itemized Invoice
        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumber)
                .memberProfile(profile)
                .subscription(savedSub)
                .payment(savedPayment)
                .subtotal(request.getAmount())
                .totalAmount(request.getAmount())
                .status(InvoiceStatus.PAID)
                .paidAt(LocalDateTime.now())
                .notes(request.getNotes())
                .build();

        InvoiceLineItem lineItem = InvoiceLineItem.builder()
                .invoice(invoice)
                .description(plan.getName() + " Membership (" + plan.getDurationDays() + " days)")
                .quantity(1)
                .unitPrice(request.getAmount())
                .amount(request.getAmount())
                .isProratedCredit(false)
                .build();

        invoice.getLineItems().add(lineItem);
        invoiceRepository.save(invoice);

        auditService.log("PAYMENT_RECORDED", "PAYMENT", savedPayment.getId().toString(),
                String.format("Recorded payment invoice %s of $%s for member %s (%s) on plan %s",
                        savedPayment.getInvoiceNumber(), savedPayment.getAmount(), profile.getUser().getFullName(),
                        profile.getMemberCode(), plan.getName()),
                staff != null ? staff.getEmail() : "SYSTEM", staff != null ? staff.getRole().name() : "SYSTEM");

        return mapToPaymentResponse(savedPayment);
    }

    @Transactional
    public HostedCheckoutResponse createHostedCheckout(HostedCheckoutRequest request, String userEmail) {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userEmail));

        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Member profile not found for user: " + userEmail));

        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Plan not found"));

        String gatewayId = request.getGateway() != null ? request.getGateway() : "STRIPE";
        PaymentGateway gateway = gatewayRegistry.getGateway(gatewayId);

        CheckoutSessionRequest sessionRequest = CheckoutSessionRequest.builder()
                .memberProfileId(profile.getId())
                .planId(plan.getId())
                .planName(plan.getName())
                .amount(plan.getPrice())
                .currency(request.getCurrency() != null ? request.getCurrency() : "USD")
                .customerEmail(user.getEmail())
                .customerName(user.getFullName())
                .customerPhone(request.getPhone() != null ? request.getPhone() : user.getPhone())
                .successUrl("/member?checkout=success")
                .cancelUrl("/member?checkout=cancel")
                .idempotencyKey("chk_" + profile.getId() + "_" + plan.getId() + "_" + System.currentTimeMillis())
                .build();

        HostedCheckoutResponse response = gateway.createHostedCheckoutSession(sessionRequest);

        auditService.log("HOSTED_CHECKOUT_INITIATED", "CHECKOUT", response.getSessionId(),
                String.format("Initiated %s hosted checkout session for %s on plan %s ($%s)",
                        gatewayId, user.getEmail(), plan.getName(), plan.getPrice()),
                userEmail, user.getRole().name());

        return response;
    }

    @Transactional
    public PaymentResponse chargeTokenizedCard(TokenizeCardRequest request, String userEmail) {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userEmail));

        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new IllegalArgumentException("Member profile not found for user: " + userEmail));

        MembershipPlan plan = planRepository.findById(request.getPlanId())
                .orElseThrow(() -> new ResourceNotFoundException("Plan not found"));

        String gatewayId = request.getGateway() != null ? request.getGateway() : "STRIPE";
        // Self-service: members can never "pay" through the staff-only counter gateway
        PaymentGateway gateway = gatewayRegistry.getSelfServiceGateway(gatewayId);
        gatewayId = gateway.getGatewayId();

        // 1. Save tokenized payment method (Zero raw card numbers stored)
        SavedPaymentMethod savedPm = SavedPaymentMethod.builder()
                .memberProfile(profile)
                .gateway(gatewayId)
                .paymentMethodToken(request.getPaymentMethodToken())
                .cardBrand(request.getCardBrand() != null ? request.getCardBrand() : "VISA")
                .cardLast4(request.getCardLast4() != null ? request.getCardLast4() : "4242")
                .expMonth(request.getExpMonth())
                .expYear(request.getExpYear())
                .isDefault(true)
                .build();
        savedPaymentMethodRepository.save(savedPm);

        // 2. Charge token via Gateway
        PaymentResult result = gateway.chargeToken(ChargeTokenRequest.builder()
                .paymentMethodToken(request.getPaymentMethodToken())
                .amount(plan.getPrice())
                .currency("USD")
                .customerEmail(user.getEmail())
                .description("Gym Membership: " + plan.getName())
                .idempotencyKey("tok_ch_" + profile.getId() + "_" + System.currentTimeMillis())
                .build());

        if (!result.isSuccess()) {
            throw new BusinessRuleException("PAYMENT_DECLINED", "Card charge failed: " + result.getErrorMessage());
        }

        // 3. Create active subscription
        Optional<MemberSubscription> currentSub = subscriptionRepository.findTopByMemberProfileIdOrderByEndDateDesc(profile.getId());
        LocalDate startDate = LocalDate.now();
        if (currentSub.isPresent() && currentSub.get().getEndDate().isAfter(LocalDate.now())) {
            startDate = currentSub.get().getEndDate().plusDays(1);
        }
        LocalDate endDate = startDate.plusDays(plan.getDurationDays());

        MemberSubscription sub = MemberSubscription.builder()
                .memberProfile(profile)
                .plan(plan)
                .startDate(startDate)
                .endDate(endDate)
                .currentPeriodStart(startDate)
                .currentPeriodEnd(endDate)
                .status(SubscriptionStatus.ACTIVE)
                .autoRenew(true)
                .paymentMethodToken(request.getPaymentMethodToken())
                .build();
        MemberSubscription savedSub = subscriptionRepository.save(sub);

        // 4. Record Payment & Invoice
        String invoiceNumber = invoiceNumberGenerator.next();
        Payment payment = Payment.builder()
                .memberProfile(profile)
                .subscription(savedSub)
                .amount(plan.getPrice())
                .paymentMethod(PaymentMethod.CARD)
                .invoiceNumber(invoiceNumber)
                .gateway(gatewayId)
                .transactionId(result.getTransactionId())
                .status("COMPLETED")
                .currency("USD")
                .notes("Tokenized card checkout: " + result.getPaymentMethodDetails())
                .build();
        Payment savedPayment = paymentRepository.save(payment);

        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumber)
                .memberProfile(profile)
                .subscription(savedSub)
                .payment(savedPayment)
                .subtotal(plan.getPrice())
                .totalAmount(plan.getPrice())
                .status(InvoiceStatus.PAID)
                .paidAt(LocalDateTime.now())
                .notes("Paid via tokenized card: " + result.getPaymentMethodDetails())
                .build();

        InvoiceLineItem lineItem = InvoiceLineItem.builder()
                .invoice(invoice)
                .description(plan.getName() + " Membership (" + plan.getDurationDays() + " days)")
                .quantity(1)
                .unitPrice(plan.getPrice())
                .amount(plan.getPrice())
                .isProratedCredit(false)
                .build();
        invoice.getLineItems().add(lineItem);
        invoiceRepository.save(invoice);

        auditService.log("TOKENIZED_PAYMENT_SUCCESS", "PAYMENT", savedPayment.getId().toString(),
                String.format("Successfully charged token for %s on plan %s ($%s)",
                        user.getEmail(), plan.getName(), plan.getPrice()),
                userEmail, user.getRole().name());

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
