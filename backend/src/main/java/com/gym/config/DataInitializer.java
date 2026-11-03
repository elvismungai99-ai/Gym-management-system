package com.gym.config;

import com.gym.entity.Exercise;
import com.gym.entity.MembershipPlan;
import com.gym.entity.MuscleGroup;
import com.gym.repository.ExerciseRepository;
import com.gym.repository.MembershipPlanRepository;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Optional configuration-driven catalog initializer.
 *
 * <p>No users, credentials, membership plans, or exercises are hardcoded in code.
 * All users register and sign in through the normal authentication workflow, and all data
 * is persisted on disk so created users and records are retained across restarts.
 */
@Slf4j
@Data
@Component
@RequiredArgsConstructor
@ConfigurationProperties(prefix = "gym.catalog")
public class DataInitializer implements CommandLineRunner {

    private final MembershipPlanRepository planRepository;
    private final ExerciseRepository exerciseRepository;

    private List<PlanSeed> plans = new ArrayList<>();
    private List<ExerciseSeed> exercises = new ArrayList<>();

    @Override
    @Transactional
    public void run(String... args) {
        seedConfiguredPlans();
        seedConfiguredExercises();
    }

    private void seedConfiguredPlans() {
        if (plans == null || plans.isEmpty() || planRepository.count() > 0) {
            return;
        }
        for (PlanSeed seed : plans) {
            planRepository.save(MembershipPlan.builder()
                    .name(seed.getName())
                    .description(seed.getDescription())
                    .durationDays(seed.getDurationDays())
                    .price(seed.getPrice())
                    .isPopular(Boolean.TRUE.equals(seed.getIsPopular()))
                    .isActive(true)
                    .build());
        }
        log.info("[DATA_INIT] Loaded {} configured membership plan(s).", plans.size());
    }

    private void seedConfiguredExercises() {
        if (exercises == null || exercises.isEmpty() || exerciseRepository.count() > 0) {
            return;
        }
        for (ExerciseSeed seed : exercises) {
            exerciseRepository.save(Exercise.builder()
                    .name(seed.getName())
                    .muscleGroup(seed.getMuscleGroup())
                    .equipment(seed.getEquipment())
                    .instructions(seed.getInstructions())
                    .videoUrl(seed.getVideoUrl())
                    .build());
        }
        log.info("[DATA_INIT] Loaded {} configured exercise(s).", exercises.size());
    }

    @Data
    public static class PlanSeed {
        private String name;
        private String description;
        private Integer durationDays;
        private BigDecimal price;
        private Boolean isPopular;
    }

    @Data
    public static class ExerciseSeed {
        private String name;
        private MuscleGroup muscleGroup;
        private String equipment;
        private String instructions;
        private String videoUrl;
    }
}
