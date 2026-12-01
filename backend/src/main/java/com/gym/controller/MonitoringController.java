package com.gym.controller;

import com.gym.dto.MonitoringDTOs.*;
import com.gym.service.MonitoringService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/monitoring")
@RequiredArgsConstructor
public class MonitoringController {

    private final MonitoringService monitoringService;

    @PostMapping("/workout-logs")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN') or @resourceSecurity.canModifyMemberMetrics(authentication, #request.memberProfileId)")
    public ResponseEntity<WorkoutLogResponse> logWorkout(@Valid @RequestBody LogWorkoutRequest request) {
        return ResponseEntity.ok(monitoringService.logWorkout(request));
    }

    @GetMapping("/workout-logs/member/{memberProfileId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN') or @resourceSecurity.canAccessMember(authentication, #memberProfileId)")
    public ResponseEntity<List<WorkoutLogResponse>> getWorkoutLogs(@PathVariable UUID memberProfileId) {
        return ResponseEntity.ok(monitoringService.getWorkoutLogsByMemberId(memberProfileId));
    }

    @PostMapping("/body-metrics")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN') or @resourceSecurity.canModifyMemberMetrics(authentication, #request.memberProfileId)")
    public ResponseEntity<BodyMetricResponse> recordBodyMetric(@Valid @RequestBody BodyMetricRequest request) {
        return ResponseEntity.ok(monitoringService.recordBodyMetric(request));
    }

    @GetMapping("/body-metrics/member/{memberProfileId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN') or @resourceSecurity.canAccessMember(authentication, #memberProfileId)")
    public ResponseEntity<List<BodyMetricResponse>> getBodyMetrics(@PathVariable UUID memberProfileId) {
        return ResponseEntity.ok(monitoringService.getBodyMetricsByMemberId(memberProfileId));
    }

    @GetMapping("/workout-stats/member/{memberProfileId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN') or @resourceSecurity.canAccessMember(authentication, #memberProfileId)")
    public ResponseEntity<WorkoutStatsResponse> getWorkoutStats(@PathVariable UUID memberProfileId) {
        return ResponseEntity.ok(monitoringService.getWorkoutStats(memberProfileId));
    }
}
