package com.gym.service;

import com.gym.dto.StaffDTOs.*;
import com.gym.entity.InvitationStatus;
import com.gym.entity.Role;
import com.gym.entity.StaffInvitation;
import com.gym.entity.User;
import com.gym.entity.UserStatus;
import com.gym.repository.StaffInvitationRepository;
import com.gym.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class StaffService {

    private final UserRepository userRepository;
    private final StaffInvitationRepository invitationRepository;
    private final EmailService emailService;
    private final AuditService auditService;

    @Value("${app.auth.staff-invitation-expiry-hours:48}")
    private int staffInvitationExpiryHours = 48;

    @Transactional(readOnly = true)
    public List<StaffResponse> getAllStaff() {
        return userRepository.findByRoleIn(List.of(Role.ROLE_SUPER_ADMIN, Role.ROLE_ADMIN, Role.ROLE_TRAINER)).stream()
                .map(this::mapToStaffResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public StaffInvitationResponse inviteStaff(InviteStaffRequest request, String callerEmail) {
        throw new IllegalStateException("Staff invitations are disabled. All users must create an account and sign in through the normal login page.");
    }

    @Transactional(readOnly = true)
    public List<StaffInvitationResponse> getAllInvitations() {
        return List.of();
    }

    @Transactional
    public void revokeInvitation(UUID invitationId, String callerEmail) {
        throw new IllegalStateException("Staff invitations are disabled. All users must create an account and sign in through the normal login page.");
    }

    @Transactional
    public StaffInvitationResponse resendInvitation(UUID invitationId, String callerEmail) {
        throw new IllegalStateException("Staff invitations are disabled. All users must create an account and sign in through the normal login page.");
    }

    @Transactional
    public StaffResponse updateStaffRole(UUID staffId, Role newRole, String callerEmail) {
        User caller = userRepository.findByEmail(callerEmail)
                .orElseThrow(() -> new AccessDeniedException("Caller not found"));

        if (caller.getRole() != Role.ROLE_SUPER_ADMIN) {
            throw new AccessDeniedException("Only Super Admins can modify staff roles.");
        }

        User target = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Staff user not found"));

        if (target.getId().equals(caller.getId()) && newRole != Role.ROLE_SUPER_ADMIN) {
            throw new IllegalArgumentException("Super Admin cannot demote their own account.");
        }

        Role oldRole = target.getRole();
        target.setRole(newRole);
        target.setTokenVersion(target.getTokenVersion() + 1); // Invalidate tokens
        User saved = userRepository.save(target);

        auditService.log("STAFF_ROLE_CHANGED", "USER", saved.getId().toString(),
                String.format("Changed role of %s from %s to %s", saved.getEmail(), oldRole, newRole),
                caller.getEmail(), caller.getRole().name());

        return mapToStaffResponse(saved);
    }

    @Transactional
    public StaffResponse authorizeStaff(UUID staffId, String callerEmail) {
        User caller = userRepository.findByEmail(callerEmail)
                .orElseThrow(() -> new AccessDeniedException("Caller not found"));

        User target = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Staff user not found"));

        if (target.getRole() == Role.ROLE_SUPER_ADMIN) {
            throw new AccessDeniedException("Super Admin account cannot be modified.");
        }

        // Strict separation of authorization duties:
        // - Super Admin ONLY authorizes Admin / Front Office (ROLE_ADMIN) accounts.
        // - Admin / Front Office ONLY authorizes Trainer (ROLE_TRAINER) accounts.
        if (target.getRole() == Role.ROLE_ADMIN) {
            if (caller.getRole() != Role.ROLE_SUPER_ADMIN) {
                throw new AccessDeniedException("Only the Super Administrator can authorize Admin / Front Office accounts.");
            }
        } else if (target.getRole() == Role.ROLE_TRAINER) {
            if (caller.getRole() != Role.ROLE_ADMIN) {
                throw new AccessDeniedException("Only the Admin / Front Office can authorize Trainer accounts. The Super Administrator only authorizes Admin / Front Office accounts.");
            }
        } else {
            throw new IllegalArgumentException("Only pending Admin / Front Office or Trainer accounts require authorization.");
        }

        UserStatus previousStatus = target.getStatus();
        target.setStatus(UserStatus.ACTIVE);
        target.setEmailVerified(true);
        User saved = userRepository.save(target);

        auditService.log("STAFF_AUTHORIZED", "USER", saved.getId().toString(),
                String.format("Authorized %s account for %s (%s -> ACTIVE) by %s (%s)",
                        saved.getRole(), saved.getEmail(), previousStatus, caller.getEmail(), caller.getRole()),
                caller.getEmail(), caller.getRole().name());

        return mapToStaffResponse(saved);
    }

    @Transactional
    public StaffResponse updateStaffStatus(UUID staffId, UserStatus newStatus, String callerEmail) {
        User caller = userRepository.findByEmail(callerEmail)
                .orElseThrow(() -> new AccessDeniedException("Caller not found"));

        User target = userRepository.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Staff user not found"));

        if (target.getId().equals(caller.getId())) {
            throw new IllegalArgumentException("Cannot modify status of your own account.");
        }

        if (target.getRole() == Role.ROLE_SUPER_ADMIN) {
            throw new AccessDeniedException("Super Admin account status cannot be modified.");
        }

        if (target.getRole() == Role.ROLE_ADMIN && caller.getRole() != Role.ROLE_SUPER_ADMIN) {
            throw new AccessDeniedException("Only the Super Administrator can authorize or modify Admin / Front Office accounts.");
        }
        if (target.getRole() == Role.ROLE_TRAINER && caller.getRole() != Role.ROLE_ADMIN) {
            throw new AccessDeniedException("Only the Admin / Front Office can authorize or modify Trainer accounts.");
        }

        UserStatus oldStatus = target.getStatus();
        target.setStatus(newStatus);
        if (newStatus == UserStatus.ACTIVE) {
            target.setEmailVerified(true);
        }
        if (newStatus == UserStatus.SUSPENDED) {
            target.setTokenVersion(target.getTokenVersion() + 1);
        }
        User saved = userRepository.save(target);

        auditService.log("STAFF_STATUS_CHANGED", "USER", saved.getId().toString(),
                String.format("Changed status of %s from %s to %s", saved.getEmail(), oldStatus, newStatus),
                caller.getEmail(), caller.getRole().name());

        return mapToStaffResponse(saved);
    }

    private StaffResponse mapToStaffResponse(User user) {
        return StaffResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .role(user.getRole())
                .status(user.getStatus())
                .lastLoginAt(user.getLastLoginAt())
                .createdAt(user.getCreatedAt())
                .build();
    }

    private StaffInvitationResponse mapToInvitationResponse(StaffInvitation inv) {
        return StaffInvitationResponse.builder()
                .id(inv.getId())
                .email(inv.getEmail())
                .firstName(inv.getFirstName())
                .lastName(inv.getLastName())
                .role(inv.getRole())
                .token(inv.getToken())
                .status(inv.getStatus())
                .invitedByName(inv.getInvitedBy() != null ? inv.getInvitedBy().getFullName() : "System")
                .invitedByEmail(inv.getInvitedBy() != null ? inv.getInvitedBy().getEmail() : "system")
                .expiresAt(inv.getExpiresAt())
                .createdAt(inv.getCreatedAt())
                .build();
    }
}

