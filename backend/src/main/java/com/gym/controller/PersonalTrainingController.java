package com.gym.controller;

import com.gym.dto.PagedResponse;
import com.gym.dto.PtDTOs.*;
import com.gym.entity.PtSessionStatus;
import com.gym.service.PersonalTrainingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/pt")
@RequiredArgsConstructor
public class PersonalTrainingController {

    private final PersonalTrainingService ptService;

    @PostMapping("/packages")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PtPackageResponse> createPackage(
            @Valid @RequestBody CreatePtPackageRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ptService.createPackage(request, userDetails.getUsername()));
    }

    @GetMapping("/packages")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PagedResponse<PtPackageResponse>> listPackages(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ptService.listAllPackages(page, size));
    }

    @GetMapping("/packages/my")
    @PreAuthorize("hasAnyRole('MEMBER', 'TRAINER')")
    public ResponseEntity<List<PtPackageResponse>> getMyPackages(@AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(ptService.getMyPackages(userDetails.getUsername()));
    }

    @PostMapping("/sessions")
    @PreAuthorize("hasAnyRole('MEMBER', 'TRAINER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<PtSessionResponse> scheduleSession(
            @Valid @RequestBody SchedulePtSessionRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ptService.scheduleSession(request, userDetails.getUsername()));
    }

    @GetMapping("/sessions/my")
    @PreAuthorize("hasAnyRole('MEMBER', 'TRAINER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<List<PtSessionResponse>> getMySessions(@AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(ptService.getMySessions(userDetails.getUsername()));
    }

    @PatchMapping("/sessions/{id}/status")
    @PreAuthorize("hasAnyRole('MEMBER', 'TRAINER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<PtSessionResponse> updateSessionStatus(
            @PathVariable UUID id,
            @RequestParam PtSessionStatus status,
            @AuthenticationPrincipal UserDetails userDetails) {
        return ResponseEntity.ok(ptService.updateSessionStatus(id, status, userDetails.getUsername()));
    }
}
