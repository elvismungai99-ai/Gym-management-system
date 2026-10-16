package com.gym.payment.mpesa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.dto.BillingDTOs.*;
import com.gym.entity.*;
import com.gym.exception.BusinessRuleException;
import com.gym.exception.WebhookVerificationException;
import com.gym.repository.*;
import com.gym.service.*;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/**
 * Phase 4 verification: M-Pesa (Daraja STK Push) + cash payments.
 */
public class MpesaPaymentVerificationRunner {

    private static final String SANDBOX = "https://sandbox.safaricom.co.ke";
    private static final String PASSKEY = "bfb279f9aa9bdbcf158e97dd71a467cd2e0c893059b10f78e6b72ada1ed2c919";
    private static final String TOKEN = "s3cr3t-callback-token-value-123456";

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  RUNNING PHASE 4 M-PESA & CASH PAYMENTS SUITE    ");
        System.out.println("==================================================");

        run("Phone numbers", MpesaPaymentVerificationRunner::testPhoneNormalization);
        run("Daraja client", MpesaPaymentVerificationRunner::testDarajaClient);
        run("STK initiation rules", MpesaPaymentVerificationRunner::testInitiationRules);
        run("Confirmation & exactly-once fulfilment", MpesaPaymentVerificationRunner::testConfirmationAndFulfilment);
        run("Callback security", MpesaPaymentVerificationRunner::testCallbackSecurity);
        run("Upgrades via M-Pesa", MpesaPaymentVerificationRunner::testUpgrades);
        run("Cash & M-Pesa code recording", MpesaPaymentVerificationRunner::testCounterPayments);

