package com.gym.security;

import com.gym.entity.MemberProfile;
import com.gym.entity.Role;
import com.gym.repository.MemberProfileRepository;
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

