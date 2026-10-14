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

    @Transactional(readOnly = true)
    public List<StaffResponse> getAllStaff() {
        return userRepository.findByRoleIn(List.of(Role.ROLE_SUPER_ADMIN, Role.ROLE_ADMIN, Role.ROLE_TRAINER)).stream()
                .map(this::mapToStaffResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public StaffInvitationResponse inviteStaff(InviteStaffRequest request, String callerEmail) {
        User caller = userRepository.findByEmail(callerEmail)
                .orElseThrow(() -> new AccessDeniedException("Caller not found"));

        // Access control: Only SUPER_ADMIN can invite ADMINs. ADMIN can only invite TRAINERs.
        if (request.getRole() == Role.ROLE_SUPER_ADMIN) {
            throw new IllegalArgumentException("Cannot invite ROLE_SUPER_ADMIN directly.");
        }
        if (request.getRole() == Role.ROLE_ADMIN && caller.getRole() != Role.ROLE_SUPER_ADMIN) {
            throw new AccessDeniedException("Only Super Admins can invite new Administrators.");
        }
        if (request.getRole() == Role.ROLE_MEMBER) {
            throw new IllegalArgumentException("Staff invitations are only for staff roles (ADMIN or TRAINER).");
        }

        String email = request.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("A user with email " + email + " is already registered.");
        }

        // Revoke any previous pending invitation for this email
        invitationRepository.findByEmailAndStatus(email, InvitationStatus.PENDING)
                .ifPresent(inv -> {
                    inv.setStatus(InvitationStatus.REVOKED);
                    invitationRepository.save(inv);
                });

        String token = UUID.randomUUID().toString();
        LocalDateTime expiresAt = LocalDateTime.now().plusHours(48);

        StaffInvitation invitation = StaffInvitation.builder()
                .email(email)
                .firstName(request.getFirstName().trim())
                .lastName(request.getLastName().trim())
                .role(request.getRole())
                .token(token)
                .status(InvitationStatus.PENDING)
                .invitedBy(caller)
                .expiresAt(expiresAt)
                .build();

        StaffInvitation saved = invitationRepository.save(invitation);

        emailService.sendStaffInvitation(email, request.getRole().name(), token);

        auditService.log("STAFF_INVITED", "STAFF_INVITATION", saved.getId().toString(),
                String.format("Invited %s %s (%s) as %s", saved.getFirstName(), saved.getLastName(), email, saved.getRole()),
                caller.getEmail(), caller.getRole().name());

        return mapToInvitationResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<StaffInvitationResponse> getAllInvitations() {
        return invitationRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::mapToInvitationResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public void revokeInvitation(UUID invitationId, String callerEmail) {
        StaffInvitation invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new IllegalArgumentException("Invitation not found"));

        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new IllegalStateException("Only PENDING invitations can be revoked.");
        }

        invitation.setStatus(InvitationStatus.REVOKED);
        invitationRepository.save(invitation);

        auditService.log("STAFF_INVITATION_REVOKED", "STAFF_INVITATION", invitationId.toString(),
                "Revoked invitation for " + invitation.getEmail());
    }

    @Transactional
    public StaffInvitationResponse resendInvitation(UUID invitationId, String callerEmail) {
        StaffInvitation invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new IllegalArgumentException("Invitation not found"));

        String newToken = UUID.randomUUID().toString();
        invitation.setToken(newToken);
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiresAt(LocalDateTime.now().plusHours(48));

        StaffInvitation saved = invitationRepository.save(invitation);

        emailService.sendStaffInvitation(saved.getEmail(), saved.getRole().name(), newToken);

        auditService.log("STAFF_INVITATION_RESENT", "STAFF_INVITATION", invitationId.toString(),
                "Resent invitation to " + saved.getEmail());

        return mapToInvitationResponse(saved);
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

        UserStatus oldStatus = target.getStatus();
        target.setStatus(newStatus);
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

