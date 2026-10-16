package com.gym;

import com.gym.dto.BillingDTOs.*;
import com.gym.entity.*;
import com.gym.repository.*;
import com.gym.service.*;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class RevenueEngineVerificationRunner {

    private static int passedTests = 0;
    private static int failedTests = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  RUNNING PHASE 2 REVENUE ENGINE TEST SUITE       ");
        System.out.println("==================================================");

        testSubscriptionLifecycleFreezeAndUnfreeze();
        testSubscriptionCancellation();
        testProrationCalculationOnUpgrade();
        testPdfInvoiceGeneration();

        System.out.println("==================================================");
        System.out.printf("  TEST RESULTS: %d PASSED, %d FAILED\n", passedTests, failedTests);
        System.out.println("==================================================");

        if (failedTests > 0) {
            System.exit(1);
        }
    }

    private static void assertEquals(Object expected, Object actual, String testName) {
        if (Objects.equals(expected, actual)) {
            passedTests++;
            System.out.printf("  [PASS] %s\n", testName);
        } else {
            failedTests++;
            System.err.printf("  [FAIL] %s - Expected: '%s', Actual: '%s'\n", testName, expected, actual);
        }
    }

    private static void assertTrue(boolean condition, String testName) {
        if (condition) {
            passedTests++;
            System.out.printf("  [PASS] %s\n", testName);
        } else {
            failedTests++;
            System.err.printf("  [FAIL] %s - Expected true, got false\n", testName);
        }
    }

    private static void testSubscriptionLifecycleFreezeAndUnfreeze() {
        System.out.println("\n[2] Subscription Lifecycle: Freeze and Unfreeze (Days Preserved)");

        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        MembershipPlanRepository planRepo = mock(MembershipPlanRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);
        InvoiceRepository invRepo = mock(InvoiceRepository.class);
        AuditService audit = mock(AuditService.class);

        SubscriptionLifecycleService service = new SubscriptionLifecycleService(
                subRepo, planRepo, payRepo, invRepo, audit, invoiceNumbers(), mock(EmailService.class)
        );

        UUID subId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("gymmember@test.com").firstName("Jane").lastName("Doe").build();
        MemberProfile profile = MemberProfile.builder().id(UUID.randomUUID()).user(user).memberCode("M-101").build();
        MembershipPlan plan = MembershipPlan.builder().id(UUID.randomUUID()).name("Monthly Standard").price(new BigDecimal("50.00")).durationDays(30).build();

        LocalDate start = LocalDate.now().minusDays(10);
        LocalDate end = start.plusDays(30);

        MemberSubscription sub = MemberSubscription.builder()
                .id(subId)
                .memberProfile(profile)
                .plan(plan)
                .startDate(start)
                .endDate(end)
                .currentPeriodStart(start)
                .currentPeriodEnd(end)
                .status(SubscriptionStatus.ACTIVE)
                .autoRenew(true)
                .build();

        when(subRepo.findById(subId)).thenReturn(Optional.of(sub));
        when(subRepo.save(any(MemberSubscription.class))).thenAnswer(i -> i.getArgument(0));

        // 1. Freeze Subscription
        FreezeSubscriptionRequest freezeReq = FreezeSubscriptionRequest.builder()
                .freezeStartDate(LocalDate.now())
                .expectedResumeDate(LocalDate.now().plusDays(14))
                .reason("Shoulder injury rehab")
                .build();

        SubscriptionResponse frozenRes = service.freezeSubscription(subId, freezeReq, "staff@gym.com");
        assertEquals(SubscriptionStatus.FROZEN, frozenRes.getStatus(), "Subscription transitions to FROZEN");
        assertEquals("Shoulder injury rehab", frozenRes.getFreezeReason(), "Freeze reason recorded");
        assertTrue(sub.isFrozen(), "isFrozen() helper returns true");
        assertTrue(!sub.isCurrentlyActive(), "isCurrentlyActive() helper returns false while frozen");

        // 2. Unfreeze Subscription (Simulate 5 days frozen)
        sub.setFreezeStartDate(LocalDate.now().minusDays(5));
        LocalDate originalEndDate = sub.getEndDate();

        SubscriptionResponse unfreezeRes = service.unfreezeSubscription(subId, "staff@gym.com");
        assertEquals(SubscriptionStatus.ACTIVE, unfreezeRes.getStatus(), "Subscription restored to ACTIVE");
        assertTrue(unfreezeRes.getEndDate().isAfter(originalEndDate), "End date extended by days frozen");
        assertEquals(5L, java.time.temporal.ChronoUnit.DAYS.between(originalEndDate, unfreezeRes.getEndDate()), "Extended by exact 5 days frozen");
    }

    private static void testSubscriptionCancellation() {
        System.out.println("\n[3] Subscription Cancellation: Immediate vs At Period End");

        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        MembershipPlanRepository planRepo = mock(MembershipPlanRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);
        InvoiceRepository invRepo = mock(InvoiceRepository.class);
        AuditService audit = mock(AuditService.class);

        SubscriptionLifecycleService service = new SubscriptionLifecycleService(
                subRepo, planRepo, payRepo, invRepo, audit, invoiceNumbers(), mock(EmailService.class)
        );

        UUID subId = UUID.randomUUID();
        User user = User.builder().id(UUID.randomUUID()).email("canceller@test.com").firstName("Mark").lastName("Hill").build();
        MemberProfile profile = MemberProfile.builder().id(UUID.randomUUID()).user(user).memberCode("M-102").build();
        MembershipPlan plan = MembershipPlan.builder().id(UUID.randomUUID()).name("Monthly Standard").price(new BigDecimal("50.00")).durationDays(30).build();

        MemberSubscription sub = MemberSubscription.builder()
                .id(subId)
                .memberProfile(profile)
                .plan(plan)
                .startDate(LocalDate.now().minusDays(10))
                .endDate(LocalDate.now().plusDays(20))
                .status(SubscriptionStatus.ACTIVE)
                .autoRenew(true)
                .build();

        when(subRepo.findById(subId)).thenReturn(Optional.of(sub));
        when(subRepo.save(any(MemberSubscription.class))).thenAnswer(i -> i.getArgument(0));

        // Schedule cancellation at period end
        CancelSubscriptionRequest atEndReq = CancelSubscriptionRequest.builder()
                .immediately(false)
                .reason("Moving away next month")
                .build();

        SubscriptionResponse atEndRes = service.cancelSubscription(subId, atEndReq, "canceller@test.com");
        assertEquals(SubscriptionStatus.ACTIVE, atEndRes.getStatus(), "Remains ACTIVE until end of period");
        assertTrue(atEndRes.getCancelAtPeriodEnd(), "cancelAtPeriodEnd marked true");
        assertTrue(!atEndRes.getAutoRenew(), "autoRenew disabled");

        // Immediate cancellation
        CancelSubscriptionRequest immReq = CancelSubscriptionRequest.builder()
                .immediately(true)
                .reason("Immediate cancellation requested")
                .build();

        SubscriptionResponse immRes = service.cancelSubscription(subId, immReq, "canceller@test.com");
        assertEquals(SubscriptionStatus.CANCELLED, immRes.getStatus(), "Immediately cancelled transitions to CANCELLED");
    }

    private static void testProrationCalculationOnUpgrade() {
        System.out.println("\n[4] Mathematical Proration Engine on Plan Upgrade");

        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        MembershipPlanRepository planRepo = mock(MembershipPlanRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);
        InvoiceRepository invRepo = mock(InvoiceRepository.class);
        AuditService audit = mock(AuditService.class);

        SubscriptionLifecycleService service = new SubscriptionLifecycleService(
                subRepo, planRepo, payRepo, invRepo, audit, invoiceNumbers(), mock(EmailService.class)
        );

        UUID subId = UUID.randomUUID();
        UUID oldPlanId = UUID.randomUUID();
        UUID newPlanId = UUID.randomUUID();

        // Old Plan: $60 for 30 days = $2.00/day
        MembershipPlan oldPlan = MembershipPlan.builder()
                .id(oldPlanId)
                .name("Standard Fitness")
                .price(new BigDecimal("60.00"))
                .durationDays(30)
                .build();

        // New Plan: $120 for 30 days
        MembershipPlan newPlan = MembershipPlan.builder()
                .id(newPlanId)
                .name("VIP Pro Elite")
                .price(new BigDecimal("120.00"))
                .durationDays(30)
                .build();

        // Member is 10 days in, 20 days remaining => 20 days * $2.00/day = $40.00 unused credit!
        LocalDate start = LocalDate.now().minusDays(10);
        LocalDate end = LocalDate.now().plusDays(20);

        User user = User.builder().id(UUID.randomUUID()).email("upgrade@test.com").firstName("Sam").lastName("Adams").build();
        MemberProfile profile = MemberProfile.builder().id(UUID.randomUUID()).user(user).memberCode("M-103").build();

        MemberSubscription sub = MemberSubscription.builder()
                .id(subId)
                .memberProfile(profile)
                .plan(oldPlan)
                .startDate(start)
                .endDate(end)
                .currentPeriodStart(start)
                .currentPeriodEnd(end)
                .status(SubscriptionStatus.ACTIVE)
                .build();

        when(subRepo.findById(subId)).thenReturn(Optional.of(sub));
        when(planRepo.findById(newPlanId)).thenReturn(Optional.of(newPlan));

        ProrationPreviewResponse preview = service.previewProration(subId, newPlanId);

        assertEquals(20, preview.getRemainingDays(), "Remaining days calculated accurately");
        assertEquals(new BigDecimal("2.00"), preview.getDailyRate(), "Daily rate is $2.00");
        assertEquals(new BigDecimal("40.00"), preview.getUnusedCredit(), "Unused credit calculated as $40.00");
        // Net charge today = $120.00 - $40.00 = $80.00
        assertEquals(new BigDecimal("80.00"), preview.getNetChargeToday(), "Net charge today is exactly $80.00");

        // Fractional credit is rounded so the member pays whole shillings (M-Pesa/cash)
        MembershipPlan oddPlan = MembershipPlan.builder().id(UUID.randomUUID()).name("Odd").price(new BigDecimal("100.00")).durationDays(30).build();
        when(planRepo.findById(oddPlan.getId())).thenReturn(Optional.of(oddPlan));
        sub.setPlan(MembershipPlan.builder().id(oldPlanId).name("Third").price(new BigDecimal("70.00")).durationDays(30).build());
        ProrationPreviewResponse odd = service.previewProration(subId, oddPlan.getId());
        // 70/30 = 2.3333/day * 20 = 46.67 credit -> 100 - 46.67 = 53.33 -> rounded up to 54
        assertEquals(new BigDecimal("54.00"), odd.getNetChargeToday(), "Net charge rounded up to whole shillings (KES 54)");
        sub.setPlan(oldPlan);

        // Cash upgrade records a payment and an itemised invoice with the unused-days credit
        when(payRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(subRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        List<Invoice> savedInvoices = new ArrayList<>();
        when(invRepo.save(any())).thenAnswer(inv -> { savedInvoices.add(inv.getArgument(0)); return inv.getArgument(0); });
        Payment cash = service.applyUpgrade(sub, newPlan, preview.getNetChargeToday(), PaymentMethod.CASH, null, "admin@test.com");
        assertTrue(cash != null && cash.getPaymentMethod() == PaymentMethod.CASH && "KES".equals(cash.getCurrency()), "Cash upgrade payment recorded in KES");
        assertTrue(sub.getPlan() == newPlan && sub.getStatus() == SubscriptionStatus.ACTIVE, "Subscription moved to the new plan");
        assertTrue(savedInvoices.size() == 1 && savedInvoices.get(0).getLineItems().stream().anyMatch(InvoiceLineItem::getIsProratedCredit),
                "Invoice itemises the unused-days credit");
    }

    private static void testPdfInvoiceGeneration() {
        System.out.println("\n[8] Pure Java PDF Invoice Generation");

        PdfInvoiceGenerator generator = new PdfInvoiceGenerator();

        User user = User.builder().id(UUID.randomUUID()).email("pdftester@example.com").firstName("Alex").lastName("Taylor").build();
        MemberProfile profile = MemberProfile.builder().id(UUID.randomUUID()).user(user).memberCode("M-999").build();
        MembershipPlan plan = MembershipPlan.builder().id(UUID.randomUUID()).name("Annual Elite").price(new BigDecimal("499.00")).durationDays(365).build();

        MemberSubscription sub = MemberSubscription.builder()
                .id(UUID.randomUUID())
                .memberProfile(profile)
                .plan(plan)
                .startDate(LocalDate.now())
                .endDate(LocalDate.now().plusDays(365))
                .status(SubscriptionStatus.ACTIVE)
                .build();

        Invoice invoice = Invoice.builder()
                .id(UUID.randomUUID())
                .invoiceNumber("INV-2026-00042")
                .memberProfile(profile)
                .subscription(sub)
                .subtotal(new BigDecimal("499.00"))
                .totalAmount(new BigDecimal("499.00"))
                .currency("USD")
                .status(InvoiceStatus.PAID)
                .issueDate(LocalDateTime.now())
                .paidAt(LocalDateTime.now())
                .lineItems(new ArrayList<>(List.of(
                        InvoiceLineItem.builder()
                                .description("Annual Elite Membership (365 days)")
                                .quantity(1)
                                .unitPrice(new BigDecimal("499.00"))
                                .amount(new BigDecimal("499.00"))
                                .isProratedCredit(false)
                                .build()
                )))
                .build();

        try {
            byte[] pdfBytes = generator.generateInvoicePdf(invoice);
            assertTrue(pdfBytes != null && pdfBytes.length > 500, "PDF byte array generated with content");

            String pdfHeader = new String(pdfBytes, 0, 8, StandardCharsets.UTF_8);
            assertTrue(pdfHeader.startsWith("%PDF-1.4"), "Valid PDF-1.4 header format");

            String pdfContent = new String(pdfBytes, StandardCharsets.UTF_8);
            assertTrue(pdfContent.contains("xref"), "PDF contains cross-reference table");
            assertTrue(pdfContent.contains("%%EOF"), "PDF terminates with standard %%EOF");
            assertTrue(pdfContent.contains("PULSE GYM & FITNESS"), "PDF contains branded gym title");
            assertTrue(pdfContent.contains("Alex Taylor"), "PDF contains member full name");
            assertTrue(pdfContent.contains("INV-2026-00042"), "PDF contains invoice number");

        } catch (IOException e) {
            failedTests++;
            System.err.println("  [FAIL] testPdfInvoiceGeneration threw IOException: " + e.getMessage());
        }
    }

    private static InvoiceNumberGenerator invoiceNumbers() {
        InvoiceNumberGenerator generator = mock(InvoiceNumberGenerator.class);
        when(generator.next()).thenReturn("INV-TEST-000001");
        return generator;
    }
}
