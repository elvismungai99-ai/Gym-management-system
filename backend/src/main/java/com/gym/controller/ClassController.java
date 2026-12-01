package com.gym.controller;

import com.gym.dto.ClassDTOs.*;
import com.gym.service.ClassService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/classes")
@RequiredArgsConstructor
public class ClassController {

    private final ClassService classService;

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER', 'MEMBER')")
    public ResponseEntity<List<GymClassResponse>> getAllClasses() {
        return ResponseEntity.ok(classService.getAllClasses());
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<GymClassResponse> createClass(@Valid @RequestBody CreateGymClassRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(classService.createClass(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<GymClassResponse> updateClass(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateGymClassRequest request) {
        return ResponseEntity.ok(classService.updateClass(id, request));
    }

    @GetMapping("/schedules")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER', 'MEMBER')")
    public ResponseEntity<List<ClassScheduleResponse>> getUpcomingSchedules(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            Authentication authentication
    ) {
        String email = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(classService.getUpcomingSchedules(from, to, email));
    }

    @PostMapping("/schedules")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<ClassScheduleResponse> createSchedule(@Valid @RequestBody CreateScheduleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(classService.createSchedule(request));
    }

    @PostMapping("/schedules/{id}/book")
    @PreAuthorize("hasRole('MEMBER')")
    public ResponseEntity<BookClassResponse> bookClass(@PathVariable UUID id, Authentication authentication) {
        return ResponseEntity.ok(classService.bookClass(id, authentication.getName()));
    }

    @PostMapping("/bookings/{id}/cancel")
    @PreAuthorize("hasAnyRole('MEMBER', 'ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<Void> cancelBooking(@PathVariable UUID id, Authentication authentication) {
        classService.cancelBooking(id, authentication.getName());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/my-bookings")
    @PreAuthorize("hasRole('MEMBER')")
    public ResponseEntity<List<ClassBookingResponse>> getMyBookings(Authentication authentication) {
        return ResponseEntity.ok(classService.getMyBookings(authentication.getName()));
    }

    @GetMapping("/schedules/{id}/roster")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<ClassRosterResponse> getScheduleRoster(@PathVariable UUID id) {
        return ResponseEntity.ok(classService.getScheduleRoster(id));
    }

    @PostMapping("/schedules/{id}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<Void> cancelSchedule(@PathVariable UUID id, Authentication authentication) {
        classService.cancelSchedule(id, authentication.getName());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/bookings/{id}/attendance")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER')")
    public ResponseEntity<AttendeeDTO> markAttendance(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "true") boolean attended,
            Authentication authentication) {
        return ResponseEntity.ok(classService.markBookingAttendance(id, attended, authentication.getName()));
    }
}

