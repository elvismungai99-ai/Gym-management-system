package com.gym.service;

import com.gym.config.CustomUserDetailsService;
import com.gym.config.JwtUtils;
import com.gym.dto.AuthDTOs.*;
import com.gym.entity.*;
import com.gym.repository.MemberProfileRepository;
import com.gym.repository.StaffInvitationRepository;
import com.gym.repository.UserRepository;
import com.gym.repository.VerificationTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final StaffInvitationRepository staffInvitationRepository;
    private final VerificationTokenRepository verificationTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final CustomUserDetailsService userDetailsService;
    private final EmailService emailService;
    private final AuditService auditService;
    private final RefreshTokenService refreshTokenService;

    private final Object bootstrapLock = new Object();

    /**
     * BCrypt hash compared against when the email is unknown, so a login for a
     * non-existent account costs the same time as a real one (prevents user
     * enumeration via response timing). Computed lazily once.
     */
    private volatile String timingEqualizerHash;

    @Value("${app.security.max-failed-attempts:5}")
    private int maxFailedAttempts;

    @Value("${app.security.lockout-duration-minutes:15}")
    private int lockoutDurationMinutes;

    @Transactional(readOnly = true)
    public BootstrapStatusResponse getBootstrapStatus() {
        boolean bootstrapped = userRepository.count() > 0;
        return BootstrapStatusResponse.builder()
                .bootstrapped(bootstrapped)
                .message(bootstrapped
                        ? "System is already initialized."
                        : "System requires initial bootstrap. Please register master administrator.")
                .build();
    }

    @Transactional
    public UserDto bootstrapSystem(BootstrapRequest request) {
        synchronized (bootstrapLock) {
            if (userRepository.count() > 0) {
                log.warn("[SECURITY] Attempted bootstrap when system is already initialized with existing users.");
                throw new IllegalStateException("System has already been bootstrapped. Initial setup is permanently locked.");
            }

            String email = request.getEmail().trim().toLowerCase();
            if (userRepository.existsByEmail(email)) {
                throw new IllegalArgumentException("Email is already registered: " + email);
            }

            User superAdmin = User.builder()
                    .email(email)
                    .password(passwordEncoder.encode(request.getPassword()))
                    .firstName(request.getFirstName().trim())
                    .lastName(request.getLastName().trim())
                    .phone(request.getPhone())
                    .role(Role.ROLE_SUPER_ADMIN)
                    .status(UserStatus.ACTIVE)
                    .emailVerified(true)
                    .tokenVersion(1L)
                    .failedLoginAttempts(0)
                    .build();

            User saved = userRepository.save(superAdmin);

            auditService.log("SYSTEM_BOOTSTRAPPED", "USER", saved.getId().toString(),
                    "Master Super Administrator initial bootstrap created", email, Role.ROLE_SUPER_ADMIN.name());

            log.info("[BOOTSTRAP] System master super administrator successfully initialized: {}", email);

            return mapToUserDto(saved, null);
        }
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String email = request.getEmail() != null ? request.getEmail().trim().toLowerCase() : "";

        Optional<User> userOpt = userRepository.findByEmail(email);
        if (userOpt.isEmpty()) {
            equalizeTiming(request.getPassword());
            log.warn("[AUDIT] LOGIN_FAILED unknown_account");
            throw new BadCredentialsException("Invalid email or password");
        }
        User user = userOpt.get();

        // 1. Verify account lockout
        if (user.getLockoutUntil() != null) {
            if (user.getLockoutUntil().isAfter(LocalDateTime.now())) {
                long remainingMinutes = ChronoUnit.MINUTES.between(LocalDateTime.now(), user.getLockoutUntil()) + 1;
                log.warn("[AUDIT] LOGIN_BLOCKED user={} active lockout until {}", email, user.getLockoutUntil());
                throw new LockedException("Account is temporarily locked due to multiple failed login attempts. Try again in " + remainingMinutes + " minute(s).");
            } else {
                user.setLockoutUntil(null);
                user.setFailedLoginAttempts(0);
            }
        }

        // 2. Verify account status
        if (user.getStatus() == UserStatus.SUSPENDED) {
            log.warn("[AUDIT] LOGIN_REJECTED user={} account is SUSPENDED", email);
            throw new DisabledException("Account has been suspended by an administrator");
        }
        if (user.getStatus() == UserStatus.INACTIVE) {
            log.warn("[AUDIT] LOGIN_REJECTED user={} account is INACTIVE", email);
            throw new DisabledException("Account is inactive");
        }

        // 3. Authenticate credentials
        try {
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, request.getPassword())
            );

            SecurityContextHolder.getContext().setAuthentication(authentication);

            // Reset failed counter & record successful login
            user.setFailedLoginAttempts(0);
            user.setLockoutUntil(null);
            user.setLastLoginAt(LocalDateTime.now());
            userRepository.save(user);

            UserDetails userDetails = (UserDetails) authentication.getPrincipal();
            String accessToken = jwtUtils.generateAccessToken(userDetails, user.getTokenVersion());
            String refreshToken = issueRefreshToken(user, userDetails, null);

            log.info("[AUDIT] LOGIN_SUCCESS user={} role={}", email, user.getRole());

            UUID memberProfileId = null;
            if (user.getRole() == Role.ROLE_MEMBER) {
                memberProfileId = memberProfileRepository.findByUserId(user.getId())
                        .map(MemberProfile::getId)
                        .orElse(null);
            }

            UserDto userDto = mapToUserDto(user, memberProfileId);

            return AuthResponse.builder()
                    .token(accessToken)
                    .refreshToken(refreshToken)
                    .expiresIn(jwtUtils.getAccessExpirationMs())
                    .user(userDto)
                    .build();

        } catch (BadCredentialsException e) {
            int attempts = user.getFailedLoginAttempts() + 1;
            user.setFailedLoginAttempts(attempts);
            if (attempts >= maxFailedAttempts) {
                user.setLockoutUntil(LocalDateTime.now().plusMinutes(lockoutDurationMinutes));
                auditService.log("ACCOUNT_LOCKED", "USER", user.getId().toString(),
                        "Account locked due to " + attempts + " consecutive failed attempts", email, user.getRole().name());
                log.warn("[AUDIT] ACCOUNT_LOCKED user={} failed_attempts={}", email, attempts);
            }
            userRepository.save(user);
            log.warn("[AUDIT] LOGIN_FAILED user={} bad_credentials failed_attempts={}", email, attempts);
            throw new BadCredentialsException("Invalid email or password");
        }
    }

    @Transactional
    public UserDto register(RegisterRequest request) {
        if (userRepository.count() == 0) {
            throw new IllegalStateException("System initialization required. Master Administrator must be created via bootstrap first.");
        }

        String email = request.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("Email is already registered: " + email);
        }

        // HARDENED SECURITY: Public self-registration ALWAYS creates ROLE_MEMBER.
        // Role escalations through registration parameters are completely eliminated.
        Role assignedRole = Role.ROLE_MEMBER;

        User user = User.builder()
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .firstName(request.getFirstName().trim())
                .lastName(request.getLastName().trim())
                .phone(request.getPhone())
                .role(assignedRole)
                .status(UserStatus.ACTIVE)
                .emailVerified(false)
                .tokenVersion(1L)
                .failedLoginAttempts(0)
                .build();

        User saved = userRepository.save(user);

        // Provision member profile
        String memberCode = String.format("GYM-%s", UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        MemberProfile profile = MemberProfile.builder()
                .user(saved)
                .memberCode(memberCode)
                .build();
        MemberProfile savedProfile = memberProfileRepository.save(profile);

        // Generate email verification token
        String verifyToken = UUID.randomUUID().toString();
        VerificationToken token = VerificationToken.builder()
                .token(verifyToken)
                .tokenType(TokenType.EMAIL_VERIFICATION)
                .user(saved)
                .expiresAt(LocalDateTime.now().plusHours(24))
                .build();
        verificationTokenRepository.save(token);

        emailService.sendEmailVerification(email, verifyToken);

        auditService.log("MEMBER_REGISTERED", "USER", saved.getId().toString(),
                "New member self-registered: " + email, email, assignedRole.name());

        return mapToUserDto(saved, savedProfile.getId());
    }

    @Transactional(readOnly = true)
    public InvitationDetailsResponse getInvitationDetails(String token) {
        if (token == null || token.isBlank()) {
            return InvitationDetailsResponse.builder()
                    .valid(false)
                    .message("Invitation token is required.")
                    .build();
        }

        Optional<StaffInvitation> opt = staffInvitationRepository.findByToken(token.trim());
        if (opt.isEmpty()) {
            return InvitationDetailsResponse.builder()
                    .valid(false)
                    .message("Invitation token not found.")
                    .build();
        }

        StaffInvitation invitation = opt.get();
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            return InvitationDetailsResponse.builder()
                    .valid(false)
                    .message("This invitation is no longer valid (Status: " + invitation.getStatus() + ").")
                    .build();
        }

        if (invitation.isExpired()) {
            return InvitationDetailsResponse.builder()
                    .valid(false)
                    .message("This invitation has expired. Please contact an administrator to resend.")
                    .build();
        }

        return InvitationDetailsResponse.builder()
                .email(invitation.getEmail())
                .firstName(invitation.getFirstName())
                .lastName(invitation.getLastName())
                .role(invitation.getRole())
                .expiresAt(invitation.getExpiresAt())
                .valid(true)
                .message("Valid invitation")
                .build();
    }

    @Transactional
    public AuthResponse acceptInvitation(AcceptInvitationRequest request) {
        StaffInvitation invitation = staffInvitationRepository.findByToken(request.getToken().trim())
                .orElseThrow(() -> new IllegalArgumentException("Invalid invitation token."));

        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new IllegalStateException("Invitation is no longer active (Status: " + invitation.getStatus() + ").");
        }

        if (invitation.isExpired()) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            staffInvitationRepository.save(invitation);
            throw new IllegalStateException("Invitation has expired. Please request a new invitation.");
        }

        String email = invitation.getEmail();
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("A user account with this email is already registered.");
        }

        String firstName = request.getFirstName() != null && !request.getFirstName().isBlank()
                ? request.getFirstName().trim()
                : invitation.getFirstName();
        String lastName = request.getLastName() != null && !request.getLastName().isBlank()
                ? request.getLastName().trim()
                : invitation.getLastName();

        User staffUser = User.builder()
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .firstName(firstName)
                .lastName(lastName)
                .phone(request.getPhone())
                .role(invitation.getRole())
                .status(UserStatus.ACTIVE)
                .emailVerified(true) // Staff invited by administrator are pre-verified
                .tokenVersion(1L)
                .failedLoginAttempts(0)
                .build();

        User saved = userRepository.save(staffUser);

        invitation.setStatus(InvitationStatus.ACCEPTED);
        invitation.setAcceptedAt(LocalDateTime.now());
        staffInvitationRepository.save(invitation);

        auditService.log("STAFF_INVITATION_ACCEPTED", "USER", saved.getId().toString(),
                String.format("Staff account activated for %s with role %s", email, saved.getRole()),
                email, saved.getRole().name());

        UserDetails userDetails = userDetailsService.loadUserByUsername(email);
        String accessToken = jwtUtils.generateAccessToken(userDetails, saved.getTokenVersion());
        String refreshToken = issueRefreshToken(saved, userDetails, null);

        UserDto userDto = mapToUserDto(saved, null);

        return AuthResponse.builder()
                .token(accessToken)
                .refreshToken(refreshToken)
                .expiresIn(jwtUtils.getAccessExpirationMs())
                .user(userDto)
                .build();
    }

    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        Optional<User> userOpt = userRepository.findByEmail(email);

        if (userOpt.isPresent()) {
            User user = userOpt.get();
            if (user.getStatus() == UserStatus.ACTIVE) {
                // Invalidate prior unused password reset tokens
                verificationTokenRepository.findByUserAndTokenTypeOrderByCreatedAtDesc(user, TokenType.PASSWORD_RESET)
                        .forEach(t -> {
                            if (t.getUsedAt() == null) {
                                t.setUsedAt(LocalDateTime.now());
                                verificationTokenRepository.save(t);
                            }
                        });

                String resetToken = UUID.randomUUID().toString();
                VerificationToken token = VerificationToken.builder()
                        .token(resetToken)
                        .tokenType(TokenType.PASSWORD_RESET)
                        .user(user)
                        .expiresAt(LocalDateTime.now().plusHours(1)) // 1 hour expiration
                        .build();
                verificationTokenRepository.save(token);

                emailService.sendPasswordResetEmail(email, resetToken);

                auditService.log("PASSWORD_RESET_REQUESTED", "USER", user.getId().toString(),
                        "Password reset link requested for " + email, email, user.getRole().name());
            }
        }
        // Always log and return success to avoid leaking whether user email exists
        log.info("[AUTH] Password reset requested for email: {}", email);
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        VerificationToken token = verificationTokenRepository
                .findByTokenAndTokenType(request.getToken().trim(), TokenType.PASSWORD_RESET)
                .orElseThrow(() -> new BadCredentialsException("Invalid or expired password reset token."));

        if (token.isUsed() || token.isExpired()) {
            throw new BadCredentialsException("Password reset token is no longer valid or has expired.");
        }

        User user = token.getUser();
        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1); // Invalidate all prior sessions
        user.setFailedLoginAttempts(0);
        user.setLockoutUntil(null);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user, RefreshTokenService.REASON_CREDENTIALS_CHANGED);

        token.setUsedAt(LocalDateTime.now());
        verificationTokenRepository.save(token);

        auditService.log("PASSWORD_RESET_COMPLETED", "USER", user.getId().toString(),
                "Password successfully reset via token", user.getEmail(), user.getRole().name());
        log.info("[AUTH] Password successfully reset for user: {}", user.getEmail());
    }

    @Transactional
    public void verifyEmail(VerifyEmailRequest request) {
        VerificationToken token = verificationTokenRepository
                .findByTokenAndTokenType(request.getToken().trim(), TokenType.EMAIL_VERIFICATION)
                .orElseThrow(() -> new IllegalArgumentException("Invalid email verification token."));

        if (token.isUsed() || token.isExpired()) {
            throw new IllegalArgumentException("Verification token has expired or has already been used.");
        }

        User user = token.getUser();
        user.setEmailVerified(true);
        userRepository.save(user);

        token.setUsedAt(LocalDateTime.now());
        verificationTokenRepository.save(token);

        auditService.log("EMAIL_VERIFIED", "USER", user.getId().toString(),
                "Email address successfully verified", user.getEmail(), user.getRole().name());
        log.info("[AUTH] Email successfully verified for user: {}", user.getEmail());
    }

    @Transactional
    public void resendVerification(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        String normalizedEmail = email.trim().toLowerCase();
        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail);

        // Silently ignore unknown or already-verified accounts so this public endpoint
        // cannot be used to discover which emails are registered.
        if (userOpt.isEmpty() || userOpt.get().isEmailVerified()) {
            log.info("[AUTH] Verification resend ignored (unknown or already verified account)");
            return;
        }
        User user = userOpt.get();

        String verifyToken = UUID.randomUUID().toString();
        VerificationToken token = VerificationToken.builder()
                .token(verifyToken)
                .tokenType(TokenType.EMAIL_VERIFICATION)
                .user(user)
                .expiresAt(LocalDateTime.now().plusHours(24))
                .build();
        verificationTokenRepository.save(token);

        emailService.sendEmailVerification(normalizedEmail, verifyToken);
    }

    @Transactional
    public UserDto registerStaff(StaffRegistrationRequest request, String callerEmail) {
        User caller = userRepository.findByEmail(callerEmail != null ? callerEmail.trim().toLowerCase() : "")
                .orElseThrow(() -> new AccessDeniedException("Caller account not found"));
        assertCanGrantStaffRole(caller, request.getRole());

        String email = request.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("Email is already registered: " + email);
        }

        User user = User.builder()
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .firstName(request.getFirstName().trim())
                .lastName(request.getLastName().trim())
                .phone(request.getPhone())
                .role(request.getRole())
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .tokenVersion(1L)
                .failedLoginAttempts(0)
                .build();

        User saved = userRepository.save(user);

        auditService.log("STAFF_CREATED_DIRECT", "USER", saved.getId().toString(),
                "Direct staff creation for " + email + " as " + saved.getRole(),
                caller.getEmail(), caller.getRole().name());

        return mapToUserDto(saved, null);
    }

    /**
     * Exchanges a refresh token for a new access/refresh pair. The presented token is
     * consumed (rotation); replaying an old token revokes every session for the user.
     */
    @Transactional(noRollbackFor = {BadCredentialsException.class, DisabledException.class})
    public RefreshTokenResponse refreshToken(RefreshTokenRequest request) {
        String refreshToken = request != null ? request.getRefreshToken() : null;
        if (refreshToken == null || refreshToken.isBlank()
                || !jwtUtils.validateTokenType(refreshToken, JwtUtils.TOKEN_TYPE_REFRESH)) {
            throw new BadCredentialsException("Invalid or expired refresh token");
        }

        String username = jwtUtils.getUsernameFromJwtToken(refreshToken);
        User user = userRepository.findByEmail(username)
                .orElseThrow(() -> new BadCredentialsException("Invalid or expired refresh token"));

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new DisabledException("User account is not active");
        }

        Long tokenVersion = jwtUtils.getTokenVersion(refreshToken);
        if (tokenVersion == null || tokenVersion != user.getTokenVersion()) {
            log.warn("[AUDIT] REFRESH_TOKEN_REJECTED user={} token_version_mismatch", username);
            throw new BadCredentialsException("Refresh token has been revoked or superseded");
        }

        RefreshToken consumed = refreshTokenService.consume(refreshToken);

        UserDetails userDetails = userDetailsService.loadUserByUsername(username);
        String newAccessToken = jwtUtils.generateAccessToken(userDetails, user.getTokenVersion());
        String newRefreshToken = issueRefreshToken(user, userDetails, consumed.getFamilyId());
        refreshTokenService.linkSuccessor(consumed, newRefreshToken);

        log.info("[AUDIT] TOKEN_REFRESH_SUCCESS user={}", username);

        return RefreshTokenResponse.builder()
                .token(newAccessToken)
                .refreshToken(newRefreshToken)
                .expiresIn(jwtUtils.getAccessExpirationMs())
                .build();
    }

    @Transactional
    public void logout(String email) {
        if (email == null) return;
        String normalizedEmail = email.trim().toLowerCase();
        userRepository.findByEmail(normalizedEmail).ifPresent(user -> {
            user.setTokenVersion(user.getTokenVersion() + 1);
            userRepository.save(user);
            refreshTokenService.revokeAllForUser(user, RefreshTokenService.REASON_LOGOUT);
            auditService.log("USER_LOGOUT", "USER", user.getId().toString(),
                    "User logged out, session invalidated", normalizedEmail, user.getRole().name());
            log.info("[AUDIT] LOGOUT_SUCCESS user={} session_invalidated_version={}", normalizedEmail, user.getTokenVersion());
        });
    }

    @Transactional
    public void changePassword(String email, ChangePasswordRequest request) {
        String normalizedEmail = email.trim().toLowerCase();
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new BadCredentialsException("User not found"));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
            log.warn("[AUDIT] PASSWORD_CHANGE_FAILED user={} current_password_mismatch", normalizedEmail);
            throw new BadCredentialsException("Current password does not match");
        }

        if (passwordEncoder.matches(request.getNewPassword(), user.getPassword())) {
            throw new IllegalArgumentException("New password must be different from current password");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
        refreshTokenService.revokeAllForUser(user, RefreshTokenService.REASON_CREDENTIALS_CHANGED);

        auditService.log("PASSWORD_CHANGED", "USER", user.getId().toString(),
                "User changed their password", normalizedEmail, user.getRole().name());
        log.info("[AUDIT] PASSWORD_CHANGED_SUCCESS user={} token_version_updated={}", normalizedEmail, user.getTokenVersion());
    }

    @Transactional(readOnly = true)
    public UserDto getCurrentUser(String email) {
        String normalizedEmail = email != null ? email.trim().toLowerCase() : "";
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + normalizedEmail));

        UUID memberProfileId = null;
        if (user.getRole() == Role.ROLE_MEMBER) {
            memberProfileId = memberProfileRepository.findByUserId(user.getId())
                    .map(MemberProfile::getId)
                    .orElse(null);
        }

        return mapToUserDto(user, memberProfileId);
    }

    /**
     * Role-grant policy shared with staff invitations: nobody can mint a SUPER_ADMIN,
     * only a SUPER_ADMIN can create ADMINs, and members are never created here.
     */
    private void assertCanGrantStaffRole(User caller, Role requestedRole) {
        if (requestedRole == null) {
            throw new IllegalArgumentException("Role is required");
        }
        if (requestedRole == Role.ROLE_SUPER_ADMIN) {
            log.warn("[SECURITY] PRIVILEGE_ESCALATION_BLOCKED caller={} attempted to create SUPER_ADMIN", caller.getEmail());
            throw new AccessDeniedException("Super Administrator accounts cannot be created through this endpoint.");
        }
        if (requestedRole == Role.ROLE_ADMIN && caller.getRole() != Role.ROLE_SUPER_ADMIN) {
            log.warn("[SECURITY] PRIVILEGE_ESCALATION_BLOCKED caller={} role={} attempted to create ADMIN", caller.getEmail(), caller.getRole());
            throw new AccessDeniedException("Only Super Administrators can create Administrator accounts.");
        }
        if (requestedRole == Role.ROLE_MEMBER) {
            throw new IllegalArgumentException("Use member registration to create member accounts.");
        }
    }

    private String issueRefreshToken(User user, UserDetails userDetails, UUID familyId) {
        RefreshTokenService.IssuedToken issued = refreshTokenService.issue(user, userDetails, familyId);
        return issued != null ? issued.token() : null;
    }

    private void equalizeTiming(String rawPassword) {
        String hash = timingEqualizerHash;
        if (hash == null) {
            hash = passwordEncoder.encode(UUID.randomUUID().toString());
            timingEqualizerHash = hash;
        }
        passwordEncoder.matches(rawPassword != null ? rawPassword : "", hash);
    }

    private UserDto mapToUserDto(User user, UUID memberProfileId) {
        return UserDto.builder()
                .id(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .role(user.getRole())
                .status(user.getStatus())
                .emailVerified(user.isEmailVerified())
                .avatarUrl(user.getAvatarUrl())
                .memberProfileId(memberProfileId)
                .build();
    }
}
