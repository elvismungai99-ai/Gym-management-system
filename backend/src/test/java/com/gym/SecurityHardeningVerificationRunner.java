package com.gym;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.gym.config.*;
import com.gym.dto.AuthDTOs.*;
import com.gym.dto.CheckInDTOs.CheckInRequest;
import com.gym.dto.CheckInDTOs.CheckInResponse;
import com.gym.entity.*;
import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.repository.*;
import com.gym.security.ResourceSecurityService;
import com.gym.service.*;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Phase 3 verification suite: penetration-style checks for every hardening fix
 * (privilege escalation, IDOR, payment bypass, webhook forgery, session theft,
 * enumeration, information disclosure, check-in access control).
 */
public class SecurityHardeningVerificationRunner {

    private static final String JWT_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    private static int passedTests = 0;
    private static int failedTests = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  RUNNING PHASE 3 SECURITY HARDENING TEST SUITE   ");
        System.out.println("==================================================");

        run("Privilege escalation via /auth/staff", SecurityHardeningVerificationRunner::testStaffCreationPrivilegeEscalationBlocked);
        run("Account enumeration", SecurityHardeningVerificationRunner::testAccountEnumerationResistance);
        run("Refresh token rotation & reuse detection", SecurityHardeningVerificationRunner::testRefreshTokenRotationAndReuseDetection);
        run("JWT issuer & token id", SecurityHardeningVerificationRunner::testJwtIssuerEnforcementAndTokenIds);
        run("Subscription & invoice IDOR", SecurityHardeningVerificationRunner::testSubscriptionAndInvoiceIdorPrevention);
        run("Check-in access control", SecurityHardeningVerificationRunner::testCheckInAccessEnforcementAndOverride);
        run("Client IP spoofing", SecurityHardeningVerificationRunner::testClientIpResolverIgnoresSpoofedHeaders);
        run("Startup secret validation", SecurityHardeningVerificationRunner::testProductionSecurityValidator);
        run("Information disclosure", SecurityHardeningVerificationRunner::testInformationDisclosurePrevention);
        run("Request size limit", SecurityHardeningVerificationRunner::testRequestSizeLimitFilter);

        System.out.println("==================================================");
        System.out.printf("  TEST RESULTS: %d PASSED, %d FAILED\n", passedTests, failedTests);
        System.out.println("==================================================");

