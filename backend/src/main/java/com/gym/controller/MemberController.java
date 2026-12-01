package com.gym.controller;

import com.gym.dto.MemberDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.service.MemberService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<PagedResponse<MemberDetailResponse>> getMembers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(memberService.getMembersPaged(page, size, search, status));
    }

    @GetMapping("/all")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<List<MemberDetailResponse>> getAllMembers() {
        return ResponseEntity.ok(memberService.getAllMembers());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN') or @resourceSecurity.canAccessMember(authentication, #id)")
    public ResponseEntity<MemberDetailResponse> getMemberById(@PathVariable UUID id) {
        return ResponseEntity.ok(memberService.getMemberById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<MemberDetailResponse> createMember(@Valid @RequestBody CreateMemberRequest request) {
        return ResponseEntity.ok(memberService.createMember(request));
    }

    @PatchMapping("/{id}/trainer")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<MemberDetailResponse> assignTrainer(@PathVariable UUID id, @RequestParam UUID trainerId) {
        return ResponseEntity.ok(memberService.assignTrainer(id, trainerId));
    }

    @GetMapping("/my/qr-pass")
    @PreAuthorize("hasRole('MEMBER')")
    public ResponseEntity<QrPassResponse> getMyQrPass(@AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(memberService.getMyQrPass(userDetails.getUsername()));
    }

    @GetMapping("/my/waiver")
    @PreAuthorize("hasRole('MEMBER')")
    public ResponseEntity<WaiverStatusResponse> getMyWaiverStatus(@AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(memberService.getMyWaiverStatus(userDetails.getUsername()));
    }

    @PostMapping("/my/waiver")
    @PreAuthorize("hasRole('MEMBER')")
    public ResponseEntity<WaiverStatusResponse> signMyWaiver(
            @Valid @RequestBody SignWaiverRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(memberService.signMyWaiver(userDetails.getUsername(), request));
    }

    @PatchMapping("/my/profile")
    @PreAuthorize("hasRole('MEMBER')")
    public ResponseEntity<MemberDetailResponse> updateMyProfile(
            @Valid @RequestBody UpdateMyProfileRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(memberService.updateMyProfile(userDetails.getUsername(), request));
    }
}
