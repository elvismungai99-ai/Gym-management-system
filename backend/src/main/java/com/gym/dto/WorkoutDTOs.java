package com.gym.dto;

import com.gym.entity.MuscleGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public class WorkoutDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ExerciseDto {
        private UUID id;
        @NotBlank(message = "Exercise name is required")
        private String name;
        @NotNull(message = "Muscle group is required")
        private MuscleGroup muscleGroup;
        private String equipment;
        private String instructions;
        private String videoUrl;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RoutineItemDto {
        private UUID id;
        @NotNull(message = "Exercise ID is required")
        private UUID exerciseId;
        private String exerciseName;
        private MuscleGroup muscleGroup;
        @NotNull(message = "Sets is required")
        private Integer sets;
        @NotNull(message = "Target reps is required")
        private Integer targetReps;
        private BigDecimal targetWeightKg;
        private Integer restSeconds;
        private Integer orderIndex;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreateRoutineRequest {
        @NotNull(message = "Member profile ID is required")
        private UUID memberProfileId;

        @NotBlank(message = "Routine title is required")
        private String title;

        private String dayOfWeek;
        private String notes;
        private List<RoutineItemDto> items;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class RoutineResponse {
        private UUID id;
        private UUID memberProfileId;
        private String memberName;
        private UUID trainerId;
        private String trainerName;
        private String title;
        private String dayOfWeek;
        private String notes;
        private Boolean isActive;
        private List<RoutineItemDto> items;
    }
}
