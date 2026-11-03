package com.gym.controller;

import com.gym.dto.WorkoutDTOs.*;
import com.gym.entity.MuscleGroup;
import com.gym.service.WorkoutService;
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
@RequestMapping("/api/v1/workouts")
@RequiredArgsConstructor
public class WorkoutController {

    private final WorkoutService workoutService;

    @GetMapping("/exercises")
    public ResponseEntity<List<ExerciseDto>> getExercises(@RequestParam(value = "muscleGroup", required = false) MuscleGroup muscleGroup) {
        return ResponseEntity.ok(workoutService.getAllExercises(muscleGroup));
    }

    @PostMapping("/exercises")
    @PreAuthorize("hasRole('TRAINER')")
    public ResponseEntity<ExerciseDto> createExercise(@Valid @RequestBody ExerciseDto dto,
                                                      @AuthenticationPrincipal UserDetails userDetails) {
        String trainerEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(workoutService.createExercise(dto, trainerEmail));
    }

    @PostMapping("/routines")
    @PreAuthorize("hasRole('TRAINER')")
    public ResponseEntity<RoutineResponse> createRoutine(@Valid @RequestBody CreateRoutineRequest request,
                                                         @AuthenticationPrincipal UserDetails userDetails) {
        String trainerEmail = userDetails != null ? userDetails.getUsername() : null;
        return ResponseEntity.ok(workoutService.createRoutine(request, trainerEmail));
    }

    @GetMapping("/routines/member/{memberProfileId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'TRAINER') or @resourceSecurity.canAccessMember(authentication, #memberProfileId)")
    public ResponseEntity<List<RoutineResponse>> getMemberRoutines(@PathVariable UUID memberProfileId) {
        return ResponseEntity.ok(workoutService.getRoutinesByMemberId(memberProfileId));
    }
}