        System.out.println("==================================================");
        System.out.printf("  TEST RESULTS: %d PASSED, %d FAILED\n", passed, failed);
        System.out.println("==================================================");
        if (failed > 0) System.exit(1);
    }

    // ---------------------------------------------------------------------------------

    private static void testPhoneNormalization() {
        assertEquals("254712345678", PhoneNumbers.normalizeKenyan("0712345678"), "Phone: 07XX format normalised");
        assertEquals("254712345678", PhoneNumbers.normalizeKenyan("0712 345 678"), "Phone: spaces tolerated");
        assertEquals("254712345678", PhoneNumbers.normalizeKenyan("+254712345678"), "Phone: +254 format normalised");
        assertEquals("254112345678", PhoneNumbers.normalizeKenyan("0112345678"), "Phone: 01XX (new Safaricom range) accepted");
        assertEquals("254712345678", PhoneNumbers.normalizeKenyan("712345678"), "Phone: 9-digit local accepted");
        assertEquals(null, PhoneNumbers.normalizeKenyan("0612345678"), "Phone: non-mobile prefix rejected");
        assertEquals(null, PhoneNumbers.normalizeKenyan("07123"), "Phone: too short rejected");
        assertEquals(null, PhoneNumbers.normalizeKenyan("0712345678; DROP TABLE"), "Phone: junk rejected");
        assertEquals("2547****5678", PhoneNumbers.mask("254712345678"), "Phone: masked for screens/logs");
    }

    private static void testDarajaClient() throws Exception {
        MpesaProperties props = configuredProps();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        DarajaClient client = new DarajaClient(props, builder.build());
        AtomicReference<String> pushBody = new AtomicReference<>();

        String basic = Base64.getEncoder().encodeToString("ck_test:cs_test".getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(SANDBOX + "/oauth/v1/generate?grant_type=client_credentials"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Basic " + basic))
                .andRespond(withSuccess("{\"access_token\":\"tok123\",\"expires_in\":\"3599\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(SANDBOX + "/mpesa/stkpush/v1/processrequest"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer tok123"))
                .andExpect(req -> pushBody.set(((MockClientHttpRequest) req).getBodyAsString()))
                .andRespond(withSuccess("{\"MerchantRequestID\":\"m-1\",\"CheckoutRequestID\":\"ws_CO_1\",\"ResponseCode\":\"0\","
                        + "\"ResponseDescription\":\"Success. Request accepted for processing\",\"CustomerMessage\":\"Success. Request accepted for processing\"}",
                        MediaType.APPLICATION_JSON));
        // Token is cached: the query goes straight to the API
        server.expect(requestTo(SANDBOX + "/mpesa/stkpushquery/v1/query"))
                .andExpect(header("Authorization", "Bearer tok123"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"requestId\":\"r\",\"errorCode\":\"500.001.1001\",\"errorMessage\":\"The transaction is being processed\"}"));
        server.expect(requestTo(SANDBOX + "/mpesa/stkpushquery/v1/query"))
                .andRespond(withSuccess("{\"ResponseCode\":\"0\",\"ResultCode\":\"1032\",\"ResultDesc\":\"Request cancelled by user\"}", MediaType.APPLICATION_JSON));
        // Expired token mid-session -> one transparent re-login
        server.expect(requestTo(SANDBOX + "/mpesa/stkpushquery/v1/query"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON).body("{\"errorCode\":\"404.001.03\",\"errorMessage\":\"Invalid Access Token\"}"));
        server.expect(requestTo(SANDBOX + "/oauth/v1/generate?grant_type=client_credentials"))
                .andRespond(withSuccess("{\"access_token\":\"tok456\",\"expires_in\":\"3599\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(SANDBOX + "/mpesa/stkpushquery/v1/query"))
                .andExpect(header("Authorization", "Bearer tok456"))
                .andRespond(withSuccess("{\"ResponseCode\":\"0\",\"ResultCode\":\"0\",\"ResultDesc\":\"The service request is processed successfully.\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(SANDBOX + "/mpesa/stkpush/v1/processrequest"))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                        .body("{\"requestId\":\"r\",\"errorCode\":\"400.002.02\",\"errorMessage\":\"Bad Request - Invalid PhoneNumber\"}"));

        DarajaClient.StkPushResult push = client.stkPush("254712345678", 3000, "ApexGym Gym Membership", "Membership & more!!");
        assertEquals("ws_CO_1", push.checkoutRequestId(), "Daraja: STK push returns CheckoutRequestID");

        JsonNode body = new ObjectMapper().readTree(pushBody.get());
        String ts = body.path("Timestamp").asText();
        String expectedPassword = Base64.getEncoder().encodeToString(("174379" + PASSKEY + ts).getBytes(StandardCharsets.UTF_8));
        assertTrue(ts.matches("\\d{14}"), "Daraja: Timestamp is yyyyMMddHHmmss");
        assertEquals(expectedPassword, body.path("Password").asText(), "Daraja: Password = base64(shortcode + passkey + timestamp)");
        assertEquals(3000, body.path("Amount").asInt(), "Daraja: Amount sent as whole shillings");
        assertTrue(body.path("Amount").isIntegralNumber(), "Daraja: Amount is an integer, not 3000.00");
        assertEquals("254712345678", body.path("PartyA").asText(), "Daraja: PartyA is the payer's phone");
        assertEquals("174379", body.path("PartyB").asText(), "Daraja: PartyB defaults to the short code");
        assertEquals("CustomerPayBillOnline", body.path("TransactionType").asText(), "Daraja: Paybill transaction type");
        assertEquals(DarajaClient.NO_CALLBACK_URL, body.path("CallBackURL").asText(), "Daraja: no public URL -> non-resolvable callback (no data leak)");
        assertTrue(body.path("AccountReference").asText().length() <= 12, "Daraja: AccountReference truncated to 12 chars");
        assertTrue(body.path("TransactionDesc").asText().length() <= 13 && !body.path("TransactionDesc").asText().contains("&"),
                "Daraja: TransactionDesc truncated and sanitised");

        DarajaClient.StkQueryResult pending = client.stkQuery("ws_CO_1");
        assertTrue(pending.pending(), "Daraja: 'being processed' (HTTP 500 / 500.001.1001) treated as pending");
        DarajaClient.StkQueryResult cancelled = client.stkQuery("ws_CO_1");
        assertTrue(!cancelled.pending() && cancelled.resultCode() == 1032, "Daraja: completed query returns ResultCode");
        DarajaClient.StkQueryResult afterRelogin = client.stkQuery("ws_CO_1");
        assertTrue(afterRelogin.resultCode() != null && afterRelogin.resultCode() == 0, "Daraja: expired token refreshed and request retried once");

        MpesaException err = assertThrows(MpesaException.class, () -> client.stkPush("254712345678", 10, "ApexGym", "x"),
                "Daraja: rejected request raises MpesaException");
        assertTrue(err != null && err.getUserMessage().contains("phone number"), "Daraja: error translated to a friendly message");
        server.verify();
        assertTrue(true, "Daraja: OAuth token cached between calls (only re-requested after 401)");

        props.setCallbackUrl("https://gym.ngrok.app/api/v1/webhooks/mpesa");
        props.setCallbackToken(TOKEN);
        assertEquals("https://gym.ngrok.app/api/v1/webhooks/mpesa?token=" + TOKEN, client.callbackUrl(),
                "Daraja: callback secret appended to public callback URL");
    }

    // ---------------------------------------------------------------------------------

    private static void testInitiationRules() {
        Fixture f = new Fixture();

        f.props.setConsumerKey("");
        BusinessRuleException notConfigured = assertThrows(BusinessRuleException.class,
                () -> f.service.initiate(f.membership("0712345678"), "alice@gym.com"), "Initiate: refused when Daraja keys are missing");
        assertTrue(notConfigured != null && "MPESA_NOT_CONFIGURED".equals(notConfigured.getCode()), "Initiate: MPESA_NOT_CONFIGURED code");
        assertTrue(!f.service.paymentOptions().isMpesa() && f.service.paymentOptions().isCash(), "Options: cash only until M-Pesa is configured");
        f.props.setConsumerKey("ck_test");
        assertTrue(f.service.paymentOptions().isMpesa() && "KES".equals(f.service.paymentOptions().getCurrency()), "Options: M-Pesa offered once configured, KES currency");

        assertThrows(AccessDeniedException.class, () -> f.service.initiate(f.membership("0712345678"), "coach@gym.com"),
                "Initiate: trainers cannot take payments");
        assertThrows(IllegalArgumentException.class, () -> f.service.initiate(f.membership("0612345678"), "alice@gym.com"),
                "Initiate: invalid phone rejected before calling Daraja");

        InitiateMpesaPaymentRequest spoof = f.membership("0712345678");
        spoof.setMemberProfileId(f.bob.getId()); // Alice tries to pay "for" Bob's account
        MpesaPaymentStatusResponse own = f.service.initiate(spoof, "alice@gym.com");
        assertEquals(f.alice.getId(), own.getMemberProfileId(), "Initiate: members always pay for their own profile");
        assertEquals(MpesaPaymentStatus.PENDING, own.getStatus(), "Initiate: request recorded as PENDING");
        assertEquals(new BigDecimal("3000.00"), own.getAmount(), "Initiate: amount is the plan price");
        assertEquals("2547****5678", own.getPhone(), "Initiate: phone masked in response");
        verify(f.daraja).stkPush(eq("254712345678"), eq(3000L), anyString(), anyString());
        assertTrue(true, "Initiate: STK push sent with normalised phone and whole-shilling amount");

        when(f.requests.existsByMemberProfileIdAndStatusAndCreatedAtAfter(eq(f.alice.getId()), eq(MpesaPaymentStatus.PENDING), any())).thenReturn(true);
        BusinessRuleException dup = assertThrows(BusinessRuleException.class,
                () -> f.service.initiate(f.membership("0712345678"), "alice@gym.com"), "Initiate: second prompt within 90s refused (no double charge)");
        assertTrue(dup != null && "MPESA_PROMPT_PENDING".equals(dup.getCode()), "Initiate: MPESA_PROMPT_PENDING code");
        when(f.requests.existsByMemberProfileIdAndStatusAndCreatedAtAfter(any(), any(), any())).thenReturn(false);

        InitiateMpesaPaymentRequest forBob = f.membership("0722000111");
        forBob.setMemberProfileId(f.bob.getId());
        MpesaPaymentStatusResponse adminPrompt = f.service.initiate(forBob, "admin@gym.com");
        assertEquals(f.bob.getId(), adminPrompt.getMemberProfileId(), "Initiate: admin can prompt a member at the front desk");

        int before = f.store.size();
        when(f.daraja.stkPush(anyString(), anyLong(), anyString(), anyString()))
                .thenThrow(new MpesaException("Could not reach M-Pesa. Check the internet connection and try again.", "timeout", true));
        BusinessRuleException down = assertThrows(BusinessRuleException.class,
                () -> f.service.initiate(f.membership("0712345678"), "alice@gym.com"), "Initiate: Daraja outage surfaces a friendly error");
        assertTrue(down != null && down.getMessage().contains("internet"), "Initiate: user-facing message preserved");
        assertEquals(before, f.store.size(), "Initiate: nothing recorded when the prompt was not sent");

        MpesaPaymentRequest alicePending = f.store.values().stream().filter(r -> r.getMemberProfile() == f.alice).findFirst().orElseThrow();
        assertThrows(AccessDeniedException.class, () -> f.service.getStatus(alicePending.getId(), "bob@gym.com"),
                "Status: a member cannot view another member's payment");
    }

    private static void testConfirmationAndFulfilment() {
        Fixture f = new Fixture();
        MpesaPaymentStatusResponse started = f.service.initiate(f.membership("0712345678"), "alice@gym.com");
        MpesaPaymentRequest r = f.store.get(started.getId());
        r.setCreatedAt(LocalDateTime.now().minusSeconds(30));

        when(f.daraja.stkQuery("ws_CO_TEST")).thenReturn(new DarajaClient.StkQueryResult(true, null, "processing"));
        f.service.refresh(r.getId());
        assertEquals(MpesaPaymentStatus.PENDING, r.getStatus(), "Confirm: still pending while member has not answered");
        verify(f.billing, never()).activateMembership(any(), any(), any(), any(), any(), any(), any(), any());

        when(f.daraja.stkQuery("ws_CO_TEST")).thenReturn(new DarajaClient.StkQueryResult(false, 0, "The service request is processed successfully."));
        f.service.refresh(r.getId());
        assertEquals(MpesaPaymentStatus.SUCCESS, r.getStatus(), "Confirm: ResultCode 0 marks SUCCESS");
        verify(f.billing, times(1)).activateMembership(eq(f.alice), eq(f.plan), eq(new BigDecimal("3000.00")), eq(PaymentMethod.MPESA), eq("ws_CO_TEST"), any(), isNull(), anyString());
        assertTrue(true, "Confirm: membership activated with M-Pesa as payment method");

        f.service.refresh(r.getId());
        f.service.getStatus(r.getId(), "alice@gym.com");
        verify(f.billing, times(1)).activateMembership(any(), any(), any(), any(), any(), any(), any(), any());
        assertTrue(true, "Confirm: repeated polls never activate twice (exactly-once)");

        // Failure codes
        for (Object[] c : new Object[][]{{1032, MpesaPaymentStatus.CANCELLED, "cancelled"}, {1037, MpesaPaymentStatus.TIMEOUT, "No response"},
                {1, MpesaPaymentStatus.FAILED, "Insufficient"}, {2001, MpesaPaymentStatus.FAILED, "Wrong M-Pesa PIN"}}) {
            Fixture g = new Fixture();
            MpesaPaymentRequest req = g.store.get(g.service.initiate(g.membership("0712345678"), "alice@gym.com").getId());
            when(g.daraja.stkQuery(anyString())).thenReturn(new DarajaClient.StkQueryResult(false, (Integer) c[0], "raw"));
            g.service.refresh(req.getId());
            assertTrue(req.getStatus() == c[1] && req.getResultDesc().contains((String) c[2]),
                    "Confirm: ResultCode " + c[0] + " -> " + c[1] + " with friendly message");
            verify(g.billing, never()).activateMembership(any(), any(), any(), any(), any(), any(), any(), any());
        }

        // Daraja unreachable for 10+ minutes -> EXPIRED, not left hanging forever
        Fixture h = new Fixture();
        MpesaPaymentRequest stale = h.store.get(h.service.initiate(h.membership("0712345678"), "alice@gym.com").getId());
        stale.setCreatedAt(LocalDateTime.now().minusMinutes(11));
        when(h.daraja.stkQuery(anyString())).thenThrow(new MpesaException("x", "down", true));
        h.service.refresh(stale.getId());
        assertEquals(MpesaPaymentStatus.EXPIRED, stale.getStatus(), "Confirm: unconfirmed prompt expires after 10 minutes");

        // Daraja rate limit (HTTP 429): back off instead of hammering the API
        Fixture k = new Fixture();
        MpesaPaymentRequest limited = k.store.get(k.service.initiate(k.membership("0712345678"), "alice@gym.com").getId());
        limited.setCreatedAt(LocalDateTime.now().minusSeconds(30));
        when(k.daraja.stkQuery(anyString())).thenThrow(new MpesaException("busy", "Daraja HTTP 429", true, true));
        k.service.refresh(limited.getId());
        assertTrue(limited.getLastCheckedAt().isAfter(LocalDateTime.now().plusSeconds(20)), "Rate limit: next check pushed ~30s into the future");
        k.service.getStatus(limited.getId(), "alice@gym.com");
        k.service.getStatus(limited.getId(), "alice@gym.com");
        verify(k.daraja, times(1)).stkQuery(anyString());
        assertTrue(limited.getStatus() == MpesaPaymentStatus.PENDING, "Rate limit: UI polls during back-off don't call Daraja; request stays pending");
    }

    private static void testCallbackSecurity() {
        Fixture f = new Fixture();
        MpesaPaymentRequest r = f.store.get(f.service.initiate(f.membership("0712345678"), "alice@gym.com").getId());
        String success = callback("ws_CO_TEST", 0, "QKJ4ABC123", 3000);

        f.props.setCallbackToken("");
        assertThrows(WebhookVerificationException.class, () -> f.service.handleCallback(success, "anything", "1.2.3.4"),
                "Callback: rejected when no callback token is configured");
        f.props.setCallbackToken(TOKEN);
        assertThrows(WebhookVerificationException.class, () -> f.service.handleCallback(success, null, "1.2.3.4"),
                "Callback: rejected without token");
        assertThrows(WebhookVerificationException.class, () -> f.service.handleCallback(success, "guess", "1.2.3.4"),
                "Callback: rejected with wrong token");
        assertThrows(WebhookVerificationException.class, () -> f.service.handleCallback("{\"Body\":{}}", TOKEN, "1.2.3.4"),
                "Callback: rejected without CheckoutRequestID");

        f.service.handleCallback(callback("ws_CO_UNKNOWN", 0, "QKJ4ABC999", 3000), TOKEN, "1.2.3.4");
        verify(f.billing, never()).activateMembership(any(), any(), any(), any(), any(), any(), any(), any());
        assertTrue(true, "Callback: unknown CheckoutRequestID ignored (cannot mint payments)");

        // Forged "success" callback: Daraja says the prompt was actually cancelled
        when(f.daraja.stkQuery("ws_CO_TEST")).thenReturn(new DarajaClient.StkQueryResult(false, 1032, "Request cancelled by user"));
        f.service.handleCallback(success, TOKEN, "1.2.3.4");
        assertEquals(MpesaPaymentStatus.CANCELLED, r.getStatus(), "Callback: forged success overridden by Daraja's authoritative result");
        verify(f.billing, never()).activateMembership(any(), any(), any(), any(), any(), any(), any(), any());
        assertTrue(true, "Callback: no membership activated from a forged callback");

        // Genuine success: callback + Daraja confirmation, receipt captured
        Fixture g = new Fixture();
        g.props.setCallbackToken(TOKEN);
        MpesaPaymentRequest genuine = g.store.get(g.service.initiate(g.membership("0712345678"), "alice@gym.com").getId());
        when(g.daraja.stkQuery("ws_CO_TEST")).thenReturn(new DarajaClient.StkQueryResult(false, 0, "ok"));
        g.service.handleCallback(success, TOKEN, "1.2.3.4");
        assertTrue(genuine.getStatus() == MpesaPaymentStatus.SUCCESS && "QKJ4ABC123".equals(genuine.getMpesaReceipt()),
                "Callback: confirmed success stores the M-Pesa receipt");
        verify(g.billing).activateMembership(any(), any(), any(), eq(PaymentMethod.MPESA), eq("QKJ4ABC123"), any(), any(), anyString());
        assertTrue(true, "Callback: payment recorded against the M-Pesa receipt number");
        g.service.handleCallback(success, TOKEN, "1.2.3.4");
        verify(g.billing, times(1)).activateMembership(any(), any(), any(), any(), any(), any(), any(), any());
        assertTrue(true, "Callback: Safaricom retries are idempotent");

        // Underpayment
        Fixture h = new Fixture();
        h.props.setCallbackToken(TOKEN);
        MpesaPaymentRequest under = h.store.get(h.service.initiate(h.membership("0712345678"), "alice@gym.com").getId());
        h.service.handleCallback(callback("ws_CO_TEST", 0, "QKJ4ABC124", 10), TOKEN, "1.2.3.4");
        assertEquals(MpesaPaymentStatus.FAILED, under.getStatus(), "Callback: amount lower than due is refused");
        verify(h.billing, never()).activateMembership(any(), any(), any(), any(), any(), any(), any(), any());

        // IP allowlist
        Fixture k = new Fixture();
        k.props.setCallbackToken(TOKEN);
        k.props.setAllowedIps("196.201.214.200,196.201.214.206");
        assertThrows(WebhookVerificationException.class, () -> k.service.handleCallback(success, TOKEN, "6.6.6.6"),
                "Callback: IP allowlist blocks non-Safaricom sources");
    }

    private static void testUpgrades() {
        Fixture f = new Fixture();
        MemberSubscription aliceSub = MemberSubscription.builder().id(UUID.randomUUID()).memberProfile(f.alice).plan(f.plan)
                .startDate(LocalDate.now().minusDays(5)).endDate(LocalDate.now().plusDays(25)).status(SubscriptionStatus.ACTIVE).build();
        MemberSubscription bobSub = MemberSubscription.builder().id(UUID.randomUUID()).memberProfile(f.bob).plan(f.plan)
                .startDate(LocalDate.now().minusDays(5)).endDate(LocalDate.now().plusDays(25)).status(SubscriptionStatus.ACTIVE).build();
        when(f.subscriptions.findById(aliceSub.getId())).thenReturn(Optional.of(aliceSub));
        when(f.subscriptions.findById(bobSub.getId())).thenReturn(Optional.of(bobSub));

        InitiateMpesaPaymentRequest steal = upgrade(bobSub.getId(), f.plan.getId());
        assertThrows(AccessDeniedException.class, () -> f.service.initiate(steal, "alice@gym.com"),
                "Upgrade: member cannot upgrade (and pay for) another member's subscription");

        when(f.lifecycle.previewProration(aliceSub.getId(), f.plan.getId()))
                .thenReturn(ProrationPreviewResponse.builder().netChargeToday(new BigDecimal("1834.00")).build());
        MpesaPaymentStatusResponse prompt = f.service.initiate(upgrade(aliceSub.getId(), f.plan.getId()), "alice@gym.com");
        assertEquals(new BigDecimal("1834.00"), prompt.getAmount(), "Upgrade: prompt is for the prorated difference");
        verify(f.daraja).stkPush(anyString(), eq(1834L), anyString(), eq("Plan upgrade"));

        MpesaPaymentRequest r = f.store.get(prompt.getId());
        when(f.daraja.stkQuery(anyString())).thenReturn(new DarajaClient.StkQueryResult(false, 0, "ok"));
        f.service.refresh(r.getId());
        verify(f.lifecycle).applyUpgrade(eq(aliceSub), eq(f.plan), eq(new BigDecimal("1834.00")), eq(PaymentMethod.MPESA), anyString(), any());
        assertTrue(r.getStatus() == MpesaPaymentStatus.SUCCESS, "Upgrade: applied only after Daraja confirms payment");

        Fixture g = new Fixture();
        MemberSubscription sub2 = MemberSubscription.builder().id(UUID.randomUUID()).memberProfile(g.alice).plan(g.plan)
                .startDate(LocalDate.now()).endDate(LocalDate.now().plusDays(30)).status(SubscriptionStatus.ACTIVE).build();
        when(g.subscriptions.findById(sub2.getId())).thenReturn(Optional.of(sub2));
        when(g.lifecycle.previewProration(sub2.getId(), g.plan.getId()))
                .thenReturn(ProrationPreviewResponse.builder().netChargeToday(BigDecimal.ZERO).build());
        MpesaPaymentStatusResponse free = g.service.initiate(upgrade(sub2.getId(), g.plan.getId()), "alice@gym.com");
        assertTrue(free.getStatus() == MpesaPaymentStatus.SUCCESS && free.getId() == null, "Upgrade: nothing to pay -> applied without a prompt");
        verify(g.daraja, never()).stkPush(anyString(), anyLong(), anyString(), anyString());
    }

    private static void testCounterPayments() {
        MembershipPlanRepository planRepo = mock(MembershipPlanRepository.class);
        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        PaymentRepository payRepo = mock(PaymentRepository.class);
        MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        InvoiceRepository invRepo = mock(InvoiceRepository.class);
        InvoiceNumberGenerator numbers = mock(InvoiceNumberGenerator.class);
        when(numbers.next()).thenReturn("INV-2026-001000");
        BillingService billing = new BillingService(planRepo, subRepo, payRepo, profileRepo, userRepo, invRepo,
                mock(PdfInvoiceGenerator.class), mock(AuditService.class), mock(SubscriptionLifecycleService.class), numbers);

        MemberProfile alice = profile("alice@gym.com", Role.ROLE_MEMBER);
        MembershipPlan plan = plan();
        when(profileRepo.findById(alice.getId())).thenReturn(Optional.of(alice));
        when(planRepo.findById(plan.getId())).thenReturn(Optional.of(plan));
        when(subRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(payRepo.save(any())).thenAnswer(inv -> { Payment p = inv.getArgument(0); p.setId(UUID.randomUUID()); return p; });

        RecordPaymentRequest card = RecordPaymentRequest.builder().memberProfileId(alice.getId()).planId(plan.getId())
                .paymentMethod(PaymentMethod.CARD).build();
        assertThrows(IllegalArgumentException.class, () -> billing.recordPayment(card, null), "Counter: card payments no longer accepted");

        RecordPaymentRequest noCode = RecordPaymentRequest.builder().memberProfileId(alice.getId()).planId(plan.getId())
                .paymentMethod(PaymentMethod.MPESA).build();
        assertThrows(IllegalArgumentException.class, () -> billing.recordPayment(noCode, null), "Counter: M-Pesa needs the receipt code");

        RecordPaymentRequest badCode = RecordPaymentRequest.builder().memberProfileId(alice.getId()).planId(plan.getId())
                .paymentMethod(PaymentMethod.MPESA).mpesaReceipt("12345").build();
        assertThrows(IllegalArgumentException.class, () -> billing.recordPayment(badCode, null), "Counter: malformed M-Pesa code rejected");

        when(payRepo.existsByPaymentMethodAndTransactionIdIgnoreCase(PaymentMethod.MPESA, "QKJ4ABC123")).thenReturn(true);
        RecordPaymentRequest reused = RecordPaymentRequest.builder().memberProfileId(alice.getId()).planId(plan.getId())
                .paymentMethod(PaymentMethod.MPESA).mpesaReceipt("qkj4abc123").build();
        BusinessRuleException dup = assertThrows(BusinessRuleException.class, () -> billing.recordPayment(reused, null),
                "Counter: an M-Pesa code can only be used once");
        assertTrue(dup != null && "DUPLICATE_MPESA_RECEIPT".equals(dup.getCode()), "Counter: DUPLICATE_MPESA_RECEIPT code");

        RecordPaymentRequest fresh = RecordPaymentRequest.builder().memberProfileId(alice.getId()).planId(plan.getId())
                .paymentMethod(PaymentMethod.MPESA).mpesaReceipt(" qkj4xyz789 ").build();
        PaymentResponse mpesaRes = billing.recordPayment(fresh, null);
        assertTrue("QKJ4XYZ789".equals(mpesaRes.getTransactionId()) && mpesaRes.getPaymentMethod() == PaymentMethod.MPESA
                && "KES".equals(mpesaRes.getCurrency()), "Counter: M-Pesa code stored upper-case, in KES");

        RecordPaymentRequest cash = RecordPaymentRequest.builder().memberProfileId(alice.getId()).planId(plan.getId())
                .paymentMethod(PaymentMethod.CASH).build();
        PaymentResponse cashRes = billing.recordPayment(cash, null);
        assertTrue(cashRes.getPaymentMethod() == PaymentMethod.CASH && new BigDecimal("3000.00").equals(cashRes.getAmount()),
                "Counter: cash defaults to the plan price");

        CreatePlanRequest cents = CreatePlanRequest.builder().name("Odd").durationDays(30).price(new BigDecimal("2999.50")).build();
        assertThrows(IllegalArgumentException.class, () -> billing.createPlan(cents), "Plans: prices must be whole shillings");
    }

    // ---------------------------------------------------------------------------------
    // Fixture
    // ---------------------------------------------------------------------------------

    private static final class Fixture {
        final MpesaProperties props = configuredProps();
        final DarajaClient daraja = mock(DarajaClient.class);
        final MpesaPaymentRequestRepository requests = mock(MpesaPaymentRequestRepository.class);
        final MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        final MembershipPlanRepository plans = mock(MembershipPlanRepository.class);
        final MemberSubscriptionRepository subscriptions = mock(MemberSubscriptionRepository.class);
        final UserRepository users = mock(UserRepository.class);
        final WebhookEventRepository webhookEvents = mock(WebhookEventRepository.class);
        final BillingService billing = mock(BillingService.class);
        final SubscriptionLifecycleService lifecycle = mock(SubscriptionLifecycleService.class);
        final Map<UUID, MpesaPaymentRequest> store = new LinkedHashMap<>();
        final Map<String, WebhookEvent> events = new HashMap<>();
        final MembershipPlan plan = plan();
        final MemberProfile alice = profile("alice@gym.com", Role.ROLE_MEMBER);
        final MemberProfile bob = profile("bob@gym.com", Role.ROLE_MEMBER);
        final MpesaPaymentService service = new MpesaPaymentService(props, daraja, requests, profiles, plans, subscriptions,
                users, webhookEvents, billing, lifecycle, mock(AuditService.class));

        Fixture() {
            User admin = User.builder().id(UUID.randomUUID()).email("admin@gym.com").role(Role.ROLE_ADMIN).firstName("Ada").lastName("Admin").build();
            User coach = User.builder().id(UUID.randomUUID()).email("coach@gym.com").role(Role.ROLE_TRAINER).firstName("Cy").lastName("Coach").build();
            for (User u : List.of(alice.getUser(), bob.getUser(), admin, coach)) {
                when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
            }
            when(profiles.findByUserId(alice.getUser().getId())).thenReturn(Optional.of(alice));
            when(profiles.findByUserId(bob.getUser().getId())).thenReturn(Optional.of(bob));
            when(profiles.findById(alice.getId())).thenReturn(Optional.of(alice));
            when(profiles.findById(bob.getId())).thenReturn(Optional.of(bob));
            when(plans.findById(plan.getId())).thenReturn(Optional.of(plan));

            when(daraja.stkPush(anyString(), anyLong(), anyString(), anyString()))
                    .thenReturn(new DarajaClient.StkPushResult("m-1", "ws_CO_TEST", "Success. Request accepted for processing"));
            when(requests.save(any())).thenAnswer(inv -> {
                MpesaPaymentRequest r = inv.getArgument(0);
                if (r.getId() == null) {
                    r.setId(UUID.randomUUID());
                    r.setCreatedAt(LocalDateTime.now());
                }
                store.put(r.getId(), r);
                return r;
            });
            when(requests.findById(any())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.<UUID>getArgument(0))));
            when(requests.findByIdForUpdate(any())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.<UUID>getArgument(0))));
            when(requests.findByCheckoutRequestId(anyString())).thenAnswer(inv -> store.values().stream()
                    .filter(r -> r.getCheckoutRequestId().equals(inv.getArgument(0))).findFirst());
            when(webhookEvents.findByGatewayAndEventId(anyString(), anyString()))
                    .thenAnswer(inv -> Optional.ofNullable(events.get(inv.<String>getArgument(1))));
            when(webhookEvents.save(any())).thenAnswer(inv -> {
                WebhookEvent e = inv.getArgument(0);
                events.put(e.getEventId(), e);
                return e;
            });
        }

        InitiateMpesaPaymentRequest membership(String phone) {
            return InitiateMpesaPaymentRequest.builder().purpose(MpesaPaymentPurpose.MEMBERSHIP).planId(plan.getId()).phone(phone).build();
        }
    }

    private static InitiateMpesaPaymentRequest upgrade(UUID subscriptionId, UUID planId) {
        return InitiateMpesaPaymentRequest.builder().purpose(MpesaPaymentPurpose.UPGRADE)
                .subscriptionId(subscriptionId).planId(planId).phone("0712345678").build();
    }

    private static MpesaProperties configuredProps() {
        MpesaProperties p = new MpesaProperties();
        p.setEnvironment("sandbox");
        p.setConsumerKey("ck_test");
        p.setConsumerSecret("cs_test");
        p.setShortCode("174379");
        p.setPasskey(PASSKEY);
        return p;
    }

    private static MembershipPlan plan() {
        return MembershipPlan.builder().id(UUID.randomUUID()).name("Monthly Standard").price(new BigDecimal("3000.00"))
                .durationDays(30).isActive(true).build();
    }

    private static MemberProfile profile(String email, Role role) {
        User u = User.builder().id(UUID.randomUUID()).email(email).role(role)
                .firstName(email.substring(0, email.indexOf('@'))).lastName("Member").build();
        return MemberProfile.builder().id(UUID.randomUUID()).user(u).memberCode("GYM-" + u.getFirstName().toUpperCase()).build();
    }

    private static String callback(String checkoutId, int resultCode, String receipt, int amount) {
        return "{\"Body\":{\"stkCallback\":{\"MerchantRequestID\":\"m-1\",\"CheckoutRequestID\":\"" + checkoutId + "\","
                + "\"ResultCode\":" + resultCode + ",\"ResultDesc\":\"The service request is processed successfully.\","
                + "\"CallbackMetadata\":{\"Item\":[{\"Name\":\"Amount\",\"Value\":" + amount + "},"
                + "{\"Name\":\"MpesaReceiptNumber\",\"Value\":\"" + receipt + "\"},"
                + "{\"Name\":\"TransactionDate\",\"Value\":20261017101530},{\"Name\":\"PhoneNumber\",\"Value\":254712345678}]}}}}";
    }

    // ---------------------------------------------------------------------------------

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void run(String name, ThrowingRunnable test) {
        try {
            test.run();
        } catch (Throwable t) {
            System.err.println(" [FAIL] " + name + " crashed: " + t);
            t.printStackTrace();
            failed++;
        }
    }

    private static <T extends Throwable> T assertThrows(Class<T> type, ThrowingRunnable action, String name) {
        try {
            action.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) {
                assertTrue(true, name);
                return type.cast(t);
            }
            System.err.println(" [FAIL] " + name + " (threw " + t.getClass().getSimpleName() + ": " + t.getMessage() + ")");
            failed++;
            return null;
        }
        System.err.println(" [FAIL] " + name + " (nothing thrown)");
        failed++;
        return null;
    }

    private static void assertEquals(Object expected, Object actual, String name) {
        assertTrue(Objects.equals(expected, actual), name + (Objects.equals(expected, actual) ? "" : " (expected " + expected + ", got " + actual + ")"));
    }

    private static void assertTrue(boolean condition, String name) {
        if (condition) {
            System.out.println(" [PASS] " + name);
            passed++;
        } else {
            System.err.println(" [FAIL] " + name);
            failed++;
        }
    }
}
