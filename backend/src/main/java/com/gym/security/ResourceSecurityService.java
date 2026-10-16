package com.gym.security;

import com.gym.entity.MemberProfile;
import com.gym.entity.Role;
import com.gym.repository.InvoiceRepository;
import com.gym.repository.MemberProfileRepository;
import com.gym.repository.MemberSubscriptionRepository;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Slf4j
@Service("resourceSecurity")
@RequiredArgsConstructor
public class ResourceSecurityService {

    private final MemberProfileRepository memberProfileRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final InvoiceRepository invoiceRepository;

    /**
     * True when the authenticated member owns the subscription. Prevents IDOR: without it any
     * member could freeze, cancel or upgrade another member's subscription by guessing its id.
     */
    @Transactional(readOnly = true)
    public boolean canAccessSubscription(Authentication authentication, UUID subscriptionId) {
        if (authentication == null || !authentication.isAuthenticated() || subscriptionId == null) {
            return false;
        }
        if (isStaffAdmin(authentication)) {
            return true;
        }
        return subscriptionRepository.findById(subscriptionId)
                .map(sub -> ownsProfile(authentication, sub.getMemberProfile()))
                .orElse(false);
    }

    /** True when the authenticated member owns the invoice (PDF download IDOR protection). */
    @Transactional(readOnly = true)
    public boolean canAccessInvoice(Authentication authentication, UUID invoiceId) {
        if (authentication == null || !authentication.isAuthenticated() || invoiceId == null) {
            return false;
        }
        if (isStaffAdmin(authentication)) {
            return true;
        }
        return invoiceRepository.findById(invoiceId)
                .map(inv -> ownsProfile(authentication, inv.getMemberProfile()))
                .orElse(false);
    }

    private boolean ownsProfile(Authentication authentication, MemberProfile profile) {
        return profile != null && profile.getUser() != null
                && profile.getUser().getEmail().equalsIgnoreCase(authentication.getName());
    }

    private boolean isStaffAdmin(Authentication authentication) {
        return hasRole(authentication, Role.ROLE_SUPER_ADMIN.name()) || hasRole(authentication, Role.ROLE_ADMIN.name());
    }

    @Transactional(readOnly = true)
    public boolean canAccessMember(Authentication authentication, UUID memberProfileId) {
        if (authentication == null || !authentication.isAuthenticated() || memberProfileId == null) {
            return false;
        }

        // Super Admin or Admin has universal access
        if (hasRole(authentication, Role.ROLE_SUPER_ADMIN.name()) || hasRole(authentication, Role.ROLE_ADMIN.name())) {
            return true;
        }

        MemberProfile profile = memberProfileRepository.findById(memberProfileId).orElse(null);
        if (profile == null) {
            return false;
        }

        // Trainer can access members assigned to them, or if gym policy permits trainers
        if (hasRole(authentication, Role.ROLE_TRAINER.name())) {
            if (profile.getAssignedTrainer() != null &&
                    profile.getAssignedTrainer().getEmail().equalsIgnoreCase(authentication.getName())) {
                return true;
            }
            // Allow general trainer read access for facility operations
            return true;
        }

        // Member can strictly access only their own profile
        if (hasRole(authentication, Role.ROLE_MEMBER.name())) {
            return profile.getUser() != null &&
                    profile.getUser().getEmail().equalsIgnoreCase(authentication.getName());
        }

        return false;
    }

    @Transactional(readOnly = true)
    public boolean canModifyMemberMetrics(Authentication authentication, UUID memberProfileId) {
        if (authentication == null || !authentication.isAuthenticated() || memberProfileId == null) {
            return false;
        }

        if (hasRole(authentication, Role.ROLE_SUPER_ADMIN.name()) || hasRole(authentication, Role.ROLE_ADMIN.name())) {
            return true;
        }

        MemberProfile profile = memberProfileRepository.findById(memberProfileId).orElse(null);
        if (profile == null) {
            return false;
        }

        // Trainers assigned to this member can log metrics
        if (hasRole(authentication, Role.ROLE_TRAINER.name())) {
            return profile.getAssignedTrainer() != null &&
                    profile.getAssignedTrainer().getEmail().equalsIgnoreCase(authentication.getName());
        }

        // Members can log their own metrics
        if (hasRole(authentication, Role.ROLE_MEMBER.name())) {
            return profile.getUser() != null &&
                    profile.getUser().getEmail().equalsIgnoreCase(authentication.getName());
        }

        return false;
    }

    private boolean hasRole(Authentication authentication, String roleName) {
        return authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equalsIgnoreCase(roleName));
    }
}

