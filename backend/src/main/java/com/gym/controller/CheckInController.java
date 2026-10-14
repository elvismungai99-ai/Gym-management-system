package com.gym.controller;

import com.gym.dto.CheckInDTOs.*;
import com.gym.service.CheckInService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<CheckInResponse> processCheckIn(@Valid @RequestBody CheckInRequest request,
                                                         @AuthenticationPrincipal UserDetails userDetails) {
        String staffEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(checkInService.processCheckIn(request, staffEmail));
    }

    @GetMapping("/today")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<List<CheckInResponse>> getTodayCheckIns() {
        return ResponseEntity.ok(checkInService.getTodayCheckIns());
    }
}