        if (failedTests > 0) {
            System.exit(1);
        }
    }

    // ------------------------------------------------------------------------------
    // 1. Privilege escalation
    // ------------------------------------------------------------------------------

    private static void testStaffCreationPrivilegeEscalationBlocked() {
        Fixture f = new Fixture();
        User admin = user("admin@gym.com", Role.ROLE_ADMIN);
        User superAdmin = user("root@gym.com", Role.ROLE_SUPER_ADMIN);
        when(f.userRepo.findByEmail("admin@gym.com")).thenReturn(Optional.of(admin));
        when(f.userRepo.findByEmail("root@gym.com")).thenReturn(Optional.of(superAdmin));
        when(f.userRepo.existsByEmail(any())).thenReturn(false);
        when(f.userRepo.save(any())).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        assertThrows(AccessDeniedException.class,
                () -> f.authService.registerStaff(staffRequest("evil@gym.com", Role.ROLE_SUPER_ADMIN), "admin@gym.com"),
                "Escalation: ADMIN cannot create a SUPER_ADMIN via /auth/staff");
        assertThrows(AccessDeniedException.class,
                () -> f.authService.registerStaff(staffRequest("evil2@gym.com", Role.ROLE_SUPER_ADMIN), "root@gym.com"),
                "Escalation: even SUPER_ADMIN cannot mint another SUPER_ADMIN via /auth/staff");
        assertThrows(AccessDeniedException.class,
                () -> f.authService.registerStaff(staffRequest("admin2@gym.com", Role.ROLE_ADMIN), "admin@gym.com"),
                "Escalation: ADMIN cannot create another ADMIN");
        assertThrows(IllegalArgumentException.class,
                () -> f.authService.registerStaff(staffRequest("m@gym.com", Role.ROLE_MEMBER), "admin@gym.com"),
                "Escalation: staff endpoint refuses ROLE_MEMBER accounts");

        UserDto trainer = f.authService.registerStaff(staffRequest("coach@gym.com", Role.ROLE_TRAINER), "admin@gym.com");
        assertTrue(trainer.getRole() == Role.ROLE_TRAINER, "Escalation: ADMIN can still create TRAINER accounts");

        UserDto newAdmin = f.authService.registerStaff(staffRequest("ops@gym.com", Role.ROLE_ADMIN), "root@gym.com");
        assertTrue(newAdmin.getRole() == Role.ROLE_ADMIN, "Escalation: SUPER_ADMIN can create ADMIN accounts");
    }

    // ------------------------------------------------------------------------------
    // 2. Enumeration
    // ------------------------------------------------------------------------------

    private static void testAccountEnumerationResistance() {
        Fixture f = new Fixture();
        PasswordEncoder spyEncoder = f.encoder;
        when(f.userRepo.findByEmail("ghost@gym.com")).thenReturn(Optional.empty());

        assertThrows(BadCredentialsException.class,
                () -> f.authService.login(new LoginRequest("ghost@gym.com", "Whatever123")),
                "Enumeration: unknown email yields the same BadCredentials error");
        verify(spyEncoder, atLeastOnce()).matches(eq("Whatever123"), anyString());
        assertTrue(true, "Enumeration: unknown email still performs a BCrypt comparison (timing equalised)");

        boolean noError = true;
        try {
            f.authService.resendVerification("ghost@gym.com");
        } catch (Exception e) {
            noError = false;
        }
        assertTrue(noError, "Enumeration: resend-verification for unknown email returns silently");

        User verified = user("verified@gym.com", Role.ROLE_MEMBER);
        verified.setEmailVerified(true);
        when(f.userRepo.findByEmail("verified@gym.com")).thenReturn(Optional.of(verified));
        noError = true;
        try {
            f.authService.resendVerification("verified@gym.com");
        } catch (Exception e) {
            noError = false;
        }
        assertTrue(noError, "Enumeration: resend-verification for verified account returns silently");
        verify(f.emailService, never()).sendEmailVerification(anyString(), anyString());
        assertTrue(true, "Enumeration: no verification email sent for unknown/verified accounts");
    }

    // ------------------------------------------------------------------------------
    // 3. Refresh token rotation
    // ------------------------------------------------------------------------------

    private static void testRefreshTokenRotationAndReuseDetection() {
        JwtUtils jwtUtils = jwtUtils();
        RefreshTokenRepository repo = mock(RefreshTokenRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        AuditService audit = mock(AuditService.class);
        RefreshTokenService service = new RefreshTokenService(repo, userRepo, jwtUtils, audit, new ClientIpResolver(""));

        Map<String, RefreshToken> store = new HashMap<>();
        when(repo.save(any())).thenAnswer(inv -> {
            RefreshToken t = inv.getArgument(0);
            if (t.getId() == null) t.setId(UUID.randomUUID());
            store.put(t.getTokenHash(), t);
            return t;
        });
        when(repo.findByTokenHash(anyString())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.<String>getArgument(0))));

        User member = user("rotate@gym.com", Role.ROLE_MEMBER);
        UserPrincipal principal = UserPrincipal.create(member);

        RefreshTokenService.IssuedToken first = service.issue(member, principal, null);
        assertTrue(first.token() != null && jwtUtils.getTokenId(first.token()) != null, "Rotation: issued refresh token carries a registered jti");
        assertTrue(store.values().stream().noneMatch(t -> t.getTokenHash().equals(jwtUtils.getTokenId(first.token()))),
                "Rotation: only a hash of the token id is persisted (no raw token at rest)");

        RefreshToken consumed = service.consume(first.token());
        assertTrue(consumed.isRevoked() && RefreshTokenService.REASON_ROTATED.equals(consumed.getRevokeReason()),
                "Rotation: presented token is consumed (marked ROTATED)");

        // Within grace window a concurrent tab may present it once more
        RefreshToken graceAccepted = service.consume(first.token());
        assertTrue(graceAccepted.getFamilyId().equals(first.familyId()), "Rotation: concurrent refresh inside grace window is tolerated");

        // Simulate the token being replayed later (stolen copy)
        consumed.setRevokedAt(LocalDateTime.now().minusMinutes(5));
        long versionBefore = member.getTokenVersion();
        assertThrows(BadCredentialsException.class, () -> service.consume(first.token()),
                "Reuse: replaying a rotated token after the grace window is rejected");
        verify(repo).revokeFamily(eq(first.familyId()), any(), eq(RefreshTokenService.REASON_REUSE_DETECTED));
        assertTrue(true, "Reuse: entire token family is revoked on replay");
        assertTrue(member.getTokenVersion() == versionBefore + 1, "Reuse: token version bumped, killing all access tokens");
        verify(audit).log(eq("REFRESH_TOKEN_REUSE_DETECTED"), any(), any(), any(), any(), any());
        assertTrue(true, "Reuse: incident written to audit log");

        String unregistered = jwtUtils.generateRefreshToken(principal, member.getTokenVersion());
        assertThrows(BadCredentialsException.class, () -> service.consume(unregistered),
                "Rotation: validly signed but unregistered refresh token is rejected");
    }

    private static void testJwtIssuerEnforcementAndTokenIds() {
        JwtUtils jwtUtils = jwtUtils();
        UserPrincipal principal = UserPrincipal.create(user("iss@gym.com", Role.ROLE_MEMBER));

        String access = jwtUtils.generateAccessToken(principal, 1L);
        assertTrue(jwtUtils.validateJwtToken(access), "JWT: own tokens validate");
        assertTrue(JwtUtils.ISSUER.equals(jwtUtils.getClaims(access).getIssuer()), "JWT: issuer claim present");

        String foreign = Jwts.builder()
                .issuer("someone-else")
                .subject("iss@gym.com")
                .claim(JwtUtils.CLAIM_TOKEN_TYPE, JwtUtils.TOKEN_TYPE_ACCESS)
                .expiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertTrue(!jwtUtils.validateJwtToken(foreign), "JWT: token with foreign issuer rejected even with valid signature");

        String noIssuer = Jwts.builder()
                .subject("iss@gym.com")
                .expiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(Keys.hmacShaKeyFor(JWT_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertTrue(!jwtUtils.validateJwtToken(noIssuer), "JWT: token without issuer rejected");
    }

    // ------------------------------------------------------------------------------
    // 4. IDOR
    // ------------------------------------------------------------------------------

    private static void testSubscriptionAndInvoiceIdorPrevention() {
        MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        InvoiceRepository invoiceRepo = mock(InvoiceRepository.class);
        ResourceSecurityService security = new ResourceSecurityService(profileRepo, subRepo, invoiceRepo);

        MemberProfile alice = profile(user("alice@gym.com", Role.ROLE_MEMBER));
        UUID subId = UUID.randomUUID();
        UUID invId = UUID.randomUUID();
        when(subRepo.findById(subId)).thenReturn(Optional.of(MemberSubscription.builder().id(subId).memberProfile(alice).build()));
        when(invoiceRepo.findById(invId)).thenReturn(Optional.of(Invoice.builder().id(invId).memberProfile(alice).build()));

        Authentication aliceAuth = auth("alice@gym.com", "ROLE_MEMBER");
        Authentication mallory = auth("mallory@gym.com", "ROLE_MEMBER");
        Authentication admin = auth("admin@gym.com", "ROLE_ADMIN");

        assertTrue(security.canAccessSubscription(aliceAuth, subId), "IDOR: member can manage own subscription");
        assertTrue(!security.canAccessSubscription(mallory, subId), "IDOR: member cannot freeze/cancel/upgrade another member's subscription");
        assertTrue(security.canAccessSubscription(admin, subId), "IDOR: admin can manage any subscription");
        assertTrue(!security.canAccessSubscription(aliceAuth, UUID.randomUUID()), "IDOR: unknown subscription id denied");

        assertTrue(security.canAccessInvoice(aliceAuth, invId), "IDOR: member can download own invoice PDF");
        assertTrue(!security.canAccessInvoice(mallory, invId), "IDOR: member cannot download another member's invoice PDF");
        assertTrue(security.canAccessInvoice(admin, invId), "IDOR: admin can download any invoice");
    }

    private static void testCheckInAccessEnforcementAndOverride() {
        MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
        MemberSubscriptionRepository subRepo = mock(MemberSubscriptionRepository.class);
        CheckInRepository checkInRepo = mock(CheckInRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        AuditService audit = mock(AuditService.class);
        CheckInService service = new CheckInService(profileRepo, subRepo, checkInRepo, userRepo, audit);

        User admin = user("admin@gym.com", Role.ROLE_ADMIN);
        User trainer = user("coach@gym.com", Role.ROLE_TRAINER);
        when(userRepo.findByEmail("admin@gym.com")).thenReturn(Optional.of(admin));
        when(userRepo.findByEmail("coach@gym.com")).thenReturn(Optional.of(trainer));
        when(checkInRepo.saveAndFlush(any())).thenAnswer(inv -> {
            CheckIn c = inv.getArgument(0);
            c.setId(UUID.randomUUID());
            c.setCheckInTime(LocalDateTime.now());
            return c;
        });
        MembershipPlan plan = MembershipPlan.builder().id(UUID.randomUUID()).name("Monthly").durationDays(30).price(new BigDecimal("49.99")).build();
        LocalDate today = LocalDate.now();

        // Expired member
        MemberProfile expired = profile(user("late@gym.com", Role.ROLE_MEMBER));
        when(profileRepo.findById(expired.getId())).thenReturn(Optional.of(expired));
        when(subRepo.findByMemberProfileIdOrderByCreatedAtDesc(expired.getId())).thenReturn(List.of(
                sub(expired, plan, today.minusDays(40), today.minusDays(10), SubscriptionStatus.ACTIVE)));

        BusinessRuleException denied = assertThrows(BusinessRuleException.class,
                () -> service.processCheckIn(new CheckInRequest(expired.getId(), null), "coach@gym.com"),
                "Check-in: expired member is refused entry");
        assertTrue(denied != null && "CHECK_IN_DENIED".equals(denied.getCode()), "Check-in: denial carries CHECK_IN_DENIED code");
        assertTrue(denied != null && "EXPIRED".equals(denied.getDetails().get("subscriptionStatus")), "Check-in: denial reports EXPIRED status");
        assertTrue(denied != null && Boolean.FALSE.equals(denied.getDetails().get("canOverride")), "Check-in: trainer is told they cannot override");
        verify(checkInRepo, never()).saveAndFlush(any());
        assertTrue(true, "Check-in: no attendance row written for denied entry");
        verify(audit).log(eq("CHECK_IN_DENIED"), any(), any(), any(), any(), any());
        assertTrue(true, "Check-in: denial written to audit log");

        CheckInRequest trainerOverride = new CheckInRequest(expired.getId(), null);
        trainerOverride.setOverride(true);
        trainerOverride.setOverrideReason("Friend of mine");
        assertThrows(AccessDeniedException.class, () -> service.processCheckIn(trainerOverride, "coach@gym.com"),
                "Check-in: trainers cannot override a denial");

        CheckInRequest noReason = new CheckInRequest(expired.getId(), null);
        noReason.setOverride(true);
        assertThrows(IllegalArgumentException.class, () -> service.processCheckIn(noReason, "admin@gym.com"),
                "Check-in: admin override requires a reason");

        CheckInRequest adminOverride = new CheckInRequest(expired.getId(), null);
        adminOverride.setOverride(true);
        adminOverride.setOverrideReason("Paid cash, renewal processing");
        CheckInResponse overridden = service.processCheckIn(adminOverride, "admin@gym.com");
        assertTrue(overridden.isAccessOverride() && "Paid cash, renewal processing".equals(overridden.getOverrideReason()),
                "Check-in: admin override admits member and records reason");
        verify(audit).log(eq("CHECK_IN_OVERRIDE"), any(), any(), any(), any(), any());
        assertTrue(true, "Check-in: override written to audit log");

        // Active member with renewal chained in the future
        MemberProfile active = profile(user("fit@gym.com", Role.ROLE_MEMBER));
        when(profileRepo.findById(active.getId())).thenReturn(Optional.of(active));
        when(subRepo.findByMemberProfileIdOrderByCreatedAtDesc(active.getId())).thenReturn(List.of(
                sub(active, plan, today.plusDays(4), today.plusDays(34), SubscriptionStatus.ACTIVE),
                sub(active, plan, today.minusDays(26), today.plusDays(3), SubscriptionStatus.ACTIVE)));
        CheckInResponse ok = service.processCheckIn(new CheckInRequest(active.getId(), null), "coach@gym.com");
        assertTrue(!ok.isAccessOverride() && "ACTIVE".equals(ok.getSubscriptionStatus()),
                "Check-in: active member admitted; chained renewal counted (not EXPIRING_SOON)");

        // Future-only subscription does not grant entry
        MemberProfile early = profile(user("early@gym.com", Role.ROLE_MEMBER));
        when(profileRepo.findById(early.getId())).thenReturn(Optional.of(early));
        when(subRepo.findByMemberProfileIdOrderByCreatedAtDesc(early.getId())).thenReturn(List.of(
                sub(early, plan, today.plusDays(5), today.plusDays(35), SubscriptionStatus.ACTIVE)));
        BusinessRuleException notStarted = assertThrows(BusinessRuleException.class,
                () -> service.processCheckIn(new CheckInRequest(early.getId(), null), "admin@gym.com"),
                "Check-in: membership that starts in the future does not grant entry");
        assertTrue(notStarted != null && "NOT_STARTED".equals(notStarted.getDetails().get("subscriptionStatus"))
                        && Boolean.TRUE.equals(notStarted.getDetails().get("canOverride")),
                "Check-in: NOT_STARTED status reported and admin may override");

        // Frozen
        MemberProfile frozen = profile(user("ice@gym.com", Role.ROLE_MEMBER));
        when(profileRepo.findById(frozen.getId())).thenReturn(Optional.of(frozen));
        when(subRepo.findByMemberProfileIdOrderByCreatedAtDesc(frozen.getId())).thenReturn(List.of(
                sub(frozen, plan, today.minusDays(5), today.plusDays(25), SubscriptionStatus.FROZEN)));
        BusinessRuleException frozenDenied = assertThrows(BusinessRuleException.class,
                () -> service.processCheckIn(new CheckInRequest(frozen.getId(), null), "admin@gym.com"),
                "Check-in: frozen membership refused");
        assertTrue(frozenDenied != null && "FROZEN".equals(frozenDenied.getDetails().get("subscriptionStatus")), "Check-in: FROZEN status reported");

        // Duplicate scan
        when(checkInRepo.existsByMemberProfileIdAndCheckInTimeAfter(eq(active.getId()), any())).thenReturn(true);
        when(checkInRepo.findTopByMemberProfileIdOrderByCheckInTimeDesc(active.getId()))
                .thenReturn(Optional.of(CheckIn.builder().checkInTime(LocalDateTime.now().minusMinutes(2)).build()));
        BusinessRuleException dup = assertThrows(BusinessRuleException.class,
                () -> service.processCheckIn(new CheckInRequest(active.getId(), null), "coach@gym.com"),
                "Check-in: second scan within window refused");
        assertTrue(dup != null && "DUPLICATE_CHECK_IN".equals(dup.getCode()), "Check-in: duplicate carries DUPLICATE_CHECK_IN code");

        when(profileRepo.findById(any(UUID.class))).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> service.processCheckIn(new CheckInRequest(UUID.randomUUID(), null), "admin@gym.com"),
                "Check-in: unknown member yields 404-mapped ResourceNotFoundException");
    }

    // ------------------------------------------------------------------------------
    // 8. Infrastructure
    // ------------------------------------------------------------------------------

    private static void testClientIpResolverIgnoresSpoofedHeaders() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("203.0.113.9");
        req.addHeader("X-Forwarded-For", "1.2.3.4");

        assertTrue("203.0.113.9".equals(new ClientIpResolver("").resolve(req)),
                "IP: X-Forwarded-For ignored when no trusted proxy configured (rate-limit bypass closed)");
        assertTrue("203.0.113.9".equals(new ClientIpResolver("10.0.0.2").resolve(req)),
                "IP: X-Forwarded-For ignored when peer is not a trusted proxy");

        MockHttpServletRequest proxied = new MockHttpServletRequest();
        proxied.setRemoteAddr("10.0.0.2");
        proxied.addHeader("X-Forwarded-For", "6.6.6.6, 198.51.100.7");
        assertTrue("198.51.100.7".equals(new ClientIpResolver("10.0.0.2").resolve(proxied)),
                "IP: behind trusted proxy the right-most untrusted hop is used (spoofed left entry ignored)");

        MockHttpServletRequest docker = new MockHttpServletRequest();
        docker.setRemoteAddr("172.18.0.5");
        docker.addHeader("X-Forwarded-For", "41.90.64.10");
        assertTrue("41.90.64.10".equals(new ClientIpResolver("172.16.0.0/12").resolve(docker)),
                "IP: CIDR-trusted proxy (Docker network) forwards real client IP");
        assertTrue("172.18.0.5".equals(new ClientIpResolver("10.0.0.0/8").resolve(docker)),
                "IP: proxy outside trusted CIDR is not believed");
    }

    private static void testProductionSecurityValidator() {
        ProductionSecurityValidator prodDefaults = validator(profileEnv("postgres"),
                JWT_SECRET, "https://gym.example.com", true);
        assertThrows(IllegalStateException.class, prodDefaults::validate, "Startup: production refuses to boot with the default JWT secret");

        ProductionSecurityValidator prodWeakCallback = validator(profileEnv("postgres"),
                "a-very-long-random-production-secret-value-0123456789", "https://gym.example.com", true);
        ReflectionTestUtils.setField(prodWeakCallback, "mpesaCallbackUrl", "https://gym.example.com/api/v1/webhooks/mpesa");
        ReflectionTestUtils.setField(prodWeakCallback, "mpesaCallbackToken", "short");
        assertThrows(IllegalStateException.class, prodWeakCallback::validate, "Startup: public M-Pesa callback without a strong token refused");

        ProductionSecurityValidator prodMockDaraja = validator(profileEnv("postgres"),
                "a-very-long-random-production-secret-value-0123456789", "https://gym.example.com", true);
        ReflectionTestUtils.setField(prodMockDaraja, "mpesaBaseUrlOverride", "http://evil.example");
        assertThrows(IllegalStateException.class, prodMockDaraja::validate, "Startup: Daraja base-URL override refused outside dev");

        ProductionSecurityValidator prodWildcard = validator(profileEnv("postgres"),
                "a-very-long-random-production-secret-value-0123456789", "*", true);
        assertThrows(IllegalStateException.class, prodWildcard::validate, "Startup: production refuses wildcard CORS");

        ProductionSecurityValidator prodInsecureCookie = validator(profileEnv("postgres"),
                "a-very-long-random-production-secret-value-0123456789", "https://gym.example.com", false);
        assertThrows(IllegalStateException.class, prodInsecureCookie::validate, "Startup: production refuses non-Secure refresh cookie");

        ProductionSecurityValidator prodGood = validator(profileEnv("postgres"),
                "a-very-long-random-production-secret-value-0123456789", "https://gym.example.com", true);
        assertNoThrow(prodGood::validate, "Startup: hardened production configuration boots");

        ProductionSecurityValidator dev = validator(profileEnv("dev"),
                JWT_SECRET, "http://localhost:5173", false);
        assertNoThrow(dev::validate, "Startup: dev profile only warns about demo secrets");
    }

    private static void testInformationDisclosurePrevention() throws Exception {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        User u = user("leak@gym.com", Role.ROLE_MEMBER);
        u.setPassword("$2a$12$secretHashValue");
        String json = mapper.writeValueAsString(u);
        assertTrue(!json.contains("secretHashValue") && !json.contains("\"password\""), "Disclosure: password hash never serialised from User entity");

        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/anything");
        ResponseEntity<ApiErrorResponse> boom = handler.handleGeneralException(
                new RuntimeException("org.hibernate.exception.SQLGrammarException: select * from users"), req);
        assertTrue(boom.getStatusCode().value() == 500 && !boom.getBody().getMessage().contains("hibernate"),
                "Disclosure: unexpected errors return generic 500 without internals");

        ResponseEntity<ApiErrorResponse> rule = handler.handleBusinessRule(
                new BusinessRuleException("CHECK_IN_DENIED", "Membership expired", Map.of("subscriptionStatus", "EXPIRED")), req);
        assertTrue(rule.getStatusCode().value() == 409 && "CHECK_IN_DENIED".equals(rule.getBody().getCode()),
                "Disclosure: business rule errors return 409 with machine-readable code");

        ResponseEntity<ApiErrorResponse> nf = handler.handleNotFound(new ResourceNotFoundException("Member not found"), req);
        assertTrue(nf.getStatusCode().value() == 404, "Errors: missing resources map to 404");

        ResponseEntity<ApiErrorResponse> malformed = handler.handleMalformedRequest(
                new RuntimeException("Cannot deserialize value of type `java.util.UUID` from String"), req);
        assertTrue(malformed.getStatusCode().value() == 400 && !malformed.getBody().getMessage().contains("java.util"),
                "Disclosure: malformed JSON errors hide parser internals");
    }

    private static void testRequestSizeLimitFilter() throws Exception {
        RequestSizeLimitFilter filter = new RequestSizeLimitFilter(1024);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest big = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        big.setContent(new byte[4096]);
        MockHttpServletResponse bigRes = new MockHttpServletResponse();
        filter.doFilter(big, bigRes, chain);
        assertTrue(bigRes.getStatus() == 413, "DoS: oversized API body rejected with 413");

        MockHttpServletRequest small = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        small.setContent("{}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse smallRes = new MockHttpServletResponse();
        filter.doFilter(small, smallRes, chain);
        verify(chain, times(1)).doFilter(any(), any());
        assertTrue(smallRes.getStatus() == 200, "DoS: normal API body passes through");
    }

    // ------------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------------

    /** Shared mocks for AuthService scenarios. */
    private static final class Fixture {
        final UserRepository userRepo = mock(UserRepository.class);
        final EmailService emailService = mock(EmailService.class);
        final PasswordEncoder encoder = spy(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(4));
        final AuthService authService = new AuthService(
                mock(AuthenticationManager.class), userRepo, mock(MemberProfileRepository.class),
                mock(StaffInvitationRepository.class), mock(VerificationTokenRepository.class),
                encoder, mock(JwtUtils.class), mock(CustomUserDetailsService.class), emailService,
                mock(AuditService.class), mock(RefreshTokenService.class));
    }

    private static ProductionSecurityValidator validator(MockEnvironment env, String secret, String cors, boolean secureCookie) {
        ProductionSecurityValidator v = new ProductionSecurityValidator(env);
        ReflectionTestUtils.setField(v, "jwtSecret", secret);
        ReflectionTestUtils.setField(v, "corsOrigins", cors);
        ReflectionTestUtils.setField(v, "secureCookie", secureCookie);
        return v;
    }

    private static MockEnvironment profileEnv(String profile) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profile);
        return env;
    }

    private static JwtUtils jwtUtils() {
        JwtUtils jwtUtils = new JwtUtils();
        ReflectionTestUtils.setField(jwtUtils, "jwtSecret", JWT_SECRET);
        ReflectionTestUtils.setField(jwtUtils, "jwtAccessExpirationMs", 900000L);
        ReflectionTestUtils.setField(jwtUtils, "jwtRefreshExpirationMs", 604800000L);
        return jwtUtils;
    }

    private static User user(String email, Role role) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(email)
                .password("x")
                .firstName(email.substring(0, email.indexOf('@')))
                .lastName("Test")
                .role(role)
                .status(UserStatus.ACTIVE)
                .tokenVersion(1L)
                .build();
    }

    private static MemberProfile profile(User user) {
        return MemberProfile.builder().id(UUID.randomUUID()).user(user).memberCode("GYM-" + user.getFirstName().toUpperCase()).build();
    }

    private static MemberSubscription sub(MemberProfile p, MembershipPlan plan, LocalDate start, LocalDate end, SubscriptionStatus status) {
        return MemberSubscription.builder().id(UUID.randomUUID()).memberProfile(p).plan(plan)
                .startDate(start).endDate(end).status(status).build();
    }

    private static StaffRegistrationRequest staffRequest(String email, Role role) {
        StaffRegistrationRequest r = new StaffRegistrationRequest();
        r.setEmail(email);
        r.setPassword("StrongPass123");
        r.setFirstName("Staff");
        r.setLastName("Member");
        r.setRole(role);
        return r;
    }

    private static Authentication auth(String email, String role) {
        return new UsernamePasswordAuthenticationToken(email, null, List.of(new SimpleGrantedAuthority(role)));
    }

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
            failedTests++;
        }
    }

    private static <T extends Throwable> T assertThrows(Class<T> type, ThrowingRunnable action, String testName) {
        try {
            action.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) {
                assertTrue(true, testName);
                return type.cast(t);
            }
            System.err.println(" [FAIL] " + testName + " (threw " + t.getClass().getSimpleName() + ": " + t.getMessage() + ")");
            failedTests++;
            return null;
        }
        System.err.println(" [FAIL] " + testName + " (nothing thrown)");
        failedTests++;
        return null;
    }

    private static void assertNoThrow(ThrowingRunnable action, String testName) {
        try {
            action.run();
            assertTrue(true, testName);
        } catch (Throwable t) {
            System.err.println(" [FAIL] " + testName + " (threw " + t.getMessage() + ")");
            failedTests++;
        }
    }

    private static void assertTrue(boolean condition, String testName) {
        if (condition) {
            System.out.println(" [PASS] " + testName);
            passedTests++;
        } else {
            System.err.println(" [FAIL] " + testName);
            failedTests++;
        }
    }
}
