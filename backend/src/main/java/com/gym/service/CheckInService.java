package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.CheckInDTOs.*;
import com.gym.entity.*;
import com.gym.repository.CheckInRepository;
import com.gym.repository.MemberProfileRepository;
import com.gym.repository.MemberSubscriptionRepository;
import com.gym.repository.TrainerCheckInRepository;
import com.gym.repository.UserRepository;
import com.gym.repository.WaiverSignatureRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CheckInService {

    /** Membership states that grant entry without manager intervention. */
    static final Set<String> ACCESS_GRANTING_STATUSES = Set.of("ACTIVE", "EXPIRING_SOON");

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final MemberProfileRepository memberProfileRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final CheckInRepository checkInRepository;
    private final TrainerCheckInRepository trainerCheckInRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    @Autowired(required = false)
    private WaiverSignatureRepository waiverSignatureRepository;

    @Autowired(required = false)
    private QrPassService qrPassService;

    /** Re-entry within this window is treated as an accidental double scan / pass sharing. */
    @Value("${gym.check-in.duplicate-window-minutes:10}")
    private long duplicateWindowMinutes = 10;

    @Value("${gym.check-in.expiring-soon-days:7}")
    private long expiringSoonDays = 7;

    @Value("${gym.check-in.search-limit:25}")
    private int searchResultLimit = 25;

    @Transactional(readOnly = true)
    public List<MemberSearchResponse> searchMembers(String query) {
        PageRequest firstPage = PageRequest.of(0, Math.max(1, searchResultLimit));
        String trimmed = query == null ? "" : query.trim();
        if (trimmed.length() > 100) {
            trimmed = trimmed.substring(0, 100);
        }

        List<MemberProfile> profiles = trimmed.isEmpty()
                ? memberProfileRepository.findAllPaged(firstPage).getContent()
                : memberProfileRepository.searchMembersPaged(trimmed, firstPage).getContent();

        if (profiles.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = profiles.stream().map(MemberProfile::getId).toList();
        Map<UUID, List<MemberSubscription>> subsByMember = subscriptionRepository.findByMemberProfileIdsWithPlan(ids)
                .stream()
                .collect(Collectors.groupingBy(s -> s.getMemberProfile().getId()));
        Map<UUID, LocalDateTime> latestCheckInByMember = new HashMap<>();
        for (Object[] row : checkInRepository.findLatestCheckInTimeByMemberIds(ids)) {
            latestCheckInByMember.put((UUID) row[0], (LocalDateTime) row[1]);
        }
        Set<UUID> signedWaivers = waiverSignatureRepository != null
                ? new HashSet<>(waiverSignatureRepository.findSignedMemberIds(ids, WaiverSignature.CURRENT_VERSION))
                : Collections.emptySet();

        return profiles.stream()
                .map(p -> mapToSearchResponse(
                        p,
                        subsByMember.getOrDefault(p.getId(), Collections.emptyList()),
                        latestCheckInByMember.get(p.getId()),
                        signedWaivers.contains(p.getId())))
                .collect(Collectors.toList());
    }

    /**
     * Computes the member's current access status. A subscription grants access only if it
     * covers today; a renewal chained to start in the future does not mask an expired one.
     */
    MembershipAccess resolveAccess(MemberProfile profile) {
        return resolveAccess(subscriptionRepository.findByMemberProfileIdOrderByCreatedAtDesc(profile.getId()));
    }

    MembershipAccess resolveAccess(List<MemberSubscription> subs) {
        if (subs == null || subs.isEmpty()) {
            return new MembershipAccess("NO_PLAN", "None", null, 0L);
        }

        LocalDate today = LocalDate.now();

        // 1. A frozen / past-due / cancelled subscription covering today takes precedence
        Optional<MemberSubscription> covering = subs.stream()
                .filter(s -> !s.getStartDate().isAfter(today) && !s.getEndDate().isBefore(today))
                .filter(s -> s.getStatus() != SubscriptionStatus.EXPIRED)
                .max(Comparator.comparing(MemberSubscription::getEndDate));

        if (covering.isPresent()) {
            MemberSubscription sub = covering.get();
            LocalDate effectiveEnd = latestChainedEnd(subs, sub);
            long daysRemaining = Math.max(0, ChronoUnit.DAYS.between(today, effectiveEnd));
            String status = switch (sub.getStatus()) {
                case FROZEN -> "FROZEN";
                case PAST_DUE -> "PAST_DUE";
                case CANCELLED -> "CANCELLED";
                default -> daysRemaining <= expiringSoonDays ? "EXPIRING_SOON" : "ACTIVE";
            };
            return new MembershipAccess(status, sub.getPlan().getName(), effectiveEnd,
                    ACCESS_GRANTING_STATUSES.contains(status) ? daysRemaining : 0L);
        }

        // 2. Nothing covers today: either it lapsed or the next one has not started yet
        MemberSubscription latest = subs.stream().max(Comparator.comparing(MemberSubscription::getEndDate)).get();
        if (latest.getStartDate().isAfter(today) && latest.getStatus() == SubscriptionStatus.ACTIVE) {
            return new MembershipAccess("NOT_STARTED", latest.getPlan().getName(), latest.getEndDate(), 0L);
        }
        String status = latest.getStatus() == SubscriptionStatus.CANCELLED ? "CANCELLED" : "EXPIRED";
        return new MembershipAccess(status, latest.getPlan().getName(), latest.getEndDate(), 0L);
    }

    /** Follows active renewals that start the day after the current period ends. */
    private LocalDate latestChainedEnd(List<MemberSubscription> subs, MemberSubscription current) {
        LocalDate end = current.getEndDate();
        boolean extended = true;
        while (extended) {
            extended = false;
            for (MemberSubscription s : subs) {
                if (s.getStatus() == SubscriptionStatus.ACTIVE && !s.getStartDate().isAfter(end.plusDays(1)) && s.getEndDate().isAfter(end)) {
                    end = s.getEndDate();
                    extended = true;
                }
            }
        }
        return end;
    }

    private MemberSearchResponse mapToSearchResponse(MemberProfile profile,
                                                     List<MemberSubscription> subs,
                                                     LocalDateTime lastCheckIn,
                                                     boolean waiverSigned) {
        User user = profile.getUser();
        MembershipAccess access = resolveAccess(subs);
        String trainerName = profile.getAssignedTrainer() != null ? profile.getAssignedTrainer().getFullName() : "Unassigned";

        return MemberSearchResponse.builder()
                .memberProfileId(profile.getId())
                .userId(user.getId())
                .memberCode(profile.getMemberCode())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .email(user.getEmail())
                .avatarUrl(user.getAvatarUrl())
                .subscriptionStatus(access.status())
                .planName(access.planName())
                .planEndDate(access.endDate())
                .daysRemaining(access.daysRemaining())
                .assignedTrainerName(trainerName)
                .lastCheckIn(lastCheckIn)
                .accessGranted(ACCESS_GRANTING_STATUSES.contains(access.status()))
                .waiverSigned(waiverSigned)
                .build();
    }

    /**
     * Admits a member. Members without a valid membership are refused with a structured
     * CHECK_IN_DENIED error; a Front Office ADMIN may override with a mandatory reason, and
     * both outcomes are written to the audit log. Super Admin has view-only oversight and cannot check in members.
     */
    @Transactional
    public CheckInResponse processCheckIn(CheckInRequest request, String staffEmail) {
        MemberProfile profile = memberProfileRepository.findById(request.getMemberProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));

        User staff = staffEmail != null ? userRepository.findByEmail(staffEmail).orElse(null) : null;
        if (staff != null && staff.getRole() == Role.ROLE_SUPER_ADMIN) {
            throw new AccessDeniedException("Super Admin has view-only oversight on attendance and cannot tick the gym members attendance register. Only Front Office Admin can check in members.");
        }
        boolean staffCanOverride = staff != null && staff.getRole() == Role.ROLE_ADMIN;
        String memberName = profile.getUser().getFullName();

        // 1. Duplicate scan protection
        LocalDateTime windowStart = LocalDateTime.now().minusMinutes(duplicateWindowMinutes);
        if (checkInRepository.existsByMemberProfileIdAndCheckInTimeAfter(profile.getId(), windowStart)) {
            String lastTime = checkInRepository.findTopByMemberProfileIdOrderByCheckInTimeDesc(profile.getId())
                    .map(c -> c.getCheckInTime().format(TIME_FORMAT)).orElse("moments ago");
            throw new BusinessRuleException("DUPLICATE_CHECK_IN",
                    memberName + " was already checked in at " + lastTime + ".",
                    Map.of("memberName", memberName));
        }

        // 2. Membership access enforcement
        MembershipAccess access = resolveAccess(profile);
        boolean granted = ACCESS_GRANTING_STATUSES.contains(access.status());
        boolean overriding = false;

        if (!granted) {
            boolean overrideRequested = Boolean.TRUE.equals(request.getOverride());
            String reason = request.getOverrideReason() != null ? request.getOverrideReason().trim() : "";

            if (!overrideRequested) {
                auditService.log("CHECK_IN_DENIED", "MEMBER", profile.getId().toString(),
                        String.format("Entry refused for %s (%s): membership status %s",
                                memberName, profile.getMemberCode(), access.status()),
                        staffEmail != null ? staffEmail : "SYSTEM", staff != null ? staff.getRole().name() : "SYSTEM");

                Map<String, Object> details = new LinkedHashMap<>();
                details.put("subscriptionStatus", access.status());
                details.put("memberName", memberName);
                details.put("memberCode", profile.getMemberCode());
                details.put("planName", access.planName());
                details.put("canOverride", staffCanOverride);
                throw new BusinessRuleException("CHECK_IN_DENIED", denialMessage(memberName, access.status()), details);
            }

            if (!staffCanOverride) {
                throw new AccessDeniedException("Only administrators can override a denied check-in.");
            }
            if (reason.length() < 3) {
                throw new IllegalArgumentException("An override reason is required.");
            }
            overriding = true;
        }

        CheckIn checkIn = CheckIn.builder()
                .memberProfile(profile)
                .checkedInByUser(staff)
                .notes(request.getNotes())
                .accessOverride(overriding)
                .overrideReason(overriding ? request.getOverrideReason().trim() : null)
                .build();

        // Flush so the DB-generated check-in timestamp is present in the response
        CheckIn saved = checkInRepository.saveAndFlush(checkIn);

        if (overriding) {
            log.warn("[AUDIT] CHECK_IN_OVERRIDE member={} status={} by={}", profile.getMemberCode(), access.status(), staffEmail);
            auditService.log("CHECK_IN_OVERRIDE", "MEMBER", profile.getId().toString(),
                    String.format("Manager override admitted %s (%s) with status %s. Reason: %s",
                            memberName, profile.getMemberCode(), access.status(), saved.getOverrideReason()),
                    staffEmail, staff.getRole().name());
        }

        return mapToCheckInResponse(saved, access.status());
    }

    private static String denialMessage(String memberName, String status) {
        return switch (status) {
            case "EXPIRED" -> memberName + "'s membership has expired. Please renew before entry.";
            case "FROZEN" -> memberName + "'s membership is currently frozen.";
            case "PAST_DUE" -> memberName + " has an outstanding payment. Please settle the balance before entry.";
            case "CANCELLED" -> memberName + "'s membership has been cancelled.";
            case "NOT_STARTED" -> memberName + "'s membership has not started yet.";
            default -> memberName + " does not have an active membership.";
        };
    }

    @Transactional
    public CheckInResponse checkInByQr(QrCheckInRequest request, String staffEmail) {
        String raw = request.getQrPayload();
        String memberCode = (qrPassService != null
                ? qrPassService.resolveMemberCode(raw)
                : Optional.ofNullable(raw).map(String::trim).map(String::toUpperCase))
                .orElseThrow(() -> new IllegalArgumentException("QR pass or member code is required."));

        MemberProfile profile = memberProfileRepository.findByMemberCode(memberCode)
                .orElseThrow(() -> new ResourceNotFoundException("No member found for code: " + memberCode));

        CheckInRequest delegated = new CheckInRequest();
        delegated.setMemberProfileId(profile.getId());
        delegated.setNotes(request.getNotes() != null ? request.getNotes() : "QR pass check-in");
        delegated.setOverride(request.getOverride());
        delegated.setOverrideReason(request.getOverrideReason());
        return processCheckIn(delegated, staffEmail);
    }

    @Transactional
    public CheckInResponse checkOut(UUID checkInId, String staffEmail) {
        User staff = staffEmail != null ? userRepository.findByEmail(staffEmail).orElse(null) : null;
        if (staff != null && staff.getRole() == Role.ROLE_SUPER_ADMIN) {
            throw new AccessDeniedException("Super Admin has view-only oversight on attendance.");
        }
        CheckIn checkIn = checkInRepository.findById(checkInId)
                .orElseThrow(() -> new ResourceNotFoundException("Check-in record not found"));
        if (checkIn.getCheckOutTime() == null) {
            checkIn.setCheckOutTime(LocalDateTime.now());
            checkIn = checkInRepository.saveAndFlush(checkIn);
        }
        return mapToCheckInResponse(checkIn, null);
    }

    @Transactional(readOnly = true)
    public List<CheckInResponse> getActiveOnFloor() {
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        return checkInRepository.findActiveOnFloor(startOfDay).stream()
                .map(c -> mapToCheckInResponse(c, null))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<CheckInResponse> getTodayCheckIns() {
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        LocalDateTime endOfDay = LocalDate.now().atTime(LocalTime.MAX);

        return checkInRepository.findByCheckInTimeBetweenOrderByCheckInTimeDesc(startOfDay, endOfDay)
                .stream()
                .map(c -> mapToCheckInResponse(c, null))
                .collect(Collectors.toList());
    }

    @Transactional
    public TrainerRegisterEntry clockInTrainer(UUID trainerId, String notes, String staffEmail) {
        User staff = staffEmail != null ? userRepository.findByEmail(staffEmail).orElse(null) : null;
        if (staff == null || staff.getRole() != Role.ROLE_ADMIN) {
            throw new AccessDeniedException("Only Front Office Administrators (ROLE_ADMIN) can tick the trainer attendance register. Super Admin has view-only oversight.");
        }

        User trainer = userRepository.findById(trainerId)
                .orElseThrow(() -> new ResourceNotFoundException("Trainer not found"));
        if (trainer.getRole() != Role.ROLE_TRAINER) {
            throw new IllegalArgumentException("User is not a Trainer.");
        }
        if (trainer.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessRuleException("TRAINER_NOT_AUTHORIZED",
                    trainer.getFullName() + " is not yet authorized as an active Trainer.",
                    Map.of("trainerName", trainer.getFullName(), "status", trainer.getStatus().name()));
        }

        LocalDate today = LocalDate.now();
        Optional<TrainerCheckIn> existing = trainerCheckInRepository.findByTrainerIdAndCheckInDate(trainerId, today);
        if (existing.isPresent()) {
            throw new BusinessRuleException("DUPLICATE_TRAINER_CLOCK_IN",
                    trainer.getFullName() + " has already been ticked in on today's attendance register.",
                    Map.of("trainerName", trainer.getFullName()));
        }

        TrainerCheckIn record = TrainerCheckIn.builder()
                .trainer(trainer)
                .checkInDate(today)
                .checkInTime(LocalDateTime.now())
                .checkedInByUser(staff)
                .notes(notes)
                .build();
        TrainerCheckIn saved = trainerCheckInRepository.saveAndFlush(record);

        auditService.log("TRAINER_CLOCKED_IN", "USER", trainer.getId().toString(),
                String.format("Trainer %s clocked in on attendance register by %s", trainer.getFullName(), staff.getFullName()),
                staff.getEmail(), staff.getRole().name());

        return mapToTrainerRegisterEntry(trainer, saved, today);
    }

    @Transactional
    public TrainerRegisterEntry clockOutTrainer(UUID trainerId, String staffEmail) {
        User staff = staffEmail != null ? userRepository.findByEmail(staffEmail).orElse(null) : null;
        if (staff == null || staff.getRole() != Role.ROLE_ADMIN) {
            throw new AccessDeniedException("Only Front Office Administrators (ROLE_ADMIN) can update the trainer attendance register. Super Admin has view-only oversight.");
        }

        User trainer = userRepository.findById(trainerId)
                .orElseThrow(() -> new ResourceNotFoundException("Trainer not found"));

        LocalDate today = LocalDate.now();
        TrainerCheckIn record = trainerCheckInRepository.findByTrainerIdAndCheckInDate(trainerId, today)
                .orElseThrow(() -> new BusinessRuleException("TRAINER_NOT_CLOCKED_IN",
                        trainer.getFullName() + " has not clocked in today.",
                        Map.of("trainerName", trainer.getFullName())));

        record.setCheckOutTime(LocalDateTime.now());
        TrainerCheckIn saved = trainerCheckInRepository.saveAndFlush(record);

        auditService.log("TRAINER_CLOCKED_OUT", "USER", trainer.getId().toString(),
                String.format("Trainer %s clocked out on attendance register by %s", trainer.getFullName(), staff.getFullName()),
                staff.getEmail(), staff.getRole().name());

        return mapToTrainerRegisterEntry(trainer, saved, today);
    }

    @Transactional(readOnly = true)
    public AttendanceRegisterResponse getAttendanceRegister(LocalDate date) {
        LocalDate targetDate = date != null ? date : LocalDate.now();
        LocalDateTime startOfDay = targetDate.atStartOfDay();
        LocalDateTime endOfDay = targetDate.atTime(LocalTime.MAX);

        // 1. Trainer register entries
        List<User> trainers = userRepository.findByRole(Role.ROLE_TRAINER);
        Map<UUID, TrainerCheckIn> trainerRecordsById = trainerCheckInRepository
                .findByCheckInDateOrderByCheckInTimeDesc(targetDate)
                .stream()
                .collect(Collectors.toMap(t -> t.getTrainer().getId(), t -> t, (a, b) -> a));

        List<TrainerRegisterEntry> trainerEntries = trainers.stream()
                .map(t -> mapToTrainerRegisterEntry(t, trainerRecordsById.get(t.getId()), targetDate))
                .collect(Collectors.toList());

        int presentTrainers = (int) trainerEntries.stream().filter(TrainerRegisterEntry::isCheckedInToday).count();

        // 2. Member register entries with batch-loaded progress & value-for-money metrics (O(1) queries)
        List<CheckIn> dayMemberCheckIns = checkInRepository.findByCheckInTimeBetweenOrderByCheckInTimeDesc(startOfDay, endOfDay);
        Map<UUID, CheckIn> latestDayCheckInByMember = new LinkedHashMap<>();
        for (CheckIn ci : dayMemberCheckIns) {
            latestDayCheckInByMember.putIfAbsent(ci.getMemberProfile().getId(), ci);
        }

        List<MemberProfile> profiles = memberProfileRepository.findAllPaged(PageRequest.of(0, 1000)).getContent();
        List<UUID> memberIds = profiles.stream().map(MemberProfile::getId).toList();

        Map<UUID, List<MemberSubscription>> subsByMember = memberIds.isEmpty()
                ? Collections.emptyMap()
                : subscriptionRepository.findByMemberProfileIdsWithPlan(memberIds).stream()
                        .collect(Collectors.groupingBy(s -> s.getMemberProfile().getId()));

        Map<UUID, Long> totalCheckInsByMember = new HashMap<>();
        if (!memberIds.isEmpty()) {
            for (Object[] row : checkInRepository.countTotalByMemberIds(memberIds)) {
                totalCheckInsByMember.put((UUID) row[0], (Long) row[1]);
            }
        }

        LocalDate earliestSubStart = subsByMember.values().stream()
                .flatMap(List::stream)
                .map(MemberSubscription::getStartDate)
                .filter(Objects::nonNull)
                .min(LocalDate::compareTo)
                .orElse(targetDate);

        Map<UUID, List<LocalDateTime>> checkInTimestampsByMember = new HashMap<>();
        if (!memberIds.isEmpty()) {
            for (Object[] row : checkInRepository.findCheckInTimestampsForMembersSince(memberIds, earliestSubStart.atStartOfDay())) {
                checkInTimestampsByMember
                        .computeIfAbsent((UUID) row[0], k -> new ArrayList<>())
                        .add((LocalDateTime) row[1]);
            }
        }

        List<MemberRegisterEntry> memberEntries = profiles.stream()
                .map(profile -> mapToMemberRegisterEntry(
                        profile,
                        latestDayCheckInByMember.get(profile.getId()),
                        subsByMember.getOrDefault(profile.getId(), Collections.emptyList()),
                        totalCheckInsByMember.getOrDefault(profile.getId(), 0L),
                        checkInTimestampsByMember.getOrDefault(profile.getId(), Collections.emptyList()),
                        targetDate))
                .collect(Collectors.toList());

        int presentMembers = (int) memberEntries.stream().filter(MemberRegisterEntry::isCheckedInToday).count();

        return AttendanceRegisterResponse.builder()
                .date(targetDate)
                .totalTrainers(trainerEntries.size())
                .presentTrainers(presentTrainers)
                .totalMembers(memberEntries.size())
                .presentMembers(presentMembers)
                .trainers(trainerEntries)
                .members(memberEntries)
                .build();
    }

    private TrainerRegisterEntry mapToTrainerRegisterEntry(User trainer, TrainerCheckIn record, LocalDate referenceDate) {
        LocalDate monthStart = referenceDate.withDayOfMonth(1);
        LocalDate monthEnd = referenceDate.withDayOfMonth(referenceDate.lengthOfMonth());
        long monthlyClockIns = trainerCheckInRepository.countByTrainerIdAndCheckInDateBetween(trainer.getId(), monthStart, monthEnd);
        long assignedMembers = memberProfileRepository.countByAssignedTrainerId(trainer.getId());

        return TrainerRegisterEntry.builder()
                .trainerId(trainer.getId())
                .fullName(trainer.getFullName())
                .email(trainer.getEmail())
                .phone(trainer.getPhone())
                .status(trainer.getStatus())
                .checkedInToday(record != null)
                .checkInId(record != null ? record.getId() : null)
                .checkInTime(record != null ? record.getCheckInTime() : null)
                .checkOutTime(record != null ? record.getCheckOutTime() : null)
                .checkedInBy(record != null && record.getCheckedInByUser() != null ? record.getCheckedInByUser().getFullName() : null)
                .notes(record != null ? record.getNotes() : null)
                .monthlyClockIns(monthlyClockIns)
                .assignedMembersCount(assignedMembers)
                .build();
    }

    private MemberRegisterEntry mapToMemberRegisterEntry(MemberProfile profile,
                                                         CheckIn dayCheckIn,
                                                         List<MemberSubscription> subs,
                                                         long totalCheckIns,
                                                         List<LocalDateTime> memberTimestamps,
                                                         LocalDate referenceDate) {
        User user = profile.getUser();
        MembershipAccess access = resolveAccess(subs);

        BigDecimal planPrice = BigDecimal.ZERO;
        long subscriptionCheckIns = 0;
        double attendanceRatePercent = 0.0;
        BigDecimal costPerVisit = BigDecimal.ZERO;

        Optional<MemberSubscription> activeOrLatest = subs.stream()
                .filter(s -> !s.getStartDate().isAfter(referenceDate) && !s.getEndDate().isBefore(referenceDate))
                .findFirst()
                .or(() -> subs.stream().findFirst());

        if (activeOrLatest.isPresent()) {
            MemberSubscription sub = activeOrLatest.get();
            planPrice = sub.getPlan() != null && sub.getPlan().getPrice() != null ? sub.getPlan().getPrice() : BigDecimal.ZERO;
            LocalDateTime subStart = sub.getStartDate().atStartOfDay();
            LocalDateTime subEnd = sub.getEndDate().atTime(LocalTime.MAX);
            subscriptionCheckIns = memberTimestamps.stream()
                    .filter(ts -> !ts.isBefore(subStart) && !ts.isAfter(subEnd))
                    .count();

            LocalDate effectiveDay = referenceDate.isBefore(sub.getEndDate()) ? referenceDate : sub.getEndDate();
            long elapsedDays = Math.max(1L, ChronoUnit.DAYS.between(sub.getStartDate(), effectiveDay) + 1L);
            attendanceRatePercent = Math.min(100.0, Math.round((subscriptionCheckIns * 1000.0) / elapsedDays) / 10.0);
            if (subscriptionCheckIns > 0) {
                costPerVisit = planPrice.divide(BigDecimal.valueOf(subscriptionCheckIns), 0, RoundingMode.HALF_UP);
            } else {
                costPerVisit = planPrice;
            }
        }

        String trainerName = profile.getAssignedTrainer() != null ? profile.getAssignedTrainer().getFullName() : "Unassigned";

        return MemberRegisterEntry.builder()
                .memberProfileId(profile.getId())
                .userId(user.getId())
                .memberCode(profile.getMemberCode())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .assignedTrainerName(trainerName)
                .subscriptionStatus(access.status())
                .planName(access.planName())
                .planPrice(planPrice)
                .planEndDate(access.endDate())
                .daysRemaining(access.daysRemaining())
                .accessGranted(ACCESS_GRANTING_STATUSES.contains(access.status()))
                .checkedInToday(dayCheckIn != null)
                .todayCheckInTime(dayCheckIn != null ? dayCheckIn.getCheckInTime() : null)
                .checkedInBy(dayCheckIn != null && dayCheckIn.getCheckedInByUser() != null ? dayCheckIn.getCheckedInByUser().getFullName() : null)
                .subscriptionCheckIns(subscriptionCheckIns)
                .totalCheckIns(totalCheckIns)
                .attendanceRatePercent(attendanceRatePercent)
                .costPerVisit(costPerVisit)
                .build();
    }

    private CheckInResponse mapToCheckInResponse(CheckIn c, String subscriptionStatus) {
        return CheckInResponse.builder()
                .id(c.getId())
                .memberProfileId(c.getMemberProfile().getId())
                .memberCode(c.getMemberProfile().getMemberCode())
                .memberName(c.getMemberProfile().getUser().getFullName())
                .phone(c.getMemberProfile().getUser().getPhone())
                .checkInTime(c.getCheckInTime())
                .checkOutTime(c.getCheckOutTime())
                .checkedInBy(c.getCheckedInByUser() != null ? c.getCheckedInByUser().getFullName() : "System")
                .notes(c.getNotes())
                .accessOverride(c.isAccessOverride())
                .overrideReason(c.getOverrideReason())
                .subscriptionStatus(subscriptionStatus)
                .build();
    }

    record MembershipAccess(String status, String planName, LocalDate endDate, Long daysRemaining) {}
}
