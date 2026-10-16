package com.gym.config;

import com.gym.entity.Exercise;
import com.gym.entity.MembershipPlan;
import com.gym.entity.MuscleGroup;
import com.gym.repository.ExerciseRepository;
import com.gym.repository.MembershipPlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Seeds initial master catalog data (membership plans and exercise library) on fresh deployments.
 * Zero hardcoded users, credentials, or mock personas are initialized.
 * All users must register via the registration workflow.
 * The first registered user in the system is automatically bootstrapped with ROLE_SUPER_ADMIN.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final MembershipPlanRepository planRepository;
    private final ExerciseRepository exerciseRepository;

    @Override
    @Transactional
    public void run(String... args) {
        seedMembershipPlans();
        seedExercises();
    }

    private void seedMembershipPlans() {
        if (planRepository.count() > 0) {
            return;
        }

        log.info("[DATA_INIT] Initializing default membership plans catalog...");

        MembershipPlan monthly = MembershipPlan.builder()
                .name("Monthly Standard")
                .description("Full gym access, locker room, and mobile app workout tracking")
                .durationDays(30)
                .price(new BigDecimal("3000.00"))
                .isPopular(false)
                .isActive(true)
                .build();
        planRepository.save(monthly);

        MembershipPlan quarterly = MembershipPlan.builder()
                .name("Quarterly Pro")
                .description("Includes personal trainer consult and guest passes (Best Value)")
                .durationDays(90)
                .price(new BigDecimal("8000.00"))
                .isPopular(true)
                .isActive(true)
                .build();
        planRepository.save(quarterly);

        MembershipPlan annual = MembershipPlan.builder()
                .name("Annual VIP Pass")
                .description("365 days unlimited access + free towel service and 4 trainer sessions")
                .durationDays(365)
                .price(new BigDecimal("28000.00"))
                .isPopular(false)
                .isActive(true)
                .build();
        planRepository.save(annual);

        log.info("[DATA_INIT] Seeded 3 default membership plans.");
    }

    private void seedExercises() {
        if (exerciseRepository.count() > 0) {
            return;
        }

        log.info("[DATA_INIT] Initializing default exercise library...");

        exerciseRepository.save(Exercise.builder()
                .name("Barbell Back Squat")
                .muscleGroup(MuscleGroup.LEGS)
                .equipment("Barbell, Squat Rack")
                .instructions("Keep chest up, drive through heels, depth below parallel.")
                .build());

        exerciseRepository.save(Exercise.builder()
                .name("Barbell Bench Press")
                .muscleGroup(MuscleGroup.CHEST)
                .equipment("Barbell, Flat Bench")
                .instructions("Retract scapula, lower bar to mid-chest, press upward.")
                .build());

        exerciseRepository.save(Exercise.builder()
                .name("Romanian Deadlift")
                .muscleGroup(MuscleGroup.LEGS)
                .equipment("Barbell")
                .instructions("Hinge at the hips, slight bend in knees, feel hamstring stretch.")
                .build());

        exerciseRepository.save(Exercise.builder()
                .name("Barbell Bent-Over Row")
                .muscleGroup(MuscleGroup.BACK)
                .equipment("Barbell")
                .instructions("Torso at 45 degrees, pull barbell to lower ribcage.")
                .build());

        exerciseRepository.save(Exercise.builder()
                .name("Overhead Shoulder Press")
                .muscleGroup(MuscleGroup.SHOULDERS)
                .equipment("Barbell or Dumbbells")
                .instructions("Brace core, press bar overhead until arms lock out.")
                .build());

        exerciseRepository.save(Exercise.builder()
                .name("Lat Pulldown")
                .muscleGroup(MuscleGroup.BACK)
                .equipment("Cable Machine")
                .instructions("Grip wide, pull bar down towards upper chest, squeeze lats.")
                .build());

        exerciseRepository.save(Exercise.builder()
                .name("Dumbbell Bicep Curl")
                .muscleGroup(MuscleGroup.ARMS)
                .equipment("Dumbbells")
                .instructions("Keep elbows pinned to sides, curl dumbbells up with controlled tempo.")
                .build());

        log.info("[DATA_INIT] Seeded default exercise library.");
    }
}
