package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.MonitoringDTOs.*;
import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MonitoringService {

    private final MemberProfileRepository memberProfileRepository;
    private final WorkoutRoutineRepository routineRepository;
    private final WorkoutLogRepository workoutLogRepository;
    private final ExerciseRepository exerciseRepository;
    private final BodyMetricRepository bodyMetricRepository;
    private final CheckInRepository checkInRepository;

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

    @Transactional(readOnly = true)
    public WorkoutStatsResponse getWorkoutStats(UUID memberProfileId) {
        List<WorkoutLog> logs = workoutLogRepository.findByMemberProfileIdOrderByLoggedDateDesc(memberProfileId);
        long totalCheckIns = checkInRepository.countByMemberProfileId(memberProfileId);

        Set<LocalDate> activeDates = logs.stream()
                .map(WorkoutLog::getLoggedDate)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(TreeSet::new));

        int currentStreak = 0;
        LocalDate cursor = LocalDate.now();
        if (!activeDates.contains(cursor) && activeDates.contains(cursor.minusDays(1))) {
            cursor = cursor.minusDays(1);
        }
        while (activeDates.contains(cursor)) {
            currentStreak++;
            cursor = cursor.minusDays(1);
        }

        int longestStreak = 0;
        int running = 0;
        LocalDate prev = null;
        for (LocalDate d : activeDates) {
            if (prev != null && prev.plusDays(1).equals(d)) {
                running++;
            } else {
                running = 1;
            }
            if (running > longestStreak) longestStreak = running;
            prev = d;
        }

        BigDecimal totalVolume = BigDecimal.ZERO;
        Map<String, PersonalRecordDto> prByExercise = new LinkedHashMap<>();

        for (WorkoutLog wl : logs) {
            for (WorkoutLogItem item : wl.getItems()) {
                BigDecimal w = item.getActualWeightKg() != null ? item.getActualWeightKg() : BigDecimal.ZERO;
                int reps = item.getCompletedReps() != null ? item.getCompletedReps() : 0;
                totalVolume = totalVolume.add(w.multiply(BigDecimal.valueOf(reps)));

                String exName = item.getExercise().getName();
                PersonalRecordDto existing = prByExercise.get(exName);
                if (w.compareTo(BigDecimal.ZERO) > 0 && (existing == null || w.compareTo(existing.getMaxWeightKg()) > 0)) {
                    prByExercise.put(exName, PersonalRecordDto.builder()
                            .exerciseName(exName)
                            .maxWeightKg(w)
                            .repsAtMax(reps)
                            .achievedDate(wl.getLoggedDate())
                            .build());
                }
            }
        }

        return WorkoutStatsResponse.builder()
                .totalWorkouts(logs.size())
                .currentStreakDays(currentStreak)
                .longestStreakDays(longestStreak)
                .totalVolumeKg(totalVolume)
                .totalCheckIns(totalCheckIns)
                .personalRecords(new ArrayList<>(prByExercise.values()))
                .build();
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
