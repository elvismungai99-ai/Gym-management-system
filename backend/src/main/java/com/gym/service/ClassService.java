package com.gym.service;

import com.gym.dto.ClassDTOs.*;
import com.gym.entity.*;
import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClassService {

    private static final DateTimeFormatter CLASS_TIME_FMT = DateTimeFormatter.ofPattern("EEE MMM dd, HH:mm");

    private final GymClassRepository gymClassRepository;
    private final ClassScheduleRepository classScheduleRepository;
    private final ClassBookingRepository classBookingRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final MemberSubscriptionRepository memberSubscriptionRepository;
    private final UserRepository userRepository;

    @Autowired(required = false)
    private EmailService emailService;

    @Autowired(required = false)
    private AuditService auditService;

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
    public GymClassResponse updateClass(UUID classId, UpdateGymClassRequest request) {
        GymClass gymClass = gymClassRepository.findById(classId)
                .orElseThrow(() -> new ResourceNotFoundException("Class not found: " + classId));
        gymClass.setName(request.getName().trim());
        gymClass.setDescription(request.getDescription());
        gymClass.setCategory(request.getCategory().trim());
        gymClass.setDefaultCapacity(request.getDefaultCapacity() > 0 ? request.getDefaultCapacity() : 20);
        gymClass.setDefaultDurationMinutes(request.getDefaultDurationMinutes() > 0 ? request.getDefaultDurationMinutes() : 60);
        gymClass.setActive(request.isActive());
        GymClass saved = gymClassRepository.save(gymClass);
        return toGymClassResponse(saved);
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
        int weeks = Math.max(1, Math.min(12, request.getRepeatWeeks()));

        ClassSchedule firstSaved = null;
        for (int w = 0; w < weeks; w++) {
            ClassSchedule schedule = ClassSchedule.builder()
                    .gymClass(gymClass)
                    .trainer(trainer)
                    .room(room)
                    .startTime(request.getStartTime().plusWeeks(w))
                    .endTime(request.getEndTime().plusWeeks(w))
                    .capacity(capacity)
                    .status(ClassStatus.SCHEDULED)
                    .build();
            ClassSchedule saved = classScheduleRepository.save(schedule);
            if (firstSaved == null) {
                firstSaved = saved;
            }
        }

        log.info("Created {} class schedule(s) for {} with trainer {} starting {}",
                weeks, gymClass.getName(), trainer.getFirstName() + " " + trainer.getLastName(),
                firstSaved.getStartTime());

        return toScheduleResponse(firstSaved, null, 0L, 0L, 0L, null);
    }

    @Transactional(readOnly = true)
    public List<ClassScheduleResponse> getUpcomingSchedules(LocalDateTime from, LocalDateTime to, String currentUserEmail) {
        LocalDateTime queryFrom = from != null ? from : LocalDateTime.now();
        LocalDateTime queryTo = to != null ? to : queryFrom.plusDays(30);

        List<ClassSchedule> schedules = classScheduleRepository.findUpcomingSchedules(queryFrom, queryTo, ClassStatus.CANCELLED);
        if (schedules.isEmpty()) {
            return List.of();
        }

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

        List<UUID> scheduleIds = schedules.stream().map(ClassSchedule::getId).toList();

        // Batch-load booking counts in 1 query instead of 2N queries
        Map<UUID, Map<BookingStatus, Long>> countMap = new HashMap<>();
        for (Object[] row : classBookingRepository.countByScheduleIdsGroupedByStatus(scheduleIds)) {
            UUID schedId = (UUID) row[0];
            BookingStatus status = (BookingStatus) row[1];
            Long count = (Long) row[2];
            countMap.computeIfAbsent(schedId, k -> new EnumMap<>(BookingStatus.class)).put(status, count);
        }

        // Batch-load current member's bookings in 1 query instead of N queries
        Map<UUID, ClassBooking> memberBookings = new HashMap<>();
        if (currentMemberProfileId != null) {
            for (ClassBooking b : classBookingRepository.findByScheduleIdsAndMemberProfileId(scheduleIds, currentMemberProfileId)) {
                memberBookings.put(b.getSchedule().getId(), b);
            }
        }

        final UUID memberProfileId = currentMemberProfileId;
        return schedules.stream()
                .map(s -> {
                    Map<BookingStatus, Long> counts = countMap.getOrDefault(s.getId(), Collections.emptyMap());
                    long confirmed = counts.getOrDefault(BookingStatus.CONFIRMED, 0L);
                    long attended = counts.getOrDefault(BookingStatus.ATTENDED, 0L);
                    long waitlist = counts.getOrDefault(BookingStatus.WAITLISTED, 0L);
                    return toScheduleResponse(s, memberBookings.get(s.getId()), confirmed, attended, waitlist, memberProfileId);
                })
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

        long confirmedCount = classBookingRepository.countByScheduleIdAndStatus(scheduleId, BookingStatus.CONFIRMED)
                + classBookingRepository.countByScheduleIdAndStatus(scheduleId, BookingStatus.ATTENDED);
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

                if (emailService != null && promoted.getMemberProfile().getUser() != null) {
                    ClassSchedule sched = promoted.getSchedule();
                    emailService.sendWaitlistPromotedEmail(
                            promoted.getMemberProfile().getUser().getEmail(),
                            promoted.getMemberProfile().getUser().getFullName(),
                            sched.getGymClass().getName(),
                            sched.getStartTime().format(CLASS_TIME_FMT),
                            sched.getRoom()
                    );
                }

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

    @Transactional
    public void cancelSchedule(UUID scheduleId, String currentUserEmail) {
        User actor = userRepository.findByEmail(currentUserEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + currentUserEmail));
        ClassSchedule schedule = classScheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found: " + scheduleId));

        boolean isAdmin = actor.getRole() == Role.ROLE_SUPER_ADMIN || actor.getRole() == Role.ROLE_ADMIN;
        boolean isAssignedTrainer = actor.getRole() == Role.ROLE_TRAINER && schedule.getTrainer().getId().equals(actor.getId());
        if (!isAdmin && !isAssignedTrainer) {
            throw new AccessDeniedException("Only admins or the assigned trainer can cancel this session.");
        }

        if (schedule.getStatus() == ClassStatus.CANCELLED) {
            return;
        }
        schedule.setStatus(ClassStatus.CANCELLED);
        classScheduleRepository.save(schedule);

        List<ClassBooking> affected = classBookingRepository.findByScheduleIdAndStatusIn(
                scheduleId, List.of(BookingStatus.CONFIRMED, BookingStatus.WAITLISTED));
        String formattedTime = schedule.getStartTime().format(CLASS_TIME_FMT);
        for (ClassBooking b : affected) {
            b.setStatus(BookingStatus.CANCELLED);
            b.setWaitlistPosition(null);
            b.setCancelledAt(LocalDateTime.now());
            classBookingRepository.save(b);
            if (emailService != null && b.getMemberProfile().getUser() != null) {
                emailService.sendClassCancelledEmail(
                        b.getMemberProfile().getUser().getEmail(),
                        b.getMemberProfile().getUser().getFullName(),
                        schedule.getGymClass().getName(),
                        formattedTime
                );
            }
        }
        if (auditService != null) {
            auditService.log("CLASS_SCHEDULE_CANCELLED", "CLASS_SCHEDULE", scheduleId.toString(),
                    String.format("Cancelled %s on %s (%d booking(s) cancelled)", schedule.getGymClass().getName(), formattedTime, affected.size()),
                    actor.getEmail(), actor.getRole().name());
        }
    }

    @Transactional
    public AttendeeDTO markBookingAttendance(UUID bookingId, boolean attended, String currentUserEmail) {
        User actor = userRepository.findByEmail(currentUserEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + currentUserEmail));
        ClassBooking booking = classBookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found: " + bookingId));

        boolean isAdmin = actor.getRole() == Role.ROLE_SUPER_ADMIN || actor.getRole() == Role.ROLE_ADMIN;
        boolean isAssignedTrainer = actor.getRole() == Role.ROLE_TRAINER
                && booking.getSchedule().getTrainer().getId().equals(actor.getId());
        if (!isAdmin && !isAssignedTrainer) {
            throw new AccessDeniedException("Only admins or the assigned trainer can mark class attendance.");
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED && booking.getStatus() != BookingStatus.ATTENDED) {
            throw new BusinessRuleException("INVALID_BOOKING_STATUS", "Only confirmed bookings can be marked as attended.");
        }
        booking.setStatus(attended ? BookingStatus.ATTENDED : BookingStatus.CONFIRMED);
        ClassBooking saved = classBookingRepository.save(booking);
        return toAttendeeDTO(saved);
    }

    @Transactional(readOnly = true)
    public ClassRosterResponse getScheduleRoster(UUID scheduleId) {
        ClassSchedule schedule = classScheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new ResourceNotFoundException("Schedule not found: " + scheduleId));

        List<AttendeeDTO> confirmed = classBookingRepository.findByScheduleIdAndStatusIn(
                        scheduleId, List.of(BookingStatus.CONFIRMED, BookingStatus.ATTENDED))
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

    private ClassScheduleResponse toScheduleResponse(ClassSchedule s, ClassBooking userBooking,
                                                     long confirmed, long attended, long waitlist, UUID currentMemberProfileId) {
        long occupied = confirmed + attended;
        long available = Math.max(0, s.getCapacity() - occupied);

        BookingStatus userStatus = userBooking != null ? userBooking.getStatus() : null;
        Integer userWaitlistPos = userBooking != null ? userBooking.getWaitlistPosition() : null;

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
                .confirmedCount(occupied)
                .attendedCount(attended)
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
                .status(b.getStatus())
                .build();
    }
}

