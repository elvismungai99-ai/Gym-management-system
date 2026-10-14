package com.gym.service;

import com.gym.dto.CheckInDTOs.*;
import com.gym.entity.*;
import com.gym.repository.CheckInRepository;
import com.gym.repository.MemberProfileRepository;
import com.gym.repository.MemberSubscriptionRepository;
import com.gym.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CheckInService {

    private final MemberProfileRepository memberProfileRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final CheckInRepository checkInRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public List<MemberSearchResponse> searchMembers(String query) {
        List<MemberProfile> profiles = (query == null || query.trim().isEmpty())
                ? memberProfileRepository.findAll()
                : memberProfileRepository.searchMembers(query.trim());

        return profiles.stream().map(this::mapToSearchResponse).collect(Collectors.toList());
    }

    private MemberSearchResponse mapToSearchResponse(MemberProfile profile) {
        User user = profile.getUser();
        Optional<MemberSubscription> latestSub = subscriptionRepository.findTopByMemberProfileIdOrderByEndDateDesc(profile.getId());
        Optional<CheckIn> lastCheckIn = checkInRepository.findTopByMemberProfileIdOrderByCheckInTimeDesc(profile.getId());

        String status = "NO_PLAN";
        String planName = "None";
        LocalDate endDate = null;
        Long daysRemaining = 0L;

        if (latestSub.isPresent()) {
            MemberSubscription sub = latestSub.get();
            planName = sub.getPlan().getName();
            endDate = sub.getEndDate();
            LocalDate today = LocalDate.now();

            if (sub.getStatus() == SubscriptionStatus.FROZEN) {
                status = "FROZEN";
                daysRemaining = endDate != null && endDate.isAfter(today) ? ChronoUnit.DAYS.between(today, endDate) : 0L;
            } else if (sub.getStatus() == SubscriptionStatus.PAST_DUE) {
                status = "PAST_DUE";
                daysRemaining = 0L;
            } else if (sub.getStatus() == SubscriptionStatus.CANCELLED) {
                status = "CANCELLED";
                daysRemaining = 0L;
            } else if (sub.getStatus() == SubscriptionStatus.EXPIRED || (endDate != null && today.isAfter(endDate))) {
                status = "EXPIRED";
                daysRemaining = 0L;
            } else {
                daysRemaining = endDate != null ? ChronoUnit.DAYS.between(today, endDate) : 0L;
                if (daysRemaining <= 7) {
                    status = "EXPIRING_SOON";
                } else {
                    status = "ACTIVE";
                }
            }
        }

        String trainerName = profile.getAssignedTrainer() != null ? profile.getAssignedTrainer().getFullName() : "Unassigned";

        return MemberSearchResponse.builder()
                .memberProfileId(profile.getId())
                .userId(user.getId())
                .memberCode(profile.getMemberCode())
                .fullName(user.getFullName())
                .phone(user.getPhone())
                .email(user.getEmail())
                .avatarUrl(user.getAvatarUrl())
                .subscriptionStatus(status)
                .planName(planName)
                .planEndDate(endDate)
                .daysRemaining(daysRemaining)
                .assignedTrainerName(trainerName)
                .lastCheckIn(lastCheckIn.map(CheckIn::getCheckInTime).orElse(null))
                .build();
    }

    @Transactional
    public CheckInResponse processCheckIn(CheckInRequest request, String staffEmail) {
        MemberProfile profile = memberProfileRepository.findById(request.getMemberProfileId())
                .orElseThrow(() -> new RuntimeException("Member not found with ID: " + request.getMemberProfileId()));

        User staff = null;
        if (staffEmail != null) {
            staff = userRepository.findByEmail(staffEmail).orElse(null);
        }

        CheckIn checkIn = CheckIn.builder()
                .memberProfile(profile)
                .checkedInByUser(staff)
                .notes(request.getNotes())
                .build();

        CheckIn saved = checkInRepository.save(checkIn);

        return CheckInResponse.builder()
                .id(saved.getId())
                .memberProfileId(profile.getId())
                .memberCode(profile.getMemberCode())
                .memberName(profile.getUser().getFullName())
                .phone(profile.getUser().getPhone())
                .checkInTime(saved.getCheckInTime())
                .checkedInBy(staff != null ? staff.getFullName() : "System")
                .notes(saved.getNotes())
                .build();
    }

    @Transactional(readOnly = true)
    public List<CheckInResponse> getTodayCheckIns() {
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        LocalDateTime endOfDay = LocalDate.now().atTime(LocalTime.MAX);

        return checkInRepository.findByCheckInTimeBetweenOrderByCheckInTimeDesc(startOfDay, endOfDay)
                .stream()
                .map(c -> CheckInResponse.builder()
                        .id(c.getId())
                        .memberProfileId(c.getMemberProfile().getId())
                        .memberCode(c.getMemberProfile().getMemberCode())
                        .memberName(c.getMemberProfile().getUser().getFullName())
                        .phone(c.getMemberProfile().getUser().getPhone())
                        .checkInTime(c.getCheckInTime())
                        .checkedInBy(c.getCheckedInByUser() != null ? c.getCheckedInByUser().getFullName() : "System")
                        .notes(c.getNotes())
                        .build())
                .collect(Collectors.toList());
    }
}
