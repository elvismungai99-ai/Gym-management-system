package com.gym.dto;

import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public class MonitoringDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WorkoutLogItemDto {
        private UUID exerciseId;
        private String exerciseName;
        private Integer setNumber;
        private Integer completedReps;
        private BigDecimal actualWeightKg;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class LogWorkoutRequest {
        @NotNull(message = "Member profile ID is required")
        private UUID memberProfileId;

        private UUID routineId;

        @NotNull(message = "Logged date is required")
        private LocalDate loggedDate;

        private Integer durationMinutes;
        private String notes;
        private List<WorkoutLogItemDto> items;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WorkoutLogResponse {
        private UUID id;
        private UUID memberProfileId;
        private UUID routineId;
        private String routineTitle;
        private LocalDate loggedDate;
        private Integer durationMinutes;
        private String notes;
        private List<WorkoutLogItemDto> items;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BodyMetricRequest {
        @NotNull(message = "Member profile ID is required")
        private UUID memberProfileId;

        @NotNull(message = "Recorded date is required")
        private LocalDate recordedDate;

        private BigDecimal weightKg;
        private BigDecimal bodyFatPercentage;
        private BigDecimal chestCm;
        private BigDecimal waistCm;
        private BigDecimal hipsCm;
        private BigDecimal armsCm;
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BodyMetricResponse {
        private UUID id;
        private UUID memberProfileId;
        private LocalDate recordedDate;
        private BigDecimal weightKg;
        private BigDecimal bodyFatPercentage;
        private BigDecimal chestCm;
        private BigDecimal waistCm;
        private BigDecimal hipsCm;
        private BigDecimal armsCm;
        private String notes;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PersonalRecordDto {
        private String exerciseName;
        private BigDecimal maxWeightKg;
        private Integer repsAtMax;
        private LocalDate achievedDate;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WorkoutStatsResponse {
        private long totalWorkouts;
        private int currentStreakDays;
        private int longestStreakDays;
        private BigDecimal totalVolumeKg;
        private long totalCheckIns;
        private List<PersonalRecordDto> personalRecords;
    }
}
