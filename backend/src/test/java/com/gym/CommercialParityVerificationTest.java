package com.gym;

import com.gym.dto.MonitoringDTOs.*;
import com.gym.dto.PtDTOs.*;
import com.gym.entity.*;
import com.gym.repository.*;
import com.gym.service.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("V9 Commercial Parity & Scalability Verification")
class CommercialParityVerificationTest {

    @Mock private MemberProfileRepository memberProfileRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditService auditService;

    @Mock private PtPackageRepository ptPackageRepository;
    @Mock private PtSessionRepository ptSessionRepository;

    @Mock private WorkoutRoutineRepository routineRepository;
    @Mock private WorkoutLogRepository workoutLogRepository;
    @Mock private ExerciseRepository exerciseRepository;
    @Mock private BodyMetricRepository bodyMetricRepository;
    @Mock private CheckInRepository checkInRepository;

    @Test
    @DisplayName("QR pass signing rejects tampered and expired tokens")
    void testQrPassSigningAndTamperDetection() {
        QrPassService qr = new QrPassService();
        ReflectionTestUtils.setField(qr, "signingSecret", "0123456789abcdef0123456789abcdef0123456789abcdef");

        QrPassService.GeneratedQr generated = qr.generateForMember("GYM-1042");
        assertTrue(generated.payload().startsWith("APEXGYM:GYM-1042:"));
        assertEquals(Optional.of("GYM-1042"), qr.resolveMemberCode(generated.payload()));

        // Tampered member code must fail
        String tampered = generated.payload().replace("GYM-1042", "GYM-9999");
        assertThrows(IllegalArgumentException.class, () -> qr.resolveMemberCode(tampered));

        // Expired token must fail
        String expired = "APEXGYM:GYM-1042:1000000:deadbeefdeadbeefdeadbeef";
        assertThrows(IllegalArgumentException.class, () -> qr.resolveMemberCode(expired));
    }

    @Test
    @DisplayName("PT session booking deducts credit and cancellation restores credit")
    void testPtSessionCreditLifecycle() {
        PersonalTrainingService pt = new PersonalTrainingService(
                ptPackageRepository, ptSessionRepository, memberProfileRepository, userRepository, auditService);

        User memberUser = User.builder().id(UUID.randomUUID()).email("m@gym.com").firstName("Ali").lastName("Hassan").role(Role.ROLE_MEMBER).build();
        User trainerUser = User.builder().id(UUID.randomUUID()).email("t@gym.com").firstName("Coach").lastName("Lee").role(Role.ROLE_TRAINER).build();
        MemberProfile profile = MemberProfile.builder().id(UUID.randomUUID()).user(memberUser).memberCode("GYM-500").build();

        UUID pkgId = UUID.randomUUID();
        PtPackage pkg = PtPackage.builder()
                .id(pkgId)
                .memberProfile(profile)
                .trainer(trainerUser)
                .packageName("5-Session Pack")
                .totalSessions(5)
                .remainingSessions(1)
                .pricePaid(new BigDecimal("7500"))
                .status(PtPackageStatus.ACTIVE)
                .build();

        when(userRepository.findByEmail("m@gym.com")).thenReturn(Optional.of(memberUser));
        when(ptPackageRepository.findById(pkgId)).thenReturn(Optional.of(pkg));
        when(ptSessionRepository.save(any(PtSession.class))).thenAnswer(inv -> {
            PtSession s = inv.getArgument(0);
            if (s.getId() == null) s.setId(UUID.randomUUID());
            return s;
        });

        PtSessionResponse booked = pt.scheduleSession(SchedulePtSessionRequest.builder()
                .ptPackageId(pkgId)
                .scheduledAt(LocalDateTime.now().plusDays(1))
                .durationMinutes(60)
                .build(), "m@gym.com");

        assertEquals(0, pkg.getRemainingSessions());
        assertEquals(PtPackageStatus.EXHAUSTED, pkg.getStatus());

        PtSession storedSession = PtSession.builder()
                .id(booked.getId())
                .ptPackage(pkg)
                .memberProfile(profile)
                .trainer(trainerUser)
                .scheduledAt(booked.getScheduledAt())
                .status(PtSessionStatus.SCHEDULED)
                .build();
        when(ptSessionRepository.findById(booked.getId())).thenReturn(Optional.of(storedSession));

        PtSessionResponse cancelled = pt.updateSessionStatus(booked.getId(), PtSessionStatus.CANCELLED, "m@gym.com");
        assertEquals(PtSessionStatus.CANCELLED, cancelled.getStatus());
        assertEquals(1, pkg.getRemainingSessions());
        assertEquals(PtPackageStatus.ACTIVE, pkg.getStatus());
    }

    @Test
    @DisplayName("Workout stats calculate streak, total volume, and personal records")
    void testWorkoutStatsStreakAndPrs() {
        MonitoringService monitoring = new MonitoringService(
                memberProfileRepository, routineRepository, workoutLogRepository, exerciseRepository, bodyMetricRepository, checkInRepository);

        UUID memberId = UUID.randomUUID();
        Exercise bench = Exercise.builder().id(UUID.randomUUID()).name("Bench Press").muscleGroup(MuscleGroup.CHEST).build();

        WorkoutLog todayLog = WorkoutLog.builder()
                .id(UUID.randomUUID())
                .loggedDate(LocalDate.now())
                .items(List.of(WorkoutLogItem.builder().exercise(bench).setNumber(1).completedReps(8).actualWeightKg(new BigDecimal("80")).build()))
                .build();
        WorkoutLog yesterdayLog = WorkoutLog.builder()
                .id(UUID.randomUUID())
                .loggedDate(LocalDate.now().minusDays(1))
                .items(List.of(WorkoutLogItem.builder().exercise(bench).setNumber(1).completedReps(10).actualWeightKg(new BigDecimal("70")).build()))
                .build();

        when(workoutLogRepository.findByMemberProfileIdOrderByLoggedDateDesc(memberId)).thenReturn(List.of(todayLog, yesterdayLog));
        when(checkInRepository.countByMemberProfileId(memberId)).thenReturn(12L);

        WorkoutStatsResponse stats = monitoring.getWorkoutStats(memberId);
        assertEquals(2L, stats.getTotalWorkouts());
        assertEquals(2, stats.getCurrentStreakDays());
        assertEquals(2, stats.getLongestStreakDays());
        assertEquals(new BigDecimal("1340"), stats.getTotalVolumeKg());
        assertEquals(12L, stats.getTotalCheckIns());
        assertEquals(1, stats.getPersonalRecords().size());
        assertEquals(new BigDecimal("80"), stats.getPersonalRecords().get(0).getMaxWeightKg());
    }
}
