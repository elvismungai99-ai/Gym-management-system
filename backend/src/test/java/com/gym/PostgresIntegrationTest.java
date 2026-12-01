package com.gym;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.controller.AuthController;
import com.gym.dto.AuthDTOs.*;
import com.gym.dto.BillingDTOs.*;
import com.gym.dto.CheckInDTOs.CheckInRequest;
import com.gym.dto.WorkoutDTOs.*;
import com.gym.entity.*;
import com.gym.payment.mpesa.DarajaClient;
import com.gym.repository.MpesaPaymentRequestRepository;
import com.gym.service.InvoiceNumberGenerator;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end integration test suite running against a real PostgreSQL instance
 * with the {@code postgres} profile, Flyway V1–V6 migrations, and production security rules.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.jwt.secret=a-very-long-production-grade-jwt-secret-key-for-postgres-integration-tests-0123456789",
                "app.cors.allowed-origins=https://gym.example.com",
                "app.auth.refresh-cookie.secure=true",
                "app.rate-limiting.enabled=false",
                "gym.payment.mpesa.environment=sandbox",
                "gym.payment.mpesa.consumer-key=ck_pg_test",
                "gym.payment.mpesa.consumer-secret=cs_pg_test",
                "gym.payment.mpesa.short-code=174379",
                "gym.payment.mpesa.passkey=bfb279f9aa9bdbcf158e97dd71a467cd2e0c893059b10f78e6b72ada1ed2c919",
                "gym.payment.mpesa.callback-url=https://gym.example.com/api/v1/webhooks/mpesa",
                "gym.payment.mpesa.callback-token=pg-test-callback-secret-token-0123456789"
        }
)
@AutoConfigureMockMvc
@ActiveProfiles("postgres")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("Real-PostgreSQL End-to-End Integration Tests")
class PostgresIntegrationTest {

    private static final String CALLBACK_TOKEN = "pg-test-callback-secret-token-0123456789";

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        PostgresTestSupport.registerProperties(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private InvoiceNumberGenerator invoiceNumberGenerator;

    @Autowired
    private MpesaPaymentRequestRepository mpesaRequestRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockBean
    private DarajaClient darajaClient;

    private String superAdminToken;
    private String frontDeskToken;
    private String trainerToken;
    private String wanjikuToken;
    private String kamauToken;

    private UUID wanjikuProfileId;
    private UUID kamauProfileId;
    private UUID monthlyPlanId;
    private UUID quarterlyPlanId;
    private UUID wanjikuSubscriptionId;
    private UUID wanjikuInvoiceId;

    @Test
    @Order(1)
    @DisplayName("PostgreSQL engine, Flyway V1-V6 migrations, invoice_number_seq, and zero hardcoded catalog data")
    void flywayMigrationsAndPostgreSqlCatalogVerified() throws Exception {
        String pgVersion = jdbcTemplate.queryForObject("SELECT version()", String.class);
        assertNotNull(pgVersion);
        assertTrue(pgVersion.toLowerCase().contains("postgresql"), "Connected database must be PostgreSQL: " + pgVersion);

        Integer migrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE", Integer.class);
        assertEquals(9, migrationCount, "All 9 Flyway migrations (V1..V9) must succeed on PostgreSQL");

        // Verify PostgreSQL native sequence via InvoiceNumberGenerator
        String inv1 = invoiceNumberGenerator.next();
        String inv2 = invoiceNumberGenerator.next();
        assertTrue(inv1.matches("INV-\\d{4}-\\d{6}"), "Invoice number format matches INV-YYYY-NNNNNN: " + inv1);
        assertTrue(inv2.compareTo(inv1) > 0, "PostgreSQL invoice_number_seq is strictly monotonic");

        // Verify no hardcoded plans are seeded on a fresh database
        MvcResult plansRes = mockMvc.perform(get("/api/v1/billing/plans"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode plans = objectMapper.readTree(plansRes.getResponse().getContentAsString());
        assertEquals(0, plans.size(), "Fresh database has zero hardcoded membership plans");
    }

    @Test
    @Order(2)
    @DisplayName("System bootstrap, HttpOnly refresh cookie rotation, and replay family revocation on PostgreSQL")
    void bootstrapLoginRefreshRotationAndReplayRevocationFlow() throws Exception {
        // 1. Fresh DB is unbootstrapped
        mockMvc.perform(get("/api/v1/auth/bootstrap-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bootstrapped").value(false));

        // 2. Public registration blocked before bootstrap
        RegisterRequest preBootReg = RegisterRequest.builder()
                .email("early@apexgym.co.ke")
                .password("Password123")
                .firstName("Early")
                .lastName("Member")
                .build();
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(preBootReg)))
                .andExpect(status().isConflict());

        // 3. Bootstrap Super Admin
        BootstrapRequest bootReq = BootstrapRequest.builder()
                .email("owner@apexgym.co.ke")
                .password("OwnerPass123")
                .firstName("Grace")
                .lastName("Mungai")
                .phone("0711000001")
                .build();
        mockMvc.perform(post("/api/v1/auth/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bootReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ROLE_SUPER_ADMIN"))
                .andExpect(jsonPath("$.emailVerified").value(true));

        // 4. Second bootstrap attempt is rejected
        mockMvc.perform(post("/api/v1/auth/bootstrap")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bootReq)))
                .andExpect(status().isConflict());

