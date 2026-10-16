package com.gym;

import com.gym.config.CustomUserDetailsService;
import com.gym.config.JwtUtils;
import com.gym.config.UserPrincipal;
import com.gym.dto.AuthDTOs.*;
import com.gym.entity.*;
import com.gym.repository.MemberProfileRepository;
import com.gym.repository.StaffInvitationRepository;
import com.gym.repository.UserRepository;
import com.gym.repository.VerificationTokenRepository;
import com.gym.security.ResourceSecurityService;
import com.gym.service.AuditService;
import com.gym.service.AuthService;
import com.gym.service.EmailService;
import com.gym.service.RefreshTokenService;
import com.gym.repository.InvoiceRepository;
import com.gym.repository.MemberSubscriptionRepository;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class SecurityVerificationRunner {

    private static int passedTests = 0;
    private static int failedTests = 0;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  RUNNING SECURITY & AUTHENTICATION TEST SUITE   ");
        System.out.println("==================================================");

        testJwtUtilsDualTokensAndVersioning();
        testRegistrationRoleHoleFixAndSuperAdminBootstrap();
        testStaffInvitationAndAcceptanceFlow();
        testPasswordResetAndEmailVerificationFlow();
        testBruteForceLockoutAfterFailedAttempts();
        testSuspendedUserAuthenticationRejection();
        testTokenVersionRevocationOnPasswordChange();
        testResourceSecurityIdorPrevention();
        testRateLimiterService();

        System.out.println("==================================================");
        System.out.printf("  TEST RESULTS: %d PASSED, %d FAILED\n", passedTests, failedTests);
        System.out.println("==================================================");

        if (failedTests > 0) {
            System.exit(1);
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

    private static void testJwtUtilsDualTokensAndVersioning() {
        try {
            JwtUtils jwtUtils = new JwtUtils();
            ReflectionTestUtils.setField(jwtUtils, "jwtSecret", "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970");
            ReflectionTestUtils.setField(jwtUtils, "jwtAccessExpirationMs", 900000L);
            ReflectionTestUtils.setField(jwtUtils, "jwtRefreshExpirationMs", 604800000L);

            UserPrincipal principal = UserPrincipal.builder()
                    .id(UUID.randomUUID())
                    .email("member@gym.com")
                    .password("secret")
                    .role(Role.ROLE_MEMBER)
                    .status(UserStatus.ACTIVE)
                    .tokenVersion(2L)
                    .authorities(Collections.singletonList(new SimpleGrantedAuthority("ROLE_MEMBER")))
                    .build();

            String accessToken = jwtUtils.generateAccessToken(principal, 2L);
            String refreshToken = jwtUtils.generateRefreshToken(principal, 2L);

            boolean validAccess = jwtUtils.validateTokenType(accessToken, JwtUtils.TOKEN_TYPE_ACCESS);
            boolean validRefresh = jwtUtils.validateTokenType(refreshToken, JwtUtils.TOKEN_TYPE_REFRESH);
            boolean crossTypeRejected = jwtUtils.validateTokenType(refreshToken, JwtUtils.TOKEN_TYPE_ACCESS);

            Long versionFromToken = jwtUtils.getTokenVersion(accessToken);
            String subject = jwtUtils.getUsernameFromJwtToken(accessToken);

            assertTrue(validAccess, "JwtUtils: Access token validation");
            assertTrue(validRefresh, "JwtUtils: Refresh token validation");
            assertTrue(!crossTypeRejected, "JwtUtils: Refresh token rejected when Access token expected");
            assertTrue(versionFromToken != null && versionFromToken == 2L, "JwtUtils: Token version correctly stored & extracted");
            assertTrue("member@gym.com".equals(subject), "JwtUtils: Subject email correctly extracted");

        } catch (Exception e) {
            System.err.println("Exception in testJwtUtils: " + e.getMessage());
            failedTests++;
        }
    }

    private static void testRegistrationRoleHoleFixAndSuperAdminBootstrap() {
        try {
            UserRepository userRepo = mock(UserRepository.class);
            MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
            StaffInvitationRepository inviteRepo = mock(StaffInvitationRepository.class);
            VerificationTokenRepository tokenRepo = mock(VerificationTokenRepository.class);
            PasswordEncoder encoder = new BCryptPasswordEncoder();
            JwtUtils jwtUtils = mock(JwtUtils.class);
            AuthenticationManager authManager = mock(AuthenticationManager.class);
            CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
            EmailService emailService = mock(EmailService.class);
            AuditService auditService = mock(AuditService.class);

            AuthService authService = new AuthService(
                    authManager, userRepo, profileRepo, inviteRepo, tokenRepo,
                    encoder, jwtUtils, userDetailsService, emailService, auditService, mock(RefreshTokenService.class));

            when(userRepo.existsByEmail(any())).thenReturn(false);
            when(userRepo.save(any())).thenAnswer(invocation -> {
                User u = invocation.getArgument(0);
                u.setId(UUID.randomUUID());
                return u;
            });
            when(profileRepo.save(any())).thenAnswer(invocation -> {
                MemberProfile p = invocation.getArgument(0);
                p.setId(UUID.randomUUID());
                return p;
            });

            // 1. Initial State: Count is 0 -> Bootstrap Status reports not bootstrapped
            when(userRepo.count()).thenReturn(0L);
            BootstrapStatusResponse statusBefore = authService.getBootstrapStatus();
            assertTrue(!statusBefore.isBootstrapped(), "Bootstrap: Reports uninitialized when user count is 0");

            // 2. Public registration fails when system is not bootstrapped
            boolean regBlockedWithoutBootstrap = false;
            try {
                authService.register(RegisterRequest.builder()
                        .email("member1@gym.com").password("Password123")
                        .firstName("John").lastName("Doe").build());
            } catch (IllegalStateException e) {
                regBlockedWithoutBootstrap = true;
            }
            assertTrue(regBlockedWithoutBootstrap, "Bootstrap: Public registration blocked before initial bootstrap");

            // 3. Perform Master Super Admin bootstrap
            BootstrapRequest bootReq = BootstrapRequest.builder()
                    .email("owner@gym.com")
                    .password("MasterPass123")
                    .firstName("Super")
                    .lastName("Owner")
                    .phone("+15550001")
                    .build();
            UserDto superAdmin = authService.bootstrapSystem(bootReq);
            assertTrue(superAdmin.getRole() == Role.ROLE_SUPER_ADMIN, "Bootstrap: First master bootstrap is assigned ROLE_SUPER_ADMIN");
            assertTrue(superAdmin.isEmailVerified(), "Bootstrap: Super Admin email is automatically verified");

            // 4. Second bootstrap attempt is permanently locked
            when(userRepo.count()).thenReturn(1L);
            boolean secondBootBlocked = false;
            try {
                authService.bootstrapSystem(bootReq);
            } catch (IllegalStateException e) {
                secondBootBlocked = true;
            }
            assertTrue(secondBootBlocked, "Bootstrap: Second bootstrap permanently locked once initial admin exists");

            // 5. REGISTRATION ROLE HOLE FIX: Attempting to register as ROLE_ADMIN or ROLE_TRAINER
            RegisterRequest exploitReq = RegisterRequest.builder()
                    .email("attacker@gym.com")
                    .password("Password123")
                    .firstName("Malicious")
                    .lastName("Actor")
                    .role(Role.ROLE_ADMIN) // Attacker requests ROLE_ADMIN!
                    .build();

            UserDto registeredUser = authService.register(exploitReq);
            assertTrue(registeredUser.getRole() == Role.ROLE_MEMBER, "Security: Registration role hole eliminated (forced to ROLE_MEMBER)");
            assertTrue(registeredUser.getMemberProfileId() != null, "Security: Member profile generated for registered member");
            assertTrue(!registeredUser.isEmailVerified(), "Security: Self-registered member starts unverified");

        } catch (Exception e) {
            System.err.println("Exception in testRegistrationRoleHoleFixAndSuperAdminBootstrap: " + e.getMessage());
            failedTests++;
        }
    }

    private static void testStaffInvitationAndAcceptanceFlow() {
        try {
            UserRepository userRepo = mock(UserRepository.class);
            MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
            StaffInvitationRepository inviteRepo = mock(StaffInvitationRepository.class);
            VerificationTokenRepository tokenRepo = mock(VerificationTokenRepository.class);
            PasswordEncoder encoder = new BCryptPasswordEncoder();
            JwtUtils jwtUtils = mock(JwtUtils.class);
            AuthenticationManager authManager = mock(AuthenticationManager.class);
            CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
            EmailService emailService = mock(EmailService.class);
            AuditService auditService = mock(AuditService.class);

            AuthService authService = new AuthService(
                    authManager, userRepo, profileRepo, inviteRepo, tokenRepo,
                    encoder, jwtUtils, userDetailsService, emailService, auditService, mock(RefreshTokenService.class));

            String inviteToken = "valid-invite-token-12345";
            StaffInvitation invitation = StaffInvitation.builder()
                    .id(UUID.randomUUID())
                    .email("trainer.bob@gym.com")
                    .firstName("Bob")
                    .lastName("Trainer")
                    .role(Role.ROLE_TRAINER)
                    .token(inviteToken)
                    .status(InvitationStatus.PENDING)
                    .expiresAt(LocalDateTime.now().plusHours(48))
                    .build();

            when(inviteRepo.findByToken(inviteToken)).thenReturn(Optional.of(invitation));
            when(userRepo.existsByEmail("trainer.bob@gym.com")).thenReturn(false);
            when(userRepo.save(any())).thenAnswer(invocationMock -> {
                User u = invocationMock.getArgument(0);
                u.setId(UUID.randomUUID());
                return u;
            });
            when(jwtUtils.generateAccessToken(any(org.springframework.security.core.userdetails.UserDetails.class), anyLong())).thenReturn("mock-access-token");
            when(jwtUtils.generateRefreshToken(any(org.springframework.security.core.userdetails.UserDetails.class), anyLong())).thenReturn("mock-refresh-token");
            when(jwtUtils.getAccessExpirationMs()).thenReturn(900000L);

            // 1. Inspect invitation details
            InvitationDetailsResponse details = authService.getInvitationDetails(inviteToken);
            assertTrue(details.isValid(), "StaffInvitation: Token correctly verified as valid");
            assertTrue(details.getRole() == Role.ROLE_TRAINER, "StaffInvitation: Pre-assigned role is ROLE_TRAINER");

            // 2. Accept invitation
            AcceptInvitationRequest acceptReq = AcceptInvitationRequest.builder()
                    .token(inviteToken)
                    .password("TrainerSecurePass123")
                    .firstName("Bob")
                    .lastName("Trainer")
                    .build();

            AuthResponse response = authService.acceptInvitation(acceptReq);
            assertTrue(response.getUser().getRole() == Role.ROLE_TRAINER, "StaffInvitation: Accepted staff user receives ROLE_TRAINER");
            assertTrue(response.getUser().isEmailVerified(), "StaffInvitation: Invited staff account is automatically verified");
            assertTrue(invitation.getStatus() == InvitationStatus.ACCEPTED, "StaffInvitation: Invitation status set to ACCEPTED");

            // 3. Re-using already accepted invitation fails
            boolean reuseBlocked = false;
            try {
                authService.acceptInvitation(acceptReq);
            } catch (IllegalStateException e) {
                reuseBlocked = true;
            }
            assertTrue(reuseBlocked, "StaffInvitation: Accepted invitation cannot be re-used");

        } catch (Exception e) {
            System.err.println("Exception in testStaffInvitationAndAcceptanceFlow: " + e.getMessage());
            failedTests++;
        }
    }

    private static void testPasswordResetAndEmailVerificationFlow() {
        try {
            UserRepository userRepo = mock(UserRepository.class);
            MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
            StaffInvitationRepository inviteRepo = mock(StaffInvitationRepository.class);
            VerificationTokenRepository tokenRepo = mock(VerificationTokenRepository.class);
            PasswordEncoder encoder = new BCryptPasswordEncoder();
            JwtUtils jwtUtils = mock(JwtUtils.class);
            AuthenticationManager authManager = mock(AuthenticationManager.class);
            CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
            EmailService emailService = mock(EmailService.class);
            AuditService auditService = mock(AuditService.class);

            AuthService authService = new AuthService(
                    authManager, userRepo, profileRepo, inviteRepo, tokenRepo,
                    encoder, jwtUtils, userDetailsService, emailService, auditService, mock(RefreshTokenService.class));

            User member = User.builder()
                    .id(UUID.randomUUID())
                    .email("alice@gym.com")
                    .password(encoder.encode("InitialPassword123"))
                    .role(Role.ROLE_MEMBER)
                    .status(UserStatus.ACTIVE)
                    .emailVerified(false)
                    .tokenVersion(1L)
                    .build();

            when(userRepo.findByEmail("alice@gym.com")).thenReturn(Optional.of(member));

            // 1. Email Verification
            String verifyTokenStr = "email-verify-token-123";
            VerificationToken verifyToken = VerificationToken.builder()
                    .token(verifyTokenStr)
                    .tokenType(TokenType.EMAIL_VERIFICATION)
                    .user(member)
                    .expiresAt(LocalDateTime.now().plusHours(24))
                    .build();

            when(tokenRepo.findByTokenAndTokenType(verifyTokenStr, TokenType.EMAIL_VERIFICATION))
                    .thenReturn(Optional.of(verifyToken));

            authService.verifyEmail(new VerifyEmailRequest(verifyTokenStr));
            assertTrue(member.isEmailVerified(), "Verification: User emailVerified set to true");
            assertTrue(verifyToken.isUsed(), "Verification: Token marked as used");

            // 2. Password Reset
            String resetTokenStr = "pw-reset-token-999";
            VerificationToken resetToken = VerificationToken.builder()
                    .token(resetTokenStr)
                    .tokenType(TokenType.PASSWORD_RESET)
                    .user(member)
                    .expiresAt(LocalDateTime.now().plusHours(1))
                    .build();

            when(tokenRepo.findByTokenAndTokenType(resetTokenStr, TokenType.PASSWORD_RESET))
                    .thenReturn(Optional.of(resetToken));

            authService.resetPassword(new ResetPasswordRequest(resetTokenStr, "BrandNewPassword123"));
            assertTrue(encoder.matches("BrandNewPassword123", member.getPassword()), "PasswordReset: Password updated with new hash");
            assertTrue(member.getTokenVersion() == 2L, "PasswordReset: tokenVersion incremented to revoke active tokens");
            assertTrue(resetToken.isUsed(), "PasswordReset: Reset token marked as used");

        } catch (Exception e) {
            System.err.println("Exception in testPasswordResetAndEmailVerificationFlow: " + e.getMessage());
            failedTests++;
        }
    }

    private static void testBruteForceLockoutAfterFailedAttempts() {
        try {
            UserRepository userRepo = mock(UserRepository.class);
            MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
            StaffInvitationRepository inviteRepo = mock(StaffInvitationRepository.class);
            VerificationTokenRepository tokenRepo = mock(VerificationTokenRepository.class);
            PasswordEncoder encoder = new BCryptPasswordEncoder();
            JwtUtils jwtUtils = mock(JwtUtils.class);
            AuthenticationManager authManager = mock(AuthenticationManager.class);
            CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
            EmailService emailService = mock(EmailService.class);
            AuditService auditService = mock(AuditService.class);

            AuthService authService = new AuthService(
                    authManager, userRepo, profileRepo, inviteRepo, tokenRepo,
                    encoder, jwtUtils, userDetailsService, emailService, auditService, mock(RefreshTokenService.class));
            ReflectionTestUtils.setField(authService, "maxFailedAttempts", 5);
            ReflectionTestUtils.setField(authService, "lockoutDurationMinutes", 15);

            User victim = User.builder()
                    .id(UUID.randomUUID())
                    .email("victim@gym.com")
                    .password(encoder.encode("CorrectPass123"))
                    .role(Role.ROLE_MEMBER)
                    .status(UserStatus.ACTIVE)
                    .failedLoginAttempts(4)
                    .tokenVersion(1L)
                    .build();

            when(userRepo.findByEmail("victim@gym.com")).thenReturn(Optional.of(victim));
            when(authManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

            // 5th failed attempt should trigger lockout
            boolean thrown = false;
            try {
                authService.login(new LoginRequest("victim@gym.com", "WrongPassword123"));
            } catch (BadCredentialsException e) {
                thrown = true;
            }

            assertTrue(thrown, "BruteForce: BadCredentialsException thrown on wrong password");
            assertTrue(victim.getFailedLoginAttempts() == 5, "BruteForce: Failed attempts counter incremented to 5");
            assertTrue(victim.getLockoutUntil() != null && victim.getLockoutUntil().isAfter(LocalDateTime.now()), "BruteForce: Account lockout timestamp applied");

            // Attempting login when locked throws LockedException
            boolean lockedThrown = false;
            try {
                authService.login(new LoginRequest("victim@gym.com", "CorrectPass123"));
            } catch (LockedException e) {
                lockedThrown = true;
            }
            assertTrue(lockedThrown, "BruteForce: LockedException thrown on subsequent login attempts");

        } catch (Exception e) {
            System.err.println("Exception in testBruteForce: " + e.getMessage());
            failedTests++;
        }
    }

    private static void testSuspendedUserAuthenticationRejection() {
        try {
            UserRepository userRepo = mock(UserRepository.class);
            MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
            StaffInvitationRepository inviteRepo = mock(StaffInvitationRepository.class);
            VerificationTokenRepository tokenRepo = mock(VerificationTokenRepository.class);
            PasswordEncoder encoder = new BCryptPasswordEncoder();
            JwtUtils jwtUtils = mock(JwtUtils.class);
            AuthenticationManager authManager = mock(AuthenticationManager.class);
            CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
            EmailService emailService = mock(EmailService.class);
            AuditService auditService = mock(AuditService.class);

            AuthService authService = new AuthService(
                    authManager, userRepo, profileRepo, inviteRepo, tokenRepo,
                    encoder, jwtUtils, userDetailsService, emailService, auditService, mock(RefreshTokenService.class));

            User suspendedUser = User.builder()
                    .id(UUID.randomUUID())
                    .email("suspended@gym.com")
                    .password(encoder.encode("Password123"))
                    .role(Role.ROLE_MEMBER)
                    .status(UserStatus.SUSPENDED)
                    .build();

            when(userRepo.findByEmail("suspended@gym.com")).thenReturn(Optional.of(suspendedUser));

            boolean rejected = false;
            try {
                authService.login(new LoginRequest("suspended@gym.com", "Password123"));
            } catch (DisabledException e) {
                rejected = true;
            }

            assertTrue(rejected, "AccountStatus: Suspended user rejected with DisabledException on login");

            UserPrincipal principal = UserPrincipal.create(suspendedUser);
            assertTrue(!principal.isAccountNonLocked(), "AccountStatus: UserPrincipal.isAccountNonLocked() is false for SUSPENDED user");

        } catch (Exception e) {
            System.err.println("Exception in testSuspendedUser: " + e.getMessage());
            failedTests++;
        }
    }

    private static void testTokenVersionRevocationOnPasswordChange() {
        try {
            UserRepository userRepo = mock(UserRepository.class);
            MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
            StaffInvitationRepository inviteRepo = mock(StaffInvitationRepository.class);
            VerificationTokenRepository tokenRepo = mock(VerificationTokenRepository.class);
            PasswordEncoder encoder = new BCryptPasswordEncoder();
            JwtUtils jwtUtils = mock(JwtUtils.class);
            AuthenticationManager authManager = mock(AuthenticationManager.class);
            CustomUserDetailsService userDetailsService = mock(CustomUserDetailsService.class);
            EmailService emailService = mock(EmailService.class);
            AuditService auditService = mock(AuditService.class);

            AuthService authService = new AuthService(
                    authManager, userRepo, profileRepo, inviteRepo, tokenRepo,
                    encoder, jwtUtils, userDetailsService, emailService, auditService, mock(RefreshTokenService.class));

            User user = User.builder()
                    .id(UUID.randomUUID())
                    .email("user@gym.com")
                    .password(encoder.encode("OldPassword123"))
                    .role(Role.ROLE_MEMBER)
                    .status(UserStatus.ACTIVE)
                    .tokenVersion(1L)
                    .build();

            when(userRepo.findByEmail("user@gym.com")).thenReturn(Optional.of(user));

            ChangePasswordRequest changeReq = new ChangePasswordRequest("OldPassword123", "NewPassword456");
            authService.changePassword("user@gym.com", changeReq);

            assertTrue(user.getTokenVersion() == 2L, "TokenRevocation: tokenVersion incremented from 1 to 2 upon password change");
            assertTrue(encoder.matches("NewPassword456", user.getPassword()), "TokenRevocation: New password successfully hashed and set");

        } catch (Exception e) {
            System.err.println("Exception in testTokenVersion: " + e.getMessage());
            failedTests++;
        }
    }

    private static void testResourceSecurityIdorPrevention() {
        try {
            MemberProfileRepository profileRepo = mock(MemberProfileRepository.class);
            ResourceSecurityService securityService = new ResourceSecurityService(profileRepo, mock(MemberSubscriptionRepository.class), mock(InvoiceRepository.class));

            UUID memberAProfileId = UUID.randomUUID();
            UUID memberBProfileId = UUID.randomUUID();

            User userA = User.builder().email("memberA@gym.com").build();
            User userB = User.builder().email("memberB@gym.com").build();
            User trainer = User.builder().email("trainer@gym.com").build();

            MemberProfile profileA = MemberProfile.builder().id(memberAProfileId).user(userA).assignedTrainer(trainer).build();
            MemberProfile profileB = MemberProfile.builder().id(memberBProfileId).user(userB).assignedTrainer(trainer).build();

            when(profileRepo.findById(memberAProfileId)).thenReturn(Optional.of(profileA));
            when(profileRepo.findById(memberBProfileId)).thenReturn(Optional.of(profileB));

            // Authenticated as Member A
            Authentication authMemberA = new UsernamePasswordAuthenticationToken(
                    "memberA@gym.com", "credentials",
                    Collections.singletonList(new SimpleGrantedAuthority("ROLE_MEMBER"))
            );

            // Member A accessing own profile -> true
            boolean accessOwn = securityService.canAccessMember(authMemberA, memberAProfileId);
            // Member A accessing Member B's profile -> false (IDOR blocked!)
            boolean accessOther = securityService.canAccessMember(authMemberA, memberBProfileId);

            // Authenticated as Admin
            Authentication authAdmin = new UsernamePasswordAuthenticationToken(
                    "admin@gym.com", "credentials",
                    Collections.singletonList(new SimpleGrantedAuthority("ROLE_ADMIN"))
            );
            boolean adminAccess = securityService.canAccessMember(authAdmin, memberBProfileId);

            // Authenticated as Super Admin
            Authentication authSuperAdmin = new UsernamePasswordAuthenticationToken(
                    "superadmin@gym.com", "credentials",
                    Collections.singletonList(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"))
            );
            boolean superAdminAccess = securityService.canAccessMember(authSuperAdmin, memberBProfileId);

            assertTrue(accessOwn, "IDOR: Member A can access own profile");
            assertTrue(!accessOther, "IDOR: Member A cannot access Member B's profile (IDOR blocked)");
            assertTrue(adminAccess, "IDOR: Admin can access any profile");
            assertTrue(superAdminAccess, "IDOR: Super Admin has universal access to any profile");

        } catch (Exception e) {
            System.err.println("Exception in testResourceSecurity: " + e.getMessage());
            failedTests++;
        }
    }

    private static void testRateLimiterService() {
        try {
            com.gym.config.RateLimiterService rateLimiter = new com.gym.config.RateLimiterService();
            ReflectionTestUtils.setField(rateLimiter, "enabled", true);
            ReflectionTestUtils.setField(rateLimiter, "authLimit", 5);
            ReflectionTestUtils.setField(rateLimiter, "authWindowSeconds", 60L);
            ReflectionTestUtils.setField(rateLimiter, "apiLimit", 10);
            ReflectionTestUtils.setField(rateLimiter, "apiWindowSeconds", 60L);

            String ipA = "192.168.1.100";
            String ipB = "192.168.1.101";

            // Consume all 5 auth tokens for ipA
            boolean allPassed = true;
            for (int i = 0; i < 5; i++) {
                if (!rateLimiter.tryAcquireAuth(ipA)) {
                    allPassed = false;
                }
            }
            assertTrue(allPassed, "RateLimiter: 5 initial auth requests allowed for IP A");

            // 6th attempt for ipA should be blocked
            boolean blocked = !rateLimiter.tryAcquireAuth(ipA);
            assertTrue(blocked, "RateLimiter: 6th auth request blocked for IP A");

            // Retry after should be > 0 and <= 60
            long retryAfter = rateLimiter.getRetryAfterSeconds(ipA, true);
            assertTrue(retryAfter > 0 && retryAfter <= 60, "RateLimiter: Retry-After seconds calculated accurately");

            // Different IP B should still be allowed
            boolean ipBAllowed = rateLimiter.tryAcquireAuth(ipB);
            assertTrue(ipBAllowed, "RateLimiter: IP B independently permitted (isolated buckets)");

        } catch (Exception e) {
            System.err.println("Exception in testRateLimiter: " + e.getMessage());
            failedTests++;
        }
    }
}
