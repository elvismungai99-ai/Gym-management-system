package com.gym;

import com.gym.dto.ClassDTOs.*;
import com.gym.entity.*;
import com.gym.exception.BusinessRuleException;
import com.gym.repository.*;
import com.gym.service.ClassService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class ClassSchedulingVerificationTest {

    @Mock
    private GymClassRepository gymClassRepository;
    @Mock
    private ClassScheduleRepository classScheduleRepository;
    @Mock
    private ClassBookingRepository classBookingRepository;
    @Mock
    private MemberProfileRepository memberProfileRepository;
    @Mock
    private MemberSubscriptionRepository memberSubscriptionRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ClassService classService;

    private User trainerUser;
    private User memberUser1;
    private User memberUser2;
    private MemberProfile memberProfile1;
    private MemberProfile memberProfile2;
    private GymClass spinClass;
    private ClassSchedule schedule;
    private MemberSubscription activeSub;

    @BeforeEach
    void setUp() {
        trainerUser = User.builder()
                .id(UUID.randomUUID())
                .email("trainer@gym.com")
                .firstName("John")
                .lastName("Trainer")
                .role(Role.ROLE_TRAINER)
                .build();

        memberUser1 = User.builder()
                .id(UUID.randomUUID())
                .email("member1@gym.com")
                .firstName("Alice")
                .lastName("Walker")
                .role(Role.ROLE_MEMBER)
                .build();

        memberUser2 = User.builder()
                .id(UUID.randomUUID())
                .email("member2@gym.com")
                .firstName("Bob")
                .lastName("Smith")
                .role(Role.ROLE_MEMBER)
                .build();

        memberProfile1 = MemberProfile.builder()
                .id(UUID.randomUUID())
                .user(memberUser1)
                .memberCode("GYM-101")
                .build();

        memberProfile2 = MemberProfile.builder()
                .id(UUID.randomUUID())
                .user(memberUser2)
                .memberCode("GYM-102")
                .build();

        spinClass = GymClass.builder()
                .id(UUID.randomUUID())
                .name("Spin & HIIT")
                .category("Cardio")
                .defaultCapacity(1)
                .defaultDurationMinutes(45)
                .active(true)
                .build();

        schedule = ClassSchedule.builder()
                .id(UUID.randomUUID())
                .gymClass(spinClass)
                .trainer(trainerUser)
                .room("Spin Studio")
                .startTime(LocalDateTime.now().plusDays(2))
                .endTime(LocalDateTime.now().plusDays(2).plusMinutes(45))
                .capacity(1) // Capacity set to 1 for easy capacity test
                .status(ClassStatus.SCHEDULED)
                .build();

        activeSub = MemberSubscription.builder()
                .id(UUID.randomUUID())
                .memberProfile(memberProfile1)
                .status(SubscriptionStatus.ACTIVE)
                .startDate(LocalDate.now().minusDays(5))
                .endDate(LocalDate.now().plusDays(25))
                .build();
    }

    @Test
    @DisplayName("Booking confirms when capacity is available")
    void testBookClass_ConfirmedWhenSpotAvailable() {
        when(userRepository.findByEmail(memberUser1.getEmail())).thenReturn(Optional.of(memberUser1));
        when(memberProfileRepository.findByUserId(memberUser1.getId())).thenReturn(Optional.of(memberProfile1));
        when(classScheduleRepository.findById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(memberSubscriptionRepository.findByMemberProfileIdOrderByCreatedAtDesc(memberProfile1.getId()))
                .thenReturn(List.of(activeSub));
        when(classBookingRepository.findByScheduleIdAndMemberProfileId(schedule.getId(), memberProfile1.getId()))
                .thenReturn(Optional.empty());
        when(classBookingRepository.countByScheduleIdAndStatus(schedule.getId(), BookingStatus.CONFIRMED)).thenReturn(0L);

        when(classBookingRepository.save(any(ClassBooking.class))).thenAnswer(invocation -> {
            ClassBooking b = invocation.getArgument(0);
            b.setId(UUID.randomUUID());
            return b;
        });

        BookClassResponse response = classService.bookClass(schedule.getId(), memberUser1.getEmail());

        assertNotNull(response);
        assertEquals(BookingStatus.CONFIRMED, response.getStatus());
        assertNull(response.getWaitlistPosition());
        assertTrue(response.getMessage().contains("confirmed"));
    }

    @Test
    @DisplayName("Booking is placed on waitlist when class capacity is reached")
    void testBookClass_WaitlistedWhenCapacityFull() {
        when(userRepository.findByEmail(memberUser2.getEmail())).thenReturn(Optional.of(memberUser2));
        when(memberProfileRepository.findByUserId(memberUser2.getId())).thenReturn(Optional.of(memberProfile2));
        when(classScheduleRepository.findById(schedule.getId())).thenReturn(Optional.of(schedule));

        MemberSubscription sub2 = MemberSubscription.builder()
                .id(UUID.randomUUID())
                .memberProfile(memberProfile2)
                .status(SubscriptionStatus.ACTIVE)
                .startDate(LocalDate.now().minusDays(5))
                .endDate(LocalDate.now().plusDays(25))
                .build();
        when(memberSubscriptionRepository.findByMemberProfileIdOrderByCreatedAtDesc(memberProfile2.getId()))
                .thenReturn(List.of(sub2));

        when(classBookingRepository.findByScheduleIdAndMemberProfileId(schedule.getId(), memberProfile2.getId()))
                .thenReturn(Optional.empty());
        when(classBookingRepository.countByScheduleIdAndStatus(schedule.getId(), BookingStatus.CONFIRMED)).thenReturn(1L); // Full
        when(classBookingRepository.findMaxWaitlistPosition(schedule.getId())).thenReturn(0);

        when(classBookingRepository.save(any(ClassBooking.class))).thenAnswer(invocation -> {
            ClassBooking b = invocation.getArgument(0);
            b.setId(UUID.randomUUID());
            return b;
        });

        BookClassResponse response = classService.bookClass(schedule.getId(), memberUser2.getEmail());

        assertNotNull(response);
        assertEquals(BookingStatus.WAITLISTED, response.getStatus());
        assertEquals(1, response.getWaitlistPosition());
        assertTrue(response.getMessage().contains("waitlist"));
    }

    @Test
    @DisplayName("Member without active subscription is rejected from booking")
    void testBookClass_RejectedWithoutActiveSubscription() {
        when(userRepository.findByEmail(memberUser1.getEmail())).thenReturn(Optional.of(memberUser1));
        when(memberProfileRepository.findByUserId(memberUser1.getId())).thenReturn(Optional.of(memberProfile1));
        when(classScheduleRepository.findById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(memberSubscriptionRepository.findByMemberProfileIdOrderByCreatedAtDesc(memberProfile1.getId()))
                .thenReturn(Collections.emptyList()); // No subscription

        BusinessRuleException ex = assertThrows(BusinessRuleException.class, () ->
                classService.bookClass(schedule.getId(), memberUser1.getEmail())
        );

        assertEquals("ACTIVE_MEMBERSHIP_REQUIRED", ex.getCode());
    }

    @Test
    @DisplayName("Cancellation of confirmed spot auto-promotes waitlist #1 to confirmed")
    void testCancelBooking_PromotesFirstWaitlisted() {
        ClassBooking confirmedBooking = ClassBooking.builder()
                .id(UUID.randomUUID())
                .schedule(schedule)
                .memberProfile(memberProfile1)
                .status(BookingStatus.CONFIRMED)
                .build();

        ClassBooking waitlistedBooking = ClassBooking.builder()
                .id(UUID.randomUUID())
                .schedule(schedule)
                .memberProfile(memberProfile2)
                .status(BookingStatus.WAITLISTED)
                .waitlistPosition(1)
                .build();

        when(userRepository.findByEmail(memberUser1.getEmail())).thenReturn(Optional.of(memberUser1));
        when(classBookingRepository.findById(confirmedBooking.getId())).thenReturn(Optional.of(confirmedBooking));
        when(classBookingRepository.findFirstWaitlisted(schedule.getId())).thenReturn(Optional.of(waitlistedBooking));
        when(classBookingRepository.findWaitlistedAfterPosition(schedule.getId(), 1)).thenReturn(Collections.emptyList());

        classService.cancelBooking(confirmedBooking.getId(), memberUser1.getEmail());

        assertEquals(BookingStatus.CANCELLED, confirmedBooking.getStatus());
        assertNotNull(confirmedBooking.getCancelledAt());

        // Waitlisted booking must have been promoted
        assertEquals(BookingStatus.CONFIRMED, waitlistedBooking.getStatus());
        assertNull(waitlistedBooking.getWaitlistPosition());
        verify(classBookingRepository, times(2)).save(any(ClassBooking.class));
    }
}