        // 5. Login issues access token + HttpOnly; Secure; SameSite=Strict refresh cookie
        LoginRequest loginReq = new LoginRequest("owner@apexgym.co.ke", "OwnerPass123");
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isEmpty())
                .andReturn();

        String setCookieHeader = loginRes.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookieHeader, "Set-Cookie header must be present");
        assertTrue(setCookieHeader.contains("HttpOnly"), "Refresh cookie must be HttpOnly");
        assertTrue(setCookieHeader.contains("Secure"), "Refresh cookie must be Secure");
        assertTrue(setCookieHeader.contains("SameSite=Strict"), "Refresh cookie must be SameSite=Strict");

        Cookie firstRefreshCookie = loginRes.getResponse().getCookie(AuthController.REFRESH_COOKIE);
        assertNotNull(firstRefreshCookie, "gym_refresh_token cookie issued");

        // 6. Refresh without X-Requested-With CSRF guard header is rejected (401)
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(firstRefreshCookie))
                .andExpect(status().isUnauthorized());

        // 7. Rotate refresh token using cookie + X-Requested-With header
        MvcResult rotateRes = mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(firstRefreshCookie)
                        .header(AuthController.CSRF_GUARD_HEADER, "XMLHttpRequest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        Cookie secondRefreshCookie = rotateRes.getResponse().getCookie(AuthController.REFRESH_COOKIE);
        assertNotNull(secondRefreshCookie);
        assertNotEquals(firstRefreshCookie.getValue(), secondRefreshCookie.getValue(), "Refresh token rotated");

        // 8. Simulate stolen token replay outside the 10s grace window in PostgreSQL
        jdbcTemplate.update("UPDATE refresh_tokens SET revoked_at = ? WHERE revoked_at IS NOT NULL",
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(5)));

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(firstRefreshCookie)
                        .header(AuthController.CSRF_GUARD_HEADER, "XMLHttpRequest"))
                .andExpect(status().isUnauthorized());

        // Entire token family must now be revoked in PostgreSQL, and audit log written
        Integer activeTokens = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE revoked_at IS NULL", Integer.class);
        assertEquals(0, activeTokens, "All refresh tokens in family revoked on reuse detection");

        Integer reuseAudits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = 'REFRESH_TOKEN_REUSE_DETECTED'", Integer.class);
        assertEquals(1, reuseAudits, "REFRESH_TOKEN_REUSE_DETECTED recorded in PostgreSQL audit_logs");

        // 9. Re-login as Super Admin
        MvcResult freshLogin = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();
        superAdminToken = objectMapper.readTree(freshLogin.getResponse().getContentAsString()).path("token").asText();

        // 10. Super Admin creates membership plans dynamically via API (no hardcoded seed data)
        CreatePlanRequest monthlyPlanReq = CreatePlanRequest.builder()
                .name("Monthly Standard")
                .description("Full gym floor access, locker rooms, and basic cardio & weight zones.")
                .durationDays(30)
                .price(new BigDecimal("3000"))
                .isPopular(false)
                .build();
        MvcResult monthlyPlanRes = mockMvc.perform(post("/api/v1/billing/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(monthlyPlanReq)))
                .andExpect(status().isOk())
                .andReturn();
        monthlyPlanId = UUID.fromString(objectMapper.readTree(monthlyPlanRes.getResponse().getContentAsString()).path("id").asText());

        CreatePlanRequest quarterlyPlanReq = CreatePlanRequest.builder()
                .name("Quarterly Pro")
                .description("3 months full access + 2 complimentary trainer consultations and body metrics scan.")
                .durationDays(90)
                .price(new BigDecimal("8000"))
                .isPopular(true)
                .build();
        MvcResult quarterlyPlanRes = mockMvc.perform(post("/api/v1/billing/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(quarterlyPlanReq)))
                .andExpect(status().isOk())
                .andReturn();
        quarterlyPlanId = UUID.fromString(objectMapper.readTree(quarterlyPlanRes.getResponse().getContentAsString()).path("id").asText());
    }

    @Test
    @Order(3)
    @DisplayName("Member self-registration, M-Pesa receipt counter payment, duplicate receipt rejection, and PDF invoice IDOR check")
    void memberRegistrationCashAndMpesaCounterPaymentsAndInvoicePdf() throws Exception {
        // Hierarchical role registration & authorization verification:
        // 1. Front Office Admin self-registers -> PENDING_APPROVAL (cannot login until Super Admin authorizes)
        RegisterRequest frontDeskReg = RegisterRequest.builder()
                .email("frontdesk@apexgym.co.ke")
                .password("AdminPass123")
                .firstName("Faith")
                .lastName("Mutua")
                .phone("0710111222")
                .role(Role.ROLE_ADMIN)
                .build();
        MvcResult frontDeskRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(frontDeskReg)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn();
        String frontDeskId = objectMapper.readTree(frontDeskRes.getResponse().getContentAsString()).path("id").asText();

        // Pending Admin cannot login before Super Admin authorization
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("frontdesk@apexgym.co.ke", "AdminPass123"))))
                .andExpect(status().isForbidden());

        // Super Admin authorizes Front Office Admin
        mockMvc.perform(post("/api/v1/staff/" + frontDeskId + "/authorize")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        frontDeskToken = loginAndGetAccessToken("frontdesk@apexgym.co.ke", "AdminPass123");

        // Front Office Admin CANNOT create or update membership plans (Super Admin only)
        mockMvc.perform(post("/api/v1/billing/plans")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CreatePlanRequest.builder()
                                .name("Unauthorized Plan")
                                .durationDays(30)
                                .price(new BigDecimal("2500"))
                                .build())))
                .andExpect(status().isForbidden());

        // 2. Trainer self-registers via normal registration -> PENDING_APPROVAL
        RegisterRequest selfTrainerReg = RegisterRequest.builder()
                .email("coach@apexgym.co.ke")
                .password("TrainerPass123")
                .firstName("David")
                .lastName("Kiprop")
                .phone("0710333444")
                .role(Role.ROLE_TRAINER)
                .build();
        MvcResult selfTrainerRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(selfTrainerReg)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ROLE_TRAINER"))
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andReturn();
        String selfTrainerId = objectMapper.readTree(selfTrainerRes.getResponse().getContentAsString()).path("id").asText();

        // Super Admin CANNOT authorize a Trainer (Super Admin can ONLY authorize Admin / Front Office)
        mockMvc.perform(post("/api/v1/staff/" + selfTrainerId + "/authorize")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isForbidden());

        // Front Office Admin authorizes the Trainer
        mockMvc.perform(post("/api/v1/staff/" + selfTrainerId + "/authorize")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        trainerToken = loginAndGetAccessToken("coach@apexgym.co.ke", "TrainerPass123");

        // Super Admin CANNOT clock in a Trainer (view-only oversight on attendance)
        mockMvc.perform(post("/api/v1/check-ins/trainers/" + selfTrainerId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"notes\":\"Attempted by Super Admin\"}"))
                .andExpect(status().isForbidden());

        // Front Office Admin ticks the Trainer in on today's attendance register
        mockMvc.perform(post("/api/v1/check-ins/trainers/" + selfTrainerId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"notes\":\"Morning shift clock-in\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedInToday").value(true))
                .andExpect(jsonPath("$.monthlyClockIns").value(1));

        // 3. Register Wanjiku as ROLE_MEMBER
        RegisterRequest wanjikuReg = RegisterRequest.builder()
                .email("wanjiku@apexgym.co.ke")
                .password("MemberPass123")
                .firstName("Wanjiku")
                .lastName("Njoroge")
                .phone("0712345678")
                .role(Role.ROLE_MEMBER)
                .build();
        MvcResult wanjikuRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wanjikuReg)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ROLE_MEMBER"))
                .andReturn();
        wanjikuProfileId = UUID.fromString(objectMapper.readTree(wanjikuRes.getResponse().getContentAsString())
                .path("memberProfileId").asText());

        // Register Kamau
        RegisterRequest kamauReg = RegisterRequest.builder()
                .email("kamau@apexgym.co.ke")
                .password("MemberPass123")
                .firstName("Kamau")
                .lastName("Mwangi")
                .phone("0722111222")
                .build();
        MvcResult kamauRes = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(kamauReg)))
                .andExpect(status().isOk())
                .andReturn();
        kamauProfileId = UUID.fromString(objectMapper.readTree(kamauRes.getResponse().getContentAsString())
                .path("memberProfileId").asText());

        // Login both members
        wanjikuToken = loginAndGetAccessToken("wanjiku@apexgym.co.ke", "MemberPass123");
        kamauToken = loginAndGetAccessToken("kamau@apexgym.co.ke", "MemberPass123");

        // Record M-Pesa counter receipt payment for Wanjiku
        RecordPaymentRequest mpesaCounter = RecordPaymentRequest.builder()
                .memberProfileId(wanjikuProfileId)
                .planId(monthlyPlanId)
                .paymentMethod(PaymentMethod.MPESA)
                .mpesaReceipt(" qkj4abc123 ")
                .notes("Paid via Paybill at reception")
                .build();
        mockMvc.perform(post("/api/v1/billing/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mpesaCounter)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentMethod").value("MPESA"))
                .andExpect(jsonPath("$.transactionId").value("QKJ4ABC123"))
                .andExpect(jsonPath("$.currency").value("KES"))
                .andExpect(jsonPath("$.amount").value(3000.00));

        // Reusing the same M-Pesa receipt (case-insensitive) for Kamau must be rejected with 409 DUPLICATE_MPESA_RECEIPT
        RecordPaymentRequest duplicateReceipt = RecordPaymentRequest.builder()
                .memberProfileId(kamauProfileId)
                .planId(monthlyPlanId)
                .paymentMethod(PaymentMethod.MPESA)
                .mpesaReceipt("qkj4abc123")
                .build();
        mockMvc.perform(post("/api/v1/billing/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateReceipt)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_MPESA_RECEIPT"));

        // Wanjiku fetches her subscriptions & invoices
        MvcResult mySubs = mockMvc.perform(get("/api/v1/billing/subscriptions/my")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wanjikuToken))
                .andExpect(status().isOk())
                .andReturn();
        wanjikuSubscriptionId = UUID.fromString(objectMapper.readTree(mySubs.getResponse().getContentAsString())
                .get(0).path("id").asText());

        MvcResult myInvoices = mockMvc.perform(get("/api/v1/billing/invoices/my")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wanjikuToken))
                .andExpect(status().isOk())
                .andReturn();
        wanjikuInvoiceId = UUID.fromString(objectMapper.readTree(myInvoices.getResponse().getContentAsString())
                .get(0).path("id").asText());

        // Wanjiku can download her own PDF invoice
        MvcResult pdfRes = mockMvc.perform(get("/api/v1/billing/invoices/" + wanjikuInvoiceId + "/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wanjikuToken))
                .andExpect(status().isOk())
                .andReturn();
        byte[] pdfBytes = pdfRes.getResponse().getContentAsByteArray();
        assertTrue(new String(pdfBytes, StandardCharsets.UTF_8).startsWith("%PDF-1.4"), "Valid PDF-1.4 invoice returned");

        // Kamau cannot download Wanjiku's PDF invoice (IDOR blocked -> 403)
        mockMvc.perform(get("/api/v1/billing/invoices/" + wanjikuInvoiceId + "/pdf")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + kamauToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(4)
    @DisplayName("Subscription freeze/unfreeze day extension and prorated upgrade on PostgreSQL")
    void subscriptionFreezeUnfreezeAndProratedCashUpgradeOnPostgres() throws Exception {
        // Kamau cannot freeze Wanjiku's subscription (IDOR blocked -> 403)
        FreezeSubscriptionRequest freezeReq = FreezeSubscriptionRequest.builder()
                .freezeStartDate(LocalDate.now())
                .expectedResumeDate(LocalDate.now().plusDays(7))
                .reason("Travel upcountry")
                .build();
        mockMvc.perform(post("/api/v1/billing/subscriptions/" + wanjikuSubscriptionId + "/freeze")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + kamauToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(freezeReq)))
                .andExpect(status().isForbidden());

        // Wanjiku freezes her own subscription
        MvcResult frozenRes = mockMvc.perform(post("/api/v1/billing/subscriptions/" + wanjikuSubscriptionId + "/freeze")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wanjikuToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(freezeReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"))
                .andReturn();
        LocalDate endBeforeUnfreeze = LocalDate.parse(
                objectMapper.readTree(frozenRes.getResponse().getContentAsString()).path("endDate").asText());

        // Simulate 4 days elapsed while frozen in PostgreSQL
        jdbcTemplate.update("UPDATE member_subscriptions SET freeze_start_date = ? WHERE id = ?",
                LocalDate.now().minusDays(4), wanjikuSubscriptionId);

        // Unfreeze extends end_date by 4 days
        MvcResult unfrozenRes = mockMvc.perform(post("/api/v1/billing/subscriptions/" + wanjikuSubscriptionId + "/unfreeze")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wanjikuToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        LocalDate endAfterUnfreeze = LocalDate.parse(
                objectMapper.readTree(unfrozenRes.getResponse().getContentAsString()).path("endDate").asText());
        assertEquals(endBeforeUnfreeze.plusDays(4), endAfterUnfreeze, "Unfreezing extends end_date by 4 frozen days");

        // Preview proration and upgrade Wanjiku to Quarterly Pro (KES 8,000) with cash at the desk
        mockMvc.perform(get("/api/v1/billing/subscriptions/" + wanjikuSubscriptionId + "/proration-preview")
                        .param("newPlanId", quarterlyPlanId.toString())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + wanjikuToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newPlanName").value("Quarterly Pro"));

        UpgradePlanRequest upgradeReq = new UpgradePlanRequest(quarterlyPlanId);
        mockMvc.perform(post("/api/v1/billing/subscriptions/" + wanjikuSubscriptionId + "/upgrade")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(upgradeReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.planName").value("Quarterly Pro"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        Integer creditLines = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM invoice_line_items WHERE is_prorated_credit = TRUE", Integer.class);
        assertEquals(1, creditLines, "Prorated credit line item saved in PostgreSQL invoice_line_items");
    }

    @Test
    @Order(5)
    @DisplayName("Front-desk check-in enforcement, 10-minute duplicate guard, and audited admin override on PostgreSQL")
    void frontDeskCheckInEnforcementDuplicateGuardAndAdminOverride() throws Exception {
        // 1. Trainer checks in Wanjiku (ACTIVE subscription) -> 200 OK
        CheckInRequest wanjikuCheckIn = new CheckInRequest(wanjikuProfileId, "Morning workout");
        mockMvc.perform(post("/api/v1/check-ins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + trainerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wanjikuCheckIn)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptionStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.accessOverride").value(false));

        // 2. Second scan for Wanjiku within 10 minutes -> 409 DUPLICATE_CHECK_IN
        mockMvc.perform(post("/api/v1/check-ins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + trainerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wanjikuCheckIn)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CHECK_IN"));

        // 3. Trainer checks in Kamau (no subscription) -> 409 CHECK_IN_DENIED (canOverride=false for trainer)
        CheckInRequest kamauCheckIn = new CheckInRequest(kamauProfileId, null);
        mockMvc.perform(post("/api/v1/check-ins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + trainerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(kamauCheckIn)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CHECK_IN_DENIED"))
                .andExpect(jsonPath("$.details.subscriptionStatus").value("NO_PLAN"))
                .andExpect(jsonPath("$.details.canOverride").value(false));

        // 4. Trainer cannot override check-in denial -> 403 Forbidden
        CheckInRequest trainerOverride = new CheckInRequest(kamauProfileId, null);
        trainerOverride.setOverride(true);
        trainerOverride.setOverrideReason("Guest trial");
        mockMvc.perform(post("/api/v1/check-ins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + trainerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(trainerOverride)))
                .andExpect(status().isForbidden());

        // 5. Super Admin CANNOT check in or override members (view-only oversight on attendance) -> 403 Forbidden
        CheckInRequest adminOverride = new CheckInRequest(kamauProfileId, "Front desk exception");
        adminOverride.setOverride(true);
        adminOverride.setOverrideReason("Day pass approved by manager");
        mockMvc.perform(post("/api/v1/check-ins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(adminOverride)))
                .andExpect(status().isForbidden());

        // 6. Front Office Admin overrides Kamau's refusal with a reason -> 200 OK + audit entry
        mockMvc.perform(post("/api/v1/check-ins")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(adminOverride)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessOverride").value(true))
                .andExpect(jsonPath("$.overrideReason").value("Day pass approved by manager"));

        // 7. Super Admin CAN view the attendance register to see all trainer & member activities -> 200 OK
        mockMvc.perform(get("/api/v1/check-ins/register")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.presentTrainers").value(1))
                .andExpect(jsonPath("$.presentMembers").value(2));

        Integer overrideAudits = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_logs WHERE action = 'CHECK_IN_OVERRIDE'", Integer.class);
        assertEquals(1, overrideAudits, "CHECK_IN_OVERRIDE written to PostgreSQL audit_logs");

        // 8. Workout routine RBAC: Super Admin and Front Office Admin CANNOT create exercises or workout routines -> 403 Forbidden
        ExerciseDto squatReq = ExerciseDto.builder()
                .name("Barbell Back Squat")
                .muscleGroup(MuscleGroup.LEGS)
                .equipment("Barbell")
                .build();
        mockMvc.perform(post("/api/v1/workouts/exercises")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(squatReq)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/workouts/exercises")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(squatReq)))
                .andExpect(status().isForbidden());

        // Trainer CAN create exercise and assign workout routine to Wanjiku -> 200 OK
        MvcResult exRes = mockMvc.perform(post("/api/v1/workouts/exercises")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + trainerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(squatReq)))
                .andExpect(status().isOk())
                .andReturn();
        UUID squatId = UUID.fromString(objectMapper.readTree(exRes.getResponse().getContentAsString()).path("id").asText());

        CreateRoutineRequest routineReq = CreateRoutineRequest.builder()
                .memberProfileId(wanjikuProfileId)
                .title("Lower Body Strength")
                .dayOfWeek("MONDAY")
                .notes("Focus on controlled tempo")
                .items(List.of(RoutineItemDto.builder()
                        .exerciseId(squatId)
                        .sets(4)
                        .targetReps(8)
                        .targetWeightKg(new BigDecimal("60"))
                        .restSeconds(90)
                        .build()))
                .build();

        mockMvc.perform(post("/api/v1/workouts/routines")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + superAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(routineReq)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/workouts/routines")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(routineReq)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/workouts/routines")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + trainerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(routineReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Lower Body Strength"))
                .andExpect(jsonPath("$.trainerName").value("David Kiprop"));
    }

    @Test
    @Order(6)
    @DisplayName("M-Pesa STK Push initiation, SELECT FOR UPDATE pessimistic lock, and idempotent callback activation on PostgreSQL")
    void mpesaStkPushPessimisticLockCallbackAndReconcilerOnPostgres() throws Exception {
        when(darajaClient.stkPush(eq("254722111222"), eq(3000L), anyString(), anyString()))
                .thenReturn(new DarajaClient.StkPushResult("m-pg-1", "ws_CO_PG_001", "Success. Request accepted for processing"));

        // 1. Kamau initiates STK Push from member portal
        InitiateMpesaPaymentRequest stkReq = InitiateMpesaPaymentRequest.builder()
                .purpose(MpesaPaymentPurpose.MEMBERSHIP)
                .planId(monthlyPlanId)
                .phone("0722 111 222")
                .build();
        MvcResult stkRes = mockMvc.perform(post("/api/v1/billing/mpesa/stk-push")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + kamauToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(stkReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amount").value(3000.00))
                .andExpect(jsonPath("$.phone").value("2547****1222"))
                .andReturn();
        UUID mpesaReqId = UUID.fromString(objectMapper.readTree(stkRes.getResponse().getContentAsString()).path("id").asText());

        // 2. Second prompt within 90s cooldown is rejected with 409 MPESA_PROMPT_PENDING
        mockMvc.perform(post("/api/v1/billing/mpesa/stk-push")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + kamauToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(stkReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MPESA_PROMPT_PENDING"));

        // 3. Verify PostgreSQL SELECT ... FOR UPDATE pessimistic lock executes cleanly inside a transaction
        Optional<MpesaPaymentRequest> locked = transactionTemplate.execute(status ->
                mpesaRequestRepository.findByIdForUpdate(mpesaReqId));
        assertTrue(locked.isPresent(), "findByIdForUpdate acquires row lock on PostgreSQL");
        assertEquals("ws_CO_PG_001", locked.get().getCheckoutRequestId());

        // 4. Forged callback with wrong token is rejected (400)
        String callbackPayload = "{\"Body\":{\"stkCallback\":{\"MerchantRequestID\":\"m-pg-1\","
                + "\"CheckoutRequestID\":\"ws_CO_PG_001\",\"ResultCode\":0,\"ResultDesc\":\"Processed\","
                + "\"CallbackMetadata\":{\"Item\":[{\"Name\":\"Amount\",\"Value\":3000},"
                + "{\"Name\":\"MpesaReceiptNumber\",\"Value\":\"QKJ9MPESA1\"},"
                + "{\"Name\":\"PhoneNumber\",\"Value\":254722111222}]}}}}";

        mockMvc.perform(post("/api/v1/webhooks/mpesa")
                        .param("token", "wrong-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(callbackPayload))
                .andExpect(status().isBadRequest());

        // 5. Authentic callback cross-checks Daraja stkQuery and activates Kamau's membership exactly once
        when(darajaClient.stkQuery("ws_CO_PG_001"))
                .thenReturn(new DarajaClient.StkQueryResult(false, 0, "The service request is processed successfully."));

        mockMvc.perform(post("/api/v1/webhooks/mpesa")
                        .param("token", CALLBACK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(callbackPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ResultCode").value(0));

        // Replay the same callback (Safaricom retry) -> idempotent
        mockMvc.perform(post("/api/v1/webhooks/mpesa")
                        .param("token", CALLBACK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(callbackPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ResultCode").value(0));

        // Verify Kamau's M-Pesa payment status is SUCCESS with receipt QKJ9MPESA1 and 1 active subscription
        mockMvc.perform(get("/api/v1/billing/mpesa/requests/" + mpesaReqId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + kamauToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.mpesaReceipt").value("QKJ9MPESA1"))
                .andExpect(jsonPath("$.invoiceNumber").isNotEmpty());

        List<UUID> kamauSubs = jdbcTemplate.queryForList(
                "SELECT id FROM member_subscriptions WHERE member_profile_id = ? AND status = 'ACTIVE'",
                UUID.class, kamauProfileId);
        assertEquals(1, kamauSubs.size(), "Exactly one active subscription created for Kamau after callback + retry");
    }

    @Test
    @Order(7)
    @DisplayName("V9 search-member, PT packages, dashboard analytics, waiver signing, and QR pass check-in/out on PostgreSQL")
    void v9SearchMemberPtPackagesAnalyticsWaiverAndQrPass() throws Exception {
        // 1. Member search (empty query & partial name query)
        mockMvc.perform(get("/api/v1/check-ins/search-member").param("query", "")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/v1/check-ins/search-member").param("query", "Wanj")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].waiverSigned").value(false));

        // 2. PT packages listing & dashboard analytics
        mockMvc.perform(get("/api/v1/pt/packages").param("page", "0").param("size", "20")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(get("/api/v1/dashboard/analytics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revenueTrend").isArray())
                .andExpect(jsonPath("$.peakHours").isArray());

        // 3. Waiver signing & QR pass generation + QR check-in + floor check-out
        mockMvc.perform(post("/api/v1/members/my/waiver")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + kamauToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"signedFullName\":\"Kamau Mwangi\",\"parqCleared\":true,\"acceptedTerms\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signed").value(true));

        MvcResult qrRes = mockMvc.perform(get("/api/v1/members/my/qr-pass")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + kamauToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.waiverSigned").value(true))
                .andReturn();
        String qrPayload = objectMapper.readTree(qrRes.getResponse().getContentAsString()).path("qrPayload").asText();

        // Backdate Kamau's @Order(5) override check-in so the 10-minute duplicate guard allows QR check-in
        jdbcTemplate.update("UPDATE check_ins SET check_in_time = ? WHERE member_profile_id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(15)), kamauProfileId);

        MvcResult qrCheckIn = mockMvc.perform(post("/api/v1/check-ins/qr")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("qrPayload", qrPayload))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptionStatus").value("ACTIVE"))
                .andReturn();
        String checkInId = objectMapper.readTree(qrCheckIn.getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(post("/api/v1/check-ins/" + checkInId + "/checkout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + frontDeskToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkOutTime").isNotEmpty());
    }

    private String loginAndGetAccessToken(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(email, password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("token").asText();
    }
}

