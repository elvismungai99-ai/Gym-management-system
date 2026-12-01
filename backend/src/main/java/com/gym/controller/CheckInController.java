package com.gym.controller;

import com.gym.dto.CheckInDTOs.*;
import com.gym.service.CheckInService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/check-ins")
@RequiredArgsConstructor
public class CheckInController {

    private final CheckInService checkInService;

    @GetMapping("/search-member")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<List<MemberSearchResponse>> searchMembers(@RequestParam(value = "query", required = false) String query) {
        return ResponseEntity.ok(checkInService.searchMembers(query));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
    public ResponseEntity<CheckInResponse> processCheckIn(@Valid @RequestBody CheckInRequest request,
                                                         @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(checkInService.processCheckIn(request, staffEmail));
    }

    @PostMapping("/qr")
    @PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
    public ResponseEntity<CheckInResponse> checkInByQr(@Valid @RequestBody QrCheckInRequest request,
                                                       @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(checkInService.checkInByQr(request, staffEmail));
    }

    @PostMapping("/{id}/checkout")
    @PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
    public ResponseEntity<CheckInResponse> checkOut(@PathVariable UUID id,
                                                    @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(checkInService.checkOut(id, staffEmail));
    }

    @GetMapping("/active")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<List<CheckInResponse>> getActiveOnFloor() {
        return ResponseEntity.ok(checkInService.getActiveOnFloor());
    }

    @GetMapping("/today")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<List<CheckInResponse>> getTodayCheckIns() {
        return ResponseEntity.ok(checkInService.getTodayCheckIns());
    }

    @GetMapping("/register")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<AttendanceRegisterResponse> getAttendanceRegister(
            @RequestParam(value = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(checkInService.getAttendanceRegister(date));
    }

    @PostMapping("/trainers/{trainerId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TrainerRegisterEntry> clockInTrainer(
            @PathVariable UUID trainerId,
            @RequestBody(required = false) TrainerCheckInRequest request,
            @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        String notes = request != null ? request.getNotes() : null;
        return ResponseEntity.ok(checkInService.clockInTrainer(trainerId, notes, staffEmail));
    }

    @PostMapping("/trainers/{trainerId}/clock-out")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TrainerRegisterEntry> clockOutTrainer(
            @PathVariable UUID trainerId,
            @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(checkInService.clockOutTrainer(trainerId, staffEmail));
    }
}
