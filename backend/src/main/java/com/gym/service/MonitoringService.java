package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.MonitoringDTOs.*;
import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MonitoringService {

    private final MemberProfileRepository memberProfileRepository;
    private final WorkoutRoutineRepository routineRepository;
    private final WorkoutLogRepository workoutLogRepository;
    private final ExerciseRepository exerciseRepository;
    private final BodyMetricRepository bodyMetricRepository;

    @Transactional
    public WorkoutLogResponse logWorkout(LogWorkoutRequest request) {
        MemberProfile profile = memberProfileRepository.findById(request.getMemberProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));

        WorkoutRoutine routine = null;
        if (request.getRoutineId() != null) {
            routine = routineRepository.findById(request.getRoutineId()).orElse(null);
        }

        WorkoutLog log = WorkoutLog.builder()
                .memberProfile(profile)
                .workoutRoutine(routine)
                .loggedDate(request.getLoggedDate())
                .durationMinutes(request.getDurationMinutes())
                .notes(request.getNotes())
                .build();

        if (request.getItems() != null) {
            for (WorkoutLogItemDto itemDto : request.getItems()) {
                Exercise exercise = exerciseRepository.findById(itemDto.getExerciseId())
                        .orElseThrow(() -> new ResourceNotFoundException("Exercise not found"));

                WorkoutLogItem item = WorkoutLogItem.builder()
                        .exercise(exercise)
                        .setNumber(itemDto.getSetNumber())
                        .completedReps(itemDto.getCompletedReps())
                        .actualWeightKg(itemDto.getActualWeightKg())
                        .build();
                log.addItem(item);
            }
        }

        WorkoutLog saved = workoutLogRepository.save(log);
        return mapToWorkoutLogResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<WorkoutLogResponse> getWorkoutLogsByMemberId(UUID memberProfileId) {
        return workoutLogRepository.findByMemberProfileIdOrderByLoggedDateDesc(memberProfileId).stream()
                .map(this::mapToWorkoutLogResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public BodyMetricResponse recordBodyMetric(BodyMetricRequest request) {
        MemberProfile profile = memberProfileRepository.findById(request.getMemberProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));

        BodyMetric metric = BodyMetric.builder()
                .memberProfile(profile)
                .recordedDate(request.getRecordedDate())
                .weightKg(request.getWeightKg())
                .bodyFatPercentage(request.getBodyFatPercentage())
                .chestCm(request.getChestCm())
                .waistCm(request.getWaistCm())
                .hipsCm(request.getHipsCm())
                .armsCm(request.getArmsCm())
                .notes(request.getNotes())
                .build();

        BodyMetric saved = bodyMetricRepository.save(metric);
        return mapToBodyMetricResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<BodyMetricResponse> getBodyMetricsByMemberId(UUID memberProfileId) {
        return bodyMetricRepository.findByMemberProfileIdOrderByRecordedDateAsc(memberProfileId).stream()
                .map(this::mapToBodyMetricResponse)
                .collect(Collectors.toList());
    }

    private WorkoutLogResponse mapToWorkoutLogResponse(WorkoutLog log) {
        List<WorkoutLogItemDto> items = log.getItems().stream()
                .map(i -> WorkoutLogItemDto.builder()
                        .exerciseId(i.getExercise().getId())
                        .exerciseName(i.getExercise().getName())
                        .setNumber(i.getSetNumber())
                        .completedReps(i.getCompletedReps())
                        .actualWeightKg(i.getActualWeightKg())
                        .build())
                .collect(Collectors.toList());

        return WorkoutLogResponse.builder()
                .id(log.getId())
                .memberProfileId(log.getMemberProfile().getId())
                .routineId(log.getWorkoutRoutine() != null ? log.getWorkoutRoutine().getId() : null)
                .routineTitle(log.getWorkoutRoutine() != null ? log.getWorkoutRoutine().getTitle() : "Custom Workout")
                .loggedDate(log.getLoggedDate())
                .durationMinutes(log.getDurationMinutes())
                .notes(log.getNotes())
                .items(items)
                .build();
    }

    private BodyMetricResponse mapToBodyMetricResponse(BodyMetric m) {
        return BodyMetricResponse.builder()
                .id(m.getId())
                .memberProfileId(m.getMemberProfile().getId())
                .recordedDate(m.getRecordedDate())
                .weightKg(m.getWeightKg())
                .bodyFatPercentage(m.getBodyFatPercentage())
                .chestCm(m.getChestCm())
                .waistCm(m.getWaistCm())
                .hipsCm(m.getHipsCm())
                .armsCm(m.getArmsCm())
                .notes(m.getNotes())
                .build();
    }
}
