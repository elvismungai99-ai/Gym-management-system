package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.WorkoutDTOs.*;
import com.gym.entity.*;
import com.gym.repository.ExerciseRepository;
import com.gym.repository.MemberProfileRepository;
import com.gym.repository.UserRepository;
import com.gym.repository.WorkoutRoutineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WorkoutService {

    private final ExerciseRepository exerciseRepository;
    private final WorkoutRoutineRepository routineRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final UserRepository userRepository;

    public List<ExerciseDto> getAllExercises(MuscleGroup muscleGroup) {
        List<Exercise> exercises = (muscleGroup != null)
                ? exerciseRepository.findByMuscleGroup(muscleGroup)
                : exerciseRepository.findAll();

        return exercises.stream().map(this::mapToExerciseDto).collect(Collectors.toList());
    }

    public ExerciseDto createExercise(ExerciseDto dto) {
        return createExercise(dto, null);
    }

    public ExerciseDto createExercise(ExerciseDto dto, String staffEmail) {
        if (staffEmail != null) {
            User user = userRepository.findByEmail(staffEmail).orElse(null);
            if (user == null || user.getRole() != Role.ROLE_TRAINER) {
                throw new AccessDeniedException("Only Trainers (ROLE_TRAINER) can add exercises to the workout library.");
            }
        }
        Exercise exercise = Exercise.builder()
                .name(dto.getName())
                .muscleGroup(dto.getMuscleGroup())
                .equipment(dto.getEquipment())
                .instructions(dto.getInstructions())
                .videoUrl(dto.getVideoUrl())
                .build();

        Exercise saved = exerciseRepository.save(exercise);
        return mapToExerciseDto(saved);
    }

    @Transactional
    public RoutineResponse createRoutine(CreateRoutineRequest request, String trainerEmail) {
        User trainer = trainerEmail != null ? userRepository.findByEmail(trainerEmail).orElse(null) : null;
        if (trainer == null || trainer.getRole() != Role.ROLE_TRAINER) {
            throw new AccessDeniedException("Only Trainers (ROLE_TRAINER) can create and assign workout routines. Super Admin and Front Office Admin cannot create workout routines.");
        }

        MemberProfile profile = memberProfileRepository.findById(request.getMemberProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));

        WorkoutRoutine routine = WorkoutRoutine.builder()
                .memberProfile(profile)
                .trainer(trainer)
                .title(request.getTitle())
                .dayOfWeek(request.getDayOfWeek())
                .notes(request.getNotes())
                .isActive(true)
                .build();

        if (request.getItems() != null) {
            int order = 1;
            for (RoutineItemDto itemDto : request.getItems()) {
                Exercise exercise = exerciseRepository.findById(itemDto.getExerciseId())
                        .orElseThrow(() -> new ResourceNotFoundException("Exercise not found"));

                WorkoutRoutineItem item = WorkoutRoutineItem.builder()
                        .exercise(exercise)
                        .sets(itemDto.getSets())
                        .targetReps(itemDto.getTargetReps())
                        .targetWeightKg(itemDto.getTargetWeightKg())
                        .restSeconds(itemDto.getRestSeconds())
                        .orderIndex(order++)
                        .build();
                routine.addItem(item);
            }
        }

        WorkoutRoutine saved = routineRepository.save(routine);
        return mapToRoutineResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<RoutineResponse> getRoutinesByMemberId(UUID memberProfileId) {
        return routineRepository.findByMemberProfileIdAndIsActiveTrue(memberProfileId).stream()
                .map(this::mapToRoutineResponse)
                .collect(Collectors.toList());
    }

    private ExerciseDto mapToExerciseDto(Exercise e) {
        return ExerciseDto.builder()
                .id(e.getId())
                .name(e.getName())
                .muscleGroup(e.getMuscleGroup())
                .equipment(e.getEquipment())
                .instructions(e.getInstructions())
                .videoUrl(e.getVideoUrl())
                .build();
    }

    private RoutineResponse mapToRoutineResponse(WorkoutRoutine r) {
        List<RoutineItemDto> items = r.getItems().stream()
                .map(i -> RoutineItemDto.builder()
                        .id(i.getId())
                        .exerciseId(i.getExercise().getId())
                        .exerciseName(i.getExercise().getName())
                        .muscleGroup(i.getExercise().getMuscleGroup())
                        .sets(i.getSets())
                        .targetReps(i.getTargetReps())
                        .targetWeightKg(i.getTargetWeightKg())
                        .restSeconds(i.getRestSeconds())
                        .orderIndex(i.getOrderIndex())
                        .build())
                .collect(Collectors.toList());

        return RoutineResponse.builder()
                .id(r.getId())
                .memberProfileId(r.getMemberProfile().getId())
                .memberName(r.getMemberProfile().getUser().getFullName())
                .trainerId(r.getTrainer() != null ? r.getTrainer().getId() : null)
                .trainerName(r.getTrainer() != null ? r.getTrainer().getFullName() : "Gym Coach")
                .title(r.getTitle())
                .dayOfWeek(r.getDayOfWeek())
                .notes(r.getNotes())
                .isActive(r.getIsActive())
                .items(items)
                .build();
    }
}
