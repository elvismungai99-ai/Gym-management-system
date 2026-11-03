package com.gym.controller;

import com.gym.dto.StaffDTOs.*;
import com.gym.service.StaffService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/staff")
@RequiredArgsConstructor
public class StaffController {

    private final StaffService staffService;

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<List<StaffResponse>> getAllStaff() {
        return ResponseEntity.ok(staffService.getAllStaff());
    }

    @PostMapping("/invitations")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<StaffInvitationResponse> inviteStaff(
            @Valid @RequestBody InviteStaffRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(staffService.inviteStaff(request, userDetails.getUsername()));
    }

    @GetMapping("/invitations")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<List<StaffInvitationResponse>> getAllInvitations() {
        return ResponseEntity.ok(staffService.getAllInvitations());
    }

    @DeleteMapping("/invitations/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Map<String, String>> revokeInvitation(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetails userDetails) {
        staffService.revokeInvitation(id, userDetails.getUsername());
        return ResponseEntity.ok(Map.of("message", "Invitation revoked successfully"));
    }

    @PostMapping("/invitations/{id}/resend")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<StaffInvitationResponse> resendInvitation(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(staffService.resendInvitation(id, userDetails.getUsername()));
    }

    @PatchMapping("/{id}/role")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<StaffResponse> updateStaffRole(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStaffRoleRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(staffService.updateStaffRole(id, request.getRole(), userDetails.getUsername()));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<StaffResponse> updateStaffStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStaffStatusRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(staffService.updateStaffStatus(id, request.getStatus(), userDetails.getUsername()));
    }

    @PostMapping("/{id}/authorize")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<StaffResponse> authorizeStaff(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(staffService.authorizeStaff(id, userDetails.getUsername()));
    }
}

