package com.gym.dto;

import com.gym.entity.BookingStatus;
import com.gym.entity.ClassStatus;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public class ClassDTOs {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreateGymClassRequest {
        @NotBlank(message = "Class name is required")
        private String name;

        private String description;

        @NotBlank(message = "Category is required")
        private String category;

        @Min(value = 1, message = "Default capacity must be at least 1")
        private int defaultCapacity;

        @Min(value = 15, message = "Default duration must be at least 15 minutes")
        private int defaultDurationMinutes;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class GymClassResponse {
        private UUID id;
        private String name;
        private String description;
        private String category;
        private int defaultCapacity;
        private int defaultDurationMinutes;
        private boolean active;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreateScheduleRequest {
        @NotNull(message = "Class ID is required")
        private UUID gymClassId;

        @NotNull(message = "Trainer ID is required")
        private UUID trainerId;

        private String room;

        @NotNull(message = "Start time is required")
        private LocalDateTime startTime;

        @NotNull(message = "End time is required")
        private LocalDateTime endTime;

        @Min(value = 1, message = "Capacity must be at least 1")
        private int capacity;

        /** Optional number of weekly occurrences to generate (1 = single session, up to 12). */
        @Builder.Default
        private int repeatWeeks = 1;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UpdateGymClassRequest {
        @NotBlank(message = "Class name is required")
        private String name;
        private String description;
        @NotBlank(message = "Category is required")
        private String category;
        @Min(value = 1, message = "Default capacity must be at least 1")
        private int defaultCapacity;
        @Min(value = 15, message = "Default duration must be at least 15 minutes")
        private int defaultDurationMinutes;
        private boolean active;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ClassScheduleResponse {
        private UUID id;
        private UUID gymClassId;
        private String className;
        private String classCategory;
        private UUID trainerId;
        private String trainerName;
        private String room;
        private LocalDateTime startTime;
        private LocalDateTime endTime;
        private int capacity;
        private long confirmedCount;
        private long attendedCount;
        private long availableSpots;
        private long waitlistCount;
        private ClassStatus status;
        private BookingStatus userBookingStatus;
        private Integer userWaitlistPosition;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class BookClassResponse {
        private UUID bookingId;
        private UUID scheduleId;
        private String className;
        private BookingStatus status;
        private Integer waitlistPosition;
        private String message;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ClassBookingResponse {
        private UUID bookingId;
        private UUID scheduleId;
        private String className;
        private String classCategory;
        private String trainerName;
        private String room;
        private LocalDateTime startTime;
        private LocalDateTime endTime;
        private BookingStatus status;
        private Integer waitlistPosition;
        private LocalDateTime bookedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AttendeeDTO {
        private UUID bookingId;
        private UUID memberProfileId;
        private String memberCode;
        private String memberName;
        private String phone;
        private LocalDateTime bookedAt;
        private Integer waitlistPosition;
        private BookingStatus status;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ClassRosterResponse {
        private UUID scheduleId;
        private String className;
        private String trainerName;
        private String room;
        private LocalDateTime startTime;
        private LocalDateTime endTime;
        private int capacity;
        private List<AttendeeDTO> confirmedAttendees;
        private List<AttendeeDTO> waitlistAttendees;
    }
}

