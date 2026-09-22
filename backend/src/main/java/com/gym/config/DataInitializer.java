package com.gym.config;

import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final MembershipPlanRepository planRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final PaymentRepository paymentRepository;
    private final CheckInRepository checkInRepository;
    private final ExerciseRepository exerciseRepository;
    private final WorkoutRoutineRepository routineRepository;
    private final BodyMetricRepository bodyMetricRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return; // Already initialized
        }

        // 1. Seed Users
        User admin = User.builder()
                .email("admin@gym.com")
                .password(passwordEncoder.encode("admin123"))
                .firstName("Elena")
                .lastName("Vance")
                .phone("+1 555-0100")
                .role(Role.ROLE_ADMIN)
                .status(UserStatus.ACTIVE)
                .avatarUrl("https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150")
                .build();
        userRepository.save(admin);

        User trainer = User.builder()
                .email("trainer@gym.com")
                .password(passwordEncoder.encode("trainer123"))
                .firstName("Alex")
                .lastName("Rivera")
                .phone("+1 555-0101")
                .role(Role.ROLE_TRAINER)
                .status(UserStatus.ACTIVE)
                .avatarUrl("https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=150")
                .build();
        userRepository.save(trainer);

        User memberUser = User.builder()
                .email("member@gym.com")
                .password(passwordEncoder.encode("member123"))
                .firstName("Sarah")
                .lastName("Jenkins")
                .phone("+1 555-0192")
                .role(Role.ROLE_MEMBER)
                .status(UserStatus.ACTIVE)
                .avatarUrl("https://images.unsplash.com/photo-1494790108377-be9c29b29330?w=150")
                .build();
        userRepository.save(memberUser);

        // 2. Member Profile for Sarah
        MemberProfile sarahProfile = MemberProfile.builder()
                .user(memberUser)
                .memberCode("GYM-1001")
                .dateOfBirth(LocalDate.of(1996, 5, 14))
                .gender("Female")
                .emergencyContactName("Mark Jenkins")
                .emergencyContactPhone("+1 555-0199")
                .assignedTrainer(trainer)
                .joinDate(LocalDate.now().minusMonths(2))
                .build();
        memberProfileRepository.save(sarahProfile);

        // 3. Membership Plans
        MembershipPlan monthly = MembershipPlan.builder()
                .name("Monthly Standard")
                .description("Full gym access, locker room, and mobile app workout tracking")
                .durationDays(30)
                .price(new BigDecimal("49.99"))
                .isPopular(false)
                .isActive(true)
                .build();
        planRepository.save(monthly);

        MembershipPlan quarterly = MembershipPlan.builder()
                .name("Quarterly Pro")
                .description("Includes personal trainer consult and guest passes (Best Value)")
                .durationDays(90)
                .price(new BigDecimal("129.99"))
                .isPopular(true)
                .isActive(true)
                .build();
        planRepository.save(quarterly);

        MembershipPlan annual = MembershipPlan.builder()
                .name("Annual VIP Pass")
                .description("365 days unlimited access + free towel service and 4 trainer sessions")
                .durationDays(365)
                .price(new BigDecimal("449.99"))
                .isPopular(false)
                .isActive(true)
                .build();
        planRepository.save(annual);

        // 4. Subscription & Payment for Sarah
        MemberSubscription sarahSub = MemberSubscription.builder()
                .memberProfile(sarahProfile)
                .plan(quarterly)
                .startDate(LocalDate.now().minusDays(30))
                .endDate(LocalDate.now().plusDays(60))
                .status(SubscriptionStatus.ACTIVE)
                .build();
        subscriptionRepository.save(sarahSub);

        Payment payment = Payment.builder()
                .memberProfile(sarahProfile)
                .subscription(sarahSub)
                .amount(new BigDecimal("129.99"))
                .paymentMethod(PaymentMethod.CARD)
                .invoiceNumber("INV-2026-0001")
                .recordedByUser(admin)
                .notes("Front-desk card terminal payment")
                .build();
        paymentRepository.save(payment);

        // 5. Check-Ins
        CheckIn checkIn1 = CheckIn.builder()
                .memberProfile(sarahProfile)
                .checkedInByUser(admin)
                .checkInTime(LocalDateTime.now().minusDays(2).withHour(8).withMinute(30))
                .notes("Morning session")
                .build();
        checkInRepository.save(checkIn1);

        CheckIn checkIn2 = CheckIn.builder()
                .memberProfile(sarahProfile)
                .checkedInByUser(admin)
                .checkInTime(LocalDateTime.now().minusHours(2))
                .notes("Afternoon strength training")
                .build();
        checkInRepository.save(checkIn2);

        // 6. Exercises
        Exercise squat = Exercise.builder()
                .name("Barbell Back Squat")
                .muscleGroup(MuscleGroup.LEGS)
                .equipment("Barbell, Squat Rack")
                .instructions("Keep chest up, drive through heels, depth below parallel.")
                .build();
        exerciseRepository.save(squat);

        Exercise bench = Exercise.builder()
                .name("Barbell Bench Press")
                .muscleGroup(MuscleGroup.CHEST)
                .equipment("Barbell, Flat Bench")
                .instructions("Retract scapula, lower bar to mid-chest, press upward.")
                .build();
        exerciseRepository.save(bench);

        Exercise deadlift = Exercise.builder()
                .name("Romanian Deadlift")
                .muscleGroup(MuscleGroup.LEGS)
                .equipment("Barbell")
                .instructions("Hinge at the hips, slight bend in knees, feel hamstring stretch.")
                .build();
        exerciseRepository.save(deadlift);

        Exercise row = Exercise.builder()
                .name("Barbell Bent-Over Row")
                .muscleGroup(MuscleGroup.BACK)
                .equipment("Barbell")
                .instructions("Torso at 45 degrees, pull barbell to lower ribcage.")
                .build();
        exerciseRepository.save(row);

        Exercise ohp = Exercise.builder()
                .name("Overhead Shoulder Press")
                .muscleGroup(MuscleGroup.SHOULDERS)
                .equipment("Barbell or Dumbbells")
                .instructions("Brace core, press bar overhead until arms lock out.")
                .build();
        exerciseRepository.save(ohp);

        // 7. Workout Routine for Sarah
        WorkoutRoutine routine = WorkoutRoutine.builder()
                .memberProfile(sarahProfile)
                .trainer(trainer)
                .title("Full Body Power & Tone")
                .dayOfWeek("MONDAY")
                .notes("Rest 90s between heavy compound sets.")
                .isActive(true)
                .build();

        WorkoutRoutineItem item1 = WorkoutRoutineItem.builder()
                .exercise(squat)
                .sets(4)
                .targetReps(8)
                .targetWeightKg(new BigDecimal("60.0"))
                .restSeconds(90)
                .orderIndex(1)
                .build();
        routine.addItem(item1);

        WorkoutRoutineItem item2 = WorkoutRoutineItem.builder()
                .exercise(bench)
                .sets(3)
                .targetReps(10)
                .targetWeightKg(new BigDecimal("45.0"))
                .restSeconds(75)
                .orderIndex(2)
                .build();
        routine.addItem(item2);

        routineRepository.save(routine);

        // 8. Body Metrics History for Sarah (for rendering trend charts)
        bodyMetricRepository.save(BodyMetric.builder()
                .memberProfile(sarahProfile)
                .recordedDate(LocalDate.now().minusWeeks(6))
                .weightKg(new BigDecimal("72.5"))
                .bodyFatPercentage(new BigDecimal("26.4"))
                .chestCm(new BigDecimal("94.0"))
                .waistCm(new BigDecimal("78.0"))
                .hipsCm(new BigDecimal("102.0"))
                .armsCm(new BigDecimal("30.0"))
                .notes("Baseline intake assessment")
                .build());

        bodyMetricRepository.save(BodyMetric.builder()
                .memberProfile(sarahProfile)
                .recordedDate(LocalDate.now().minusWeeks(4))
                .weightKg(new BigDecimal("71.2"))
                .bodyFatPercentage(new BigDecimal("25.1"))
                .chestCm(new BigDecimal("93.0"))
                .waistCm(new BigDecimal("76.5"))
                .hipsCm(new BigDecimal("101.0"))
                .armsCm(new BigDecimal("30.5"))
                .notes("Progress review after month 1")
                .build());

        bodyMetricRepository.save(BodyMetric.builder()
                .memberProfile(sarahProfile)
                .recordedDate(LocalDate.now().minusWeeks(2))
                .weightKg(new BigDecimal("69.8"))
                .bodyFatPercentage(new BigDecimal("24.0"))
                .chestCm(new BigDecimal("92.0"))
                .waistCm(new BigDecimal("75.0"))
                .hipsCm(new BigDecimal("99.5"))
                .armsCm(new BigDecimal("31.0"))
                .notes("Strength increasing, waist down 3cm")
                .build());

        bodyMetricRepository.save(BodyMetric.builder()
                .memberProfile(sarahProfile)
                .recordedDate(LocalDate.now())
                .weightKg(new BigDecimal("68.5"))
                .bodyFatPercentage(new BigDecimal("23.2"))
                .chestCm(new BigDecimal("91.5"))
                .waistCm(new BigDecimal("73.5"))
                .hipsCm(new BigDecimal("98.0"))
                .armsCm(new BigDecimal("31.2"))
                .notes("Target goal milestone reached!")
                .build());
    }
}
