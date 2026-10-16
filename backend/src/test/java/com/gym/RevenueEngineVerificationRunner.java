package com.gym;

import com.gym.dto.BillingDTOs.*;
import com.gym.entity.*;
import com.gym.gateway.PaymentGateway;
import com.gym.gateway.PaymentGatewayRegistry;
import com.gym.gateway.dto.PaymentGatewayDTOs.*;
import com.gym.gateway.impl.ManualCashGateway;
import com.gym.gateway.impl.MpesaPaymentGateway;
import com.gym.gateway.impl.StripePaymentGateway;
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

        testPaymentGatewayAbstractionAndRegistry();
        testSubscriptionLifecycleFreezeAndUnfreeze();
        testSubscriptionCancellation();
        testProrationCalculationOnUpgrade();
        testWebhookCryptographicSignatureVerification();
        testWebhookIdempotency();
        testDunningRetryAndExhaustionLifecycle();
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

    private static void testPaymentGatewayAbstractionAndRegistry() {
        System.out.println("\n[1] Payment Gateway Abstraction & Dynamic Registry");

        StripePaymentGateway stripe = new StripePaymentGateway();
        ReflectionTestUtils.setField(stripe, "secretKey", "sk_test_123");
        ReflectionTestUtils.setField(stripe, "webhookSecret", "whsec_test_secret");

        MpesaPaymentGateway mpesa = new MpesaPaymentGateway();
        ReflectionTestUtils.setField(mpesa, "businessShortCode", "174379");
        ReflectionTestUtils.setField(mpesa, "passkey", "test_passkey");

        ManualCashGateway manual = new ManualCashGateway();

        PaymentGatewayRegistry registry = new PaymentGatewayRegistry(List.of(stripe, mpesa, manual));

        assertTrue(registry.hasGateway("STRIPE"), "Registry contains STRIPE");
        assertTrue(registry.hasGateway("MPESA"), "Registry contains MPESA");
        assertTrue(registry.hasGateway("MANUAL"), "Registry contains MANUAL");
        assertEquals("STRIPE", registry.getGateway("stripe").getGatewayId(), "Registry resolves case-insensitive");

        // Hosted Checkout Session Creation
        CheckoutSessionRequest sessionReq = CheckoutSessionRequest.builder()
                .memberProfileId(UUID.randomUUID())
                .amount(new BigDecimal("49.99"))
                .currency("USD")
                .customerEmail("member@example.com")
                .build();
        HostedCheckoutResponse sessionRes = stripe.createHostedCheckoutSession(sessionReq);
        assertTrue(sessionRes.getCheckoutUrl().contains("checkout.stripe.com"), "Stripe hosted checkout URL created");
        assertEquals("STRIPE", sessionRes.getGateway(), "Gateway ID matches in response");

        // Tokenized Charge Success
        ChargeTokenRequest chargeReq = ChargeTokenRequest.builder()
                .paymentMethodToken("pm_card_visa")
                .amount(new BigDecimal("49.99"))
                .currency("USD")
                .customerEmail("member@example.com")
                .build();
        PaymentResult chargeRes = stripe.chargeToken(chargeReq);
        assertTrue(chargeRes.isSuccess(), "Token charge succeeded");
        assertTrue(chargeRes.getTransactionId().startsWith("ch_"), "Stripe transaction ID generated");

        // Tokenized Charge Decline Handling
        ChargeTokenRequest failReq = ChargeTokenRequest.builder()
                .paymentMethodToken("pm_card_fail_funds")
                .amount(new BigDecimal("49.99"))
                .currency("USD")
                .customerEmail("member@example.com")
                .build();
        PaymentResult failRes = stripe.chargeToken(failReq);
        assertTrue(!failRes.isSuccess(), "Simulated declined card handled gracefully");
        assertTrue(failRes.getErrorMessage().contains("declined"), "Error message captured");

        // M-Pesa STK Push
        CheckoutSessionRequest mpesaReq = CheckoutSessionRequest.builder()
                .customerPhone("0712345678")
                .amount(new BigDecimal("5000.00"))
                .currency("KES")
                .build();
        HostedCheckoutResponse mpesaRes = mpesa.createHostedCheckoutSession(mpesaReq);
        assertEquals("MPESA", mpesaRes.getGateway(), "M-Pesa gateway response");
        assertEquals("KES", mpesaRes.getCurrency(), "M-Pesa currency KES");
        assertTrue(mpesaRes.getInstructions().contains("254712345678"), "M-Pesa phone number normalized to E.164");
    }

    private static void testSubscriptionLifecycleFreezeAndUnfreeze() {
        System.out.println("\n[2] Subscription Lifecycle: Freeze and Unfreeze (Days Preserved)");

        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        MembershipPlanRepository planRepo = mock(MembershipPlanRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);
        InvoiceRepository invRepo = mock(InvoiceRepository.class);
        PaymentGatewayRegistry reg = mock(PaymentGatewayRegistry.class);
        DunningService dunning = mock(DunningService.class);
        AuditService audit = mock(AuditService.class);

        SubscriptionLifecycleService service = new SubscriptionLifecycleService(
                subRepo, planRepo, payRepo, invRepo, reg, dunning, audit, invoiceNumbers()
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
        PaymentGatewayRegistry reg = mock(PaymentGatewayRegistry.class);
        DunningService dunning = mock(DunningService.class);
        AuditService audit = mock(AuditService.class);

        SubscriptionLifecycleService service = new SubscriptionLifecycleService(
                subRepo, planRepo, payRepo, invRepo, reg, dunning, audit, invoiceNumbers()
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
        PaymentGatewayRegistry reg = mock(PaymentGatewayRegistry.class);
        DunningService dunning = mock(DunningService.class);
        AuditService audit = mock(AuditService.class);

        SubscriptionLifecycleService service = new SubscriptionLifecycleService(
                subRepo, planRepo, payRepo, invRepo, reg, dunning, audit, invoiceNumbers()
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
    }

    private static void testWebhookCryptographicSignatureVerification() {
        System.out.println("\n[5] Webhook Cryptographic HMAC-SHA256 Signature Verification");

        StripePaymentGateway stripe = new StripePaymentGateway();
        String secret = "whsec_test_secret_key_123456789";
        ReflectionTestUtils.setField(stripe, "secretKey", "sk_test_123");
        ReflectionTestUtils.setField(stripe, "webhookSecret", secret);

        String rawPayload = "{\"id\":\"evt_1001\",\"type\":\"payment_intent.succeeded\",\"data\":{\"object\":{\"id\":\"pi_123\"}}}";
        long timestamp = System.currentTimeMillis() / 1000L;

        // Calculate valid HMAC-SHA256
        String signedData = timestamp + "." + rawPayload;
        String validV1Sig = StripePaymentGateway.computeHmacSha256(signedData, secret);
        String validHeader = "t=" + timestamp + ",v1=" + validV1Sig;

        // 1. Valid Signature Test
        WebhookValidationResult validRes = stripe.validateWebhook(rawPayload, Map.of("stripe-signature", validHeader));
        assertTrue(validRes.isValid(), "Valid HMAC-SHA256 signature passes verification");
        assertEquals("evt_1001", validRes.getEventId(), "Event ID parsed correctly");
        assertEquals("payment_intent.succeeded", validRes.getEventType(), "Event type parsed correctly");

        // 2. Tampered Payload Attack Test
        String tamperedPayload = rawPayload + " ";
        WebhookValidationResult tamperedRes = stripe.validateWebhook(tamperedPayload, Map.of("stripe-signature", validHeader));
        assertTrue(!tamperedRes.isValid(), "Tampered payload rejected by HMAC signature verification");

        // 3. Replay Attack Test (> 300 seconds old)
        long oldTimestamp = timestamp - 400; // 400s in the past
        String oldSigned = oldTimestamp + "." + rawPayload;
        String oldSig = StripePaymentGateway.computeHmacSha256(oldSigned, secret);
        String replayHeader = "t=" + oldTimestamp + ",v1=" + oldSig;

        WebhookValidationResult replayRes = stripe.validateWebhook(rawPayload, Map.of("stripe-signature", replayHeader));
        assertTrue(!replayRes.isValid(), "Replay attack rejected due to timestamp drift > 300s");
        assertTrue(replayRes.getErrorMessage().contains("replay attack"), "Replay attack error recorded");
    }

    private static void testWebhookIdempotency() {
        System.out.println("\n[6] Webhook Idempotency Key Handling");

        PaymentGatewayRegistry reg = mock(PaymentGatewayRegistry.class);
        WebhookEventRepository whRepo = mock(WebhookEventRepository.class);
        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        MemberProfileRepository profRepo = mock(MemberProfileRepository.class);
        MembershipPlanRepository planRepo = mock(MembershipPlanRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);
        InvoiceRepository invRepo = mock(InvoiceRepository.class);
        DunningService dunning = mock(DunningService.class);
        AuditService audit = mock(AuditService.class);

        WebhookService webhookService = new WebhookService(
                reg, whRepo, subRepo, profRepo, planRepo, payRepo, invRepo, dunning, audit, invoiceNumbers(), mock(WebhookEventRecorder.class)
        );

        PaymentGateway mockGateway = mock(PaymentGateway.class);
        when(reg.getGateway("STRIPE")).thenReturn(mockGateway);
        when(mockGateway.supportsWebhooks()).thenReturn(true);

        String eventId = "evt_idemp_999";
        WebhookValidationResult valResult = WebhookValidationResult.builder()
                .valid(true)
                .eventId(eventId)
                .eventType("customer.subscription.deleted")
                .resourceId(eventId)
                .payload("{}")
                .build();
        when(mockGateway.validateWebhook(any(), any())).thenReturn(valResult);

        // Case A: First time processing
        when(whRepo.findByGatewayAndEventId("STRIPE", eventId)).thenReturn(Optional.empty());

        WebhookService.WebhookProcessResult firstResult = webhookService.processWebhook(
                "STRIPE", "{}", Map.of("stripe-signature", "dummy"), "idemp_key_1"
        );
        assertTrue(firstResult.isSuccess(), "First delivery processed successfully");
        assertTrue(!firstResult.isIdempotentDuplicate(), "Not a duplicate on first run");

        // Case B: Second time processing same eventId (Idempotent replay)
        WebhookEvent processedEvent = WebhookEvent.builder()
                .gateway("STRIPE")
                .eventId(eventId)
                .idempotencyKey("idemp_key_1")
                .status("PROCESSED")
                .build();
        when(whRepo.findByGatewayAndEventId("STRIPE", eventId)).thenReturn(Optional.of(processedEvent));

        WebhookService.WebhookProcessResult duplicateResult = webhookService.processWebhook(
                "STRIPE", "{}", Map.of("stripe-signature", "dummy"), "idemp_key_1"
        );
        assertTrue(duplicateResult.isSuccess(), "Idempotent duplicate returns success (200 OK)");
        assertTrue(duplicateResult.isIdempotentDuplicate(), "Flagged as idempotent duplicate");
        assertTrue(duplicateResult.getMessage().contains("Idempotent"), "Message confirms idempotent response");
    }

    private static void testDunningRetryAndExhaustionLifecycle() {
        System.out.println("\n[7] Automated Dunning Retry Lifecycle");

        DunningAttemptRepository dunningRepo = mock(DunningAttemptRepository.class);
        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        InvoiceRepository invRepo = mock(InvoiceRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);
        PaymentGatewayRegistry reg = mock(PaymentGatewayRegistry.class);
        EmailService email = mock(EmailService.class);
        AuditService audit = mock(AuditService.class);

        DunningService dunningService = new DunningService(
                dunningRepo, subRepo, invRepo, payRepo, reg, email, audit, invoiceNumbers()
        );

        User user = User.builder().id(UUID.randomUUID()).email("dunning@test.com").firstName("Dave").lastName("Miller").build();
        MemberProfile profile = MemberProfile.builder().id(UUID.randomUUID()).user(user).memberCode("M-105").build();
        MembershipPlan plan = MembershipPlan.builder().id(UUID.randomUUID()).name("Monthly Plan").price(new BigDecimal("49.99")).durationDays(30).build();

        MemberSubscription sub = MemberSubscription.builder()
                .id(UUID.randomUUID())
                .memberProfile(profile)
                .plan(plan)
                .status(SubscriptionStatus.ACTIVE)
                .autoRenew(true)
                .build();

        Invoice invoice = Invoice.builder()
                .id(UUID.randomUUID())
                .invoiceNumber("INV-105")
                .memberProfile(profile)
                .subscription(sub)
                .subtotal(new BigDecimal("49.99"))
                .totalAmount(new BigDecimal("49.99"))
                .status(InvoiceStatus.PAID)
                .build();

        when(dunningRepo.save(any(DunningAttempt.class))).thenAnswer(i -> i.getArgument(0));

        // 1. Initiate Dunning
        DunningAttempt attempt1 = dunningService.initiateDunning(sub, invoice, "Card expired");
        assertEquals(SubscriptionStatus.PAST_DUE, sub.getStatus(), "Subscription set to PAST_DUE on dunning start");
        assertEquals(InvoiceStatus.PAST_DUE, invoice.getStatus(), "Invoice set to PAST_DUE");
        assertEquals(1, attempt1.getAttemptNumber(), "Attempt #1 initialized");
        assertEquals(DunningStatus.SCHEDULED, attempt1.getStatus(), "Attempt status SCHEDULED");
        assertEquals(LocalDate.now().plusDays(2), attempt1.getNextRetryDate(), "Next retry backoff scheduled in 2 days");

        // 2. Simulate Failed Retry -> Escalates to Attempt #2 with exponential backoff (+4 days)
        PaymentGateway mockGateway = mock(PaymentGateway.class);
        when(reg.getGateway("STRIPE")).thenReturn(mockGateway);
        when(mockGateway.chargeToken(any())).thenReturn(PaymentResult.builder().success(false).errorMessage("Insufficient funds").build());
        when(dunningRepo.findById(attempt1.getId())).thenReturn(Optional.of(attempt1));

        DunningAttempt attempt2 = dunningService.manualRetry(attempt1.getId(), "admin@gym.com");
        assertEquals(2, attempt2.getAttemptNumber(), "Escalated to attempt #2");
        assertEquals(LocalDate.now().plusDays(4), attempt2.getNextRetryDate(), "Next retry backoff scheduled in 4 days");

        // 3. Simulate Max Attempts Exhaustion -> Transitions Subscription to EXPIRED
        attempt2.setAttemptNumber(3); // Last attempt
        DunningAttempt exhaustedAttempt = dunningService.manualRetry(attempt2.getId(), "admin@gym.com");
        assertEquals(DunningStatus.EXHAUSTED, exhaustedAttempt.getStatus(), "Status marked EXHAUSTED after max retries");
        assertEquals(SubscriptionStatus.EXPIRED, sub.getStatus(), "Subscription marked EXPIRED after dunning exhaustion");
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
