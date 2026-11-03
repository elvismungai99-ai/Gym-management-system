package com.gym.service;

import com.gym.dto.ClassDTOs.*;
import com.gym.entity.*;
import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClassService {

    private final GymClassRepository gymClassRepository;
    private final ClassScheduleRepository classScheduleRepository;
    private final ClassBookingRepository classBookingRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final MemberSubscriptionRepository memberSubscriptionRepository;
    private final UserRepository userRepository;

    @Transactional
    public GymClassResponse createClass(CreateGymClassRequest request) {
        GymClass gymClass = GymClass.builder()
                .name(request.getName().trim())
                .description(request.getDescription())
                .category(request.getCategory().trim())
                .defaultCapacity(request.getDefaultCapacity() > 0 ? request.getDefaultCapacity() : 20)
                .defaultDurationMinutes(request.getDefaultDurationMinutes() > 0 ? request.getDefaultDurationMinutes() : 60)
                .active(true)
                .build();

        GymClass saved = gymClassRepository.save(gymClass);
        log.info("Created gym class template: {} (ID: {})", saved.getName(), saved.getId());
        return toGymClassResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<GymClassResponse> getAllClasses() {
        return gymClassRepository.findByActiveTrueOrderByNameAsc()
                .stream()
                .map(this::toGymClassResponse)
                .toList();
    }

    @Transactional
    public ClassScheduleResponse createSchedule(CreateScheduleRequest request) {
        if (request.getStartTime().isAfter(request.getEndTime()) || request.getStartTime().isEqual(request.getEndTime())) {
            throw new BusinessRuleException("INVALID_SCHEDULE_TIME", "Class start time must be before end time.");
        }

        GymClass gymClass = gymClassRepository.findById(request.getGymClassId())
                .orElseThrow(() -> new ResourceNotFoundException("Class not found: " + request.getGymClassId()));

        User trainer = userRepository.findById(request.getTrainerId())
                .orElseThrow(() -> new ResourceNotFoundException("Trainer not found: " + request.getTrainerId()));

        if (trainer.getRole() != Role.ROLE_TRAINER) {
            throw new BusinessRuleException("INVALID_TRAINER", "Assigned user is not a registered trainer.");
        }

        int capacity = request.getCapacity() > 0 ? request.getCapacity() : gymClass.getDefaultCapacity();
        String room = (request.getRoom() != null && !request.getRoom().isBlank()) ? request.getRoom().trim() : "Main Studio";

        ClassSchedule schedule = ClassSchedule.builder()
                .gymClass(gymClass)
                .trainer(trainer)
                .room(room)
                .startTime(request.getStartTime())
                .endTime(request.getEndTime())
                .capacity(capacity)
                .status(ClassStatus.SCHEDULED)
                .build();

        ClassSchedule saved = classScheduleRepository.save(schedule);
        log.info("Created class schedule for {} with trainer {} from {} to {}",
                gymClass.getName(), trainer.getFirstName() + " " + trainer.getLastName(),
                saved.getStartTime(), saved.getEndTime());

        return toScheduleResponse(saved, null);
    }

    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> getUpcomingSchedules(LocalDateTime from, LocalDateTime to, String currentUserEmail) {
        LocalDateTime queryFrom = from != null ? from : LocalDateTime.now();
        LocalDateTime queryTo = to != null ? to : queryFrom.plusDays(14);

        List<ClassSchedule> schedules = classScheduleRepository.findUpcomingSchedules(queryFrom, queryTo, ClassStatus.CANCELLED);

        UUID currentMemberProfileId = null;
        if (currentUserEmail != null && !currentUserEmail.isBlank()) {
            Optional<User> userOpt = userRepository.findByEmail(currentUserEmail);
            if (userOpt.isPresent()) {
                Optional<MemberProfile> profileOpt = memberProfileRepository.findByUserId(userOpt.get().getId());
                if (profileOpt.isPresent()) {
                    currentMemberProfileId = profileOpt.get().getId();
                }
            }
        }

        final UUID memberProfileId = currentMemberProfileId;
        return schedules.stream()
                .map(s -> toScheduleResponse(s, memberProfileId))
                .toList();
    }

    @Transactional
    public BookClassResponse bookClass(UUID scheduleId, String currentUserEmail) {
        User user = userRepository.findByEmail(currentUserEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + currentUserEmail));

        MemberProfile memberProfile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new BusinessRuleException("NOT_A_MEMBER", "Only registered members can book classes."));

        ClassSchedule schedule = classScheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found: " + scheduleId));

        if (schedule.getStatus() != ClassStatus.SCHEDULED) {
            throw new BusinessRuleException("SCHEDULE_NOT_AVAILABLE", "This class session is no longer available for booking.");
        }

        if (schedule.getStartTime().isBefore(LocalDateTime.now())) {
            throw new BusinessRuleException("CLASS_ALREADY_STARTED", "Cannot book a class that has already started.");
        }

        // Validate active membership on class date
        LocalDate classDate = schedule.getStartTime().toLocalDate();
        validateMemberHasActiveMembership(memberProfile.getId(), classDate);

        // Check existing booking
        Optional<ClassBooking> existingOpt = classBookingRepository.findByScheduleIdAndMemberProfileId(scheduleId, memberProfile.getId());
        if (existingOpt.isPresent()) {
            ClassBooking existing = existingOpt.get();
            if (existing.getStatus() == BookingStatus.CONFIRMED) {
                throw new BusinessRuleException("ALREADY_BOOKED", "You already have a confirmed booking for this class.");
            }
            if (existing.getStatus() == BookingStatus.WAITLISTED) {
                throw new BusinessRuleException("ALREADY_WAITLISTED", "You are already on the waitlist for this class at position #" + existing.getWaitlistPosition() + ".");
            }
        }

        long confirmedCount = classBookingRepository.countByScheduleIdAndStatus(scheduleId, BookingStatus.CONFIRMED);
        boolean hasSpot = confirmedCount < schedule.getCapacity();

        ClassBooking booking;
        if (existingOpt.isPresent()) {
            booking = existingOpt.get();
        } else {
            booking = ClassBooking.builder()
                    .schedule(schedule)
                    .memberProfile(memberProfile)
                    .build();
        }

        if (hasSpot) {
            booking.setStatus(BookingStatus.CONFIRMED);
            booking.setWaitlistPosition(null);
            booking.setCancelledAt(null);
            ClassBooking saved = classBookingRepository.save(booking);
            log.info("Member {} confirmed booking for class {} (ID: {})",
                    memberProfile.getMemberCode(), schedule.getGymClass().getName(), saved.getId());
            return BookClassResponse.builder()
                    .bookingId(saved.getId())
                    .scheduleId(schedule.getId())
                    .className(schedule.getGymClass().getName())
                    .status(BookingStatus.CONFIRMED)
                    .waitlistPosition(null)
                    .message("Booking confirmed! Your spot is reserved.")
                    .build();
        } else {
            int nextWaitlistPos = classBookingRepository.findMaxWaitlistPosition(scheduleId) + 1;
            booking.setStatus(BookingStatus.WAITLISTED);
            booking.setWaitlistPosition(nextWaitlistPos);
            booking.setCancelledAt(null);
            ClassBooking saved = classBookingRepository.save(booking);
            log.info("Class is full ({}/{}). Member {} added to waitlist at position #{}",
                    confirmedCount, schedule.getCapacity(), memberProfile.getMemberCode(), nextWaitlistPos);
            return BookClassResponse.builder()
                    .bookingId(saved.getId())
                    .scheduleId(schedule.getId())
                    .className(schedule.getGymClass().getName())
                    .status(BookingStatus.WAITLISTED)
                    .waitlistPosition(nextWaitlistPos)
                    .message("Class is currently full. You have been added to the waitlist at position #" + nextWaitlistPos + ".")
                    .build();
        }
    }

    @Transactional
    public void cancelBooking(UUID bookingId, String currentUserEmail) {
        User user = userRepository.findByEmail(currentUserEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + currentUserEmail));

        ClassBooking booking = classBookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        boolean isStaff = user.getRole() == Role.ROLE_SUPER_ADMIN || user.getRole() == Role.ROLE_ADMIN;
        boolean isOwner = booking.getMemberProfile().getUser().getId().equals(user.getId());

        if (!isStaff && !isOwner) {
            throw new BusinessRuleException("ACCESS_DENIED", "You cannot cancel another member's booking.");
        }

        if (booking.getStatus() == BookingStatus.CANCELLED) {
            return;
        }

        UUID scheduleId = booking.getSchedule().getId();
        BookingStatus oldStatus = booking.getStatus();
        Integer oldWaitlistPos = booking.getWaitlistPosition();

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setWaitlistPosition(null);
        booking.setCancelledAt(LocalDateTime.now());
        classBookingRepository.save(booking);

        if (oldStatus == BookingStatus.CONFIRMED) {
            log.info("Confirmed spot freed up for schedule {}. Checking waitlist...", scheduleId);
            Optional<ClassBooking> topWaitlistOpt = classBookingRepository.findFirstWaitlisted(scheduleId);
            if (topWaitlistOpt.isPresent()) {
                ClassBooking promoted = topWaitlistOpt.get();
                promoted.setStatus(BookingStatus.CONFIRMED);
                promoted.setWaitlistPosition(null);
                classBookingRepository.save(promoted);
                log.info("Promoted member {} from waitlist #1 to CONFIRMED for schedule {}",
                        promoted.getMemberProfile().getMemberCode(), scheduleId);

                // Shift remaining waitlist down by 1
                List<ClassBooking> remaining = classBookingRepository.findWaitlistedAfterPosition(scheduleId, 1);
                for (ClassBooking b : remaining) {
                    b.setWaitlistPosition(b.getWaitlistPosition() - 1);
                    classBookingRepository.save(b);
                }
            }
        } else if (oldStatus == BookingStatus.WAITLISTED && oldWaitlistPos != null) {
            List<ClassBooking> remaining = classBookingRepository.findWaitlistedAfterPosition(scheduleId, oldWaitlistPos);
            for (ClassBooking b : remaining) {
                b.setWaitlistPosition(b.getWaitlistPosition() - 1);
                classBookingRepository.save(b);
            }
        }
    }

    @Transactional(readOnly = true)
    public List<ClassBookingResponse> getMyBookings(String currentUserEmail) {
        User user = userRepository.findByEmail(currentUserEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + currentUserEmail));

        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new BusinessRuleException("NOT_A_MEMBER", "User has no member profile"));

        List<BookingStatus> activeStatuses = List.of(BookingStatus.CONFIRMED, BookingStatus.WAITLISTED);
        return classBookingRepository.findActiveByMemberProfileId(profile.getId(), activeStatuses)
                .stream()
                .map(this::toBookingResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ClassRosterResponse getScheduleRoster(UUID scheduleId) {
        ClassSchedule schedule = classScheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found: " + scheduleId));

        List<AttendeeDTO> confirmed = classBookingRepository.findConfirmedByScheduleId(scheduleId, BookingStatus.CONFIRMED)
                .stream()
                .map(this::toAttendeeDTO)
                .toList();

        List<AttendeeDTO> waitlist = classBookingRepository.findWaitlistedByScheduleId(scheduleId, BookingStatus.WAITLISTED)
                .stream()
                .map(this::toAttendeeDTO)
                .toList();

        return ClassRosterResponse.builder()
                .scheduleId(schedule.getId())
                .className(schedule.getGymClass().getName())
                .trainerName(schedule.getTrainer().getFirstName() + " " + schedule.getTrainer().getLastName())
                .room(schedule.getRoom())
                .startTime(schedule.getStartTime())
                .endTime(schedule.getEndTime())
                .capacity(schedule.getCapacity())
                .confirmedAttendees(confirmed)
                .waitlistAttendees(waitlist)
                .build();
    }

    private void validateMemberHasActiveMembership(UUID memberProfileId, LocalDate classDate) {
        List<MemberSubscription> subs = memberSubscriptionRepository.findByMemberProfileIdOrderByCreatedAtDesc(memberProfileId);
        boolean hasActive = subs.stream().anyMatch(s ->
                s.getStatus() == SubscriptionStatus.ACTIVE &&
                !s.getStartDate().isAfter(classDate) &&
                !s.getEndDate().isBefore(classDate)
        );

        if (!hasActive) {
            throw new BusinessRuleException(
                    "ACTIVE_MEMBERSHIP_REQUIRED",
                    "An active membership subscription covering " + classDate + " is required to book a gym class."
            );
        }
    }

    private GymClassResponse toGymClassResponse(GymClass c) {
        return GymClassResponse.builder()
                .id(c.getId())
                .name(c.getName())
                .description(c.getDescription())
                .category(c.getCategory())
                .defaultCapacity(c.getDefaultCapacity())
                .defaultDurationMinutes(c.getDefaultDurationMinutes())
                .active(c.isActive())
                .build();
    }

    private ClassScheduleResponse toScheduleResponse(ClassSchedule s, UUID currentMemberProfileId) {
        long confirmed = classBookingRepository.countByScheduleIdAndStatus(s.getId(), BookingStatus.CONFIRMED);
        long waitlist = classBookingRepository.countByScheduleIdAndStatus(s.getId(), BookingStatus.WAITLISTED);
        long available = Math.max(0, s.getCapacity() - confirmed);

        BookingStatus userStatus = null;
        Integer userWaitlistPos = null;
        if (currentMemberProfileId != null) {
            Optional<ClassBooking> bookingOpt = classBookingRepository.findByScheduleIdAndMemberProfileId(s.getId(), currentMemberProfileId);
            if (bookingOpt.isPresent()) {
                userStatus = bookingOpt.get().getStatus();
                userWaitlistPos = bookingOpt.get().getWaitlistPosition();
            }
        }

        return ClassScheduleResponse.builder()
                .id(s.getId())
                .gymClassId(s.getGymClass().getId())
                .className(s.getGymClass().getName())
                .classCategory(s.getGymClass().getCategory())
                .trainerId(s.getTrainer().getId())
                .trainerName(s.getTrainer().getFirstName() + " " + s.getTrainer().getLastName())
                .room(s.getRoom())
                .startTime(s.getStartTime())
                .endTime(s.getEndTime())
                .capacity(s.getCapacity())
                .confirmedCount(confirmed)
                .availableSpots(available)
                .waitlistCount(waitlist)
                .status(s.getStatus())
                .userBookingStatus(userStatus)
                .userWaitlistPosition(userWaitlistPos)
                .build();
    }

    private ClassBookingResponse toBookingResponse(ClassBooking b) {
        return ClassBookingResponse.builder()
                .bookingId(b.getId())
                .scheduleId(b.getSchedule().getId())
                .className(b.getSchedule().getGymClass().getName())
                .classCategory(b.getSchedule().getGymClass().getCategory())
                .trainerName(b.getSchedule().getTrainer().getFirstName() + " " + b.getSchedule().getTrainer().getLastName())
                .room(b.getSchedule().getRoom())
                .startTime(b.getSchedule().getStartTime())
                .endTime(b.getSchedule().getEndTime())
                .status(b.getStatus())
                .waitlistPosition(b.getWaitlistPosition())
                .bookedAt(b.getBookedAt())
                .build();
    }

    private AttendeeDTO toAttendeeDTO(ClassBooking b) {
        return AttendeeDTO.builder()
                .bookingId(b.getId())
                .memberProfileId(b.getMemberProfile().getId())
                .memberCode(b.getMemberProfile().getMemberCode())
                .memberName(b.getMemberProfile().getUser().getFirstName() + " " + b.getMemberProfile().getUser().getLastName())
                .phone(b.getMemberProfile().getUser().getPhone())
                .bookedAt(b.getBookedAt())
                .waitlistPosition(b.getWaitlistPosition())
                .build();
    }
}
