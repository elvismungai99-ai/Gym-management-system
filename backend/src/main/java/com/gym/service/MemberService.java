package com.gym.service;

import com.gym.dto.MemberDTOs.*;
import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberProfileRepository memberProfileRepository;
    private final UserRepository userRepository;
    private final MemberSubscriptionRepository subscriptionRepository;
    private final CheckInRepository checkInRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public List<MemberDetailResponse> getAllMembers() {
        return memberProfileRepository.findAll().stream()
                .map(this::mapToMemberDetail)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public MemberDetailResponse getMemberById(UUID memberProfileId) {
        MemberProfile profile = memberProfileRepository.findById(memberProfileId)
                .orElseThrow(() -> new RuntimeException("Member not found"));
        return mapToMemberDetail(profile);
    }

    @Transactional
    public MemberDetailResponse createMember(CreateMemberRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new RuntimeException("Email already exists: " + request.getEmail());
        }

        User user = User.builder()
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .phone(request.getPhone())
                .role(Role.ROLE_MEMBER)
                .status(UserStatus.ACTIVE)
                .build();

        User savedUser = userRepository.save(user);

        User trainer = null;
        if (request.getAssignedTrainerId() != null) {
            trainer = userRepository.findById(request.getAssignedTrainerId()).orElse(null);
        }

        String memberCode = "GYM-" + (1000 + (Math.abs(savedUser.getId().hashCode()) % 9000));

        MemberProfile profile = MemberProfile.builder()
                .user(savedUser)
                .memberCode(memberCode)
                .dateOfBirth(request.getDateOfBirth())
                .gender(request.getGender())
                .emergencyContactName(request.getEmergencyContactName())
                .emergencyContactPhone(request.getEmergencyContactPhone())
                .assignedTrainer(trainer)
                .joinDate(LocalDate.now())
                .build();

        MemberProfile savedProfile = memberProfileRepository.save(profile);
        return mapToMemberDetail(savedProfile);
    }

    @Transactional
    public MemberDetailResponse assignTrainer(UUID memberProfileId, UUID trainerId) {
        MemberProfile profile = memberProfileRepository.findById(memberProfileId)
                .orElseThrow(() -> new RuntimeException("Member not found"));

        User trainer = userRepository.findById(trainerId)
                .orElseThrow(() -> new RuntimeException("Trainer not found"));

        profile.setAssignedTrainer(trainer);
        return mapToMemberDetail(memberProfileRepository.save(profile));
    }

    private MemberDetailResponse mapToMemberDetail(MemberProfile profile) {
        User user = profile.getUser();
        Optional<MemberSubscription> sub = subscriptionRepository.findTopByMemberProfileIdOrderByEndDateDesc(profile.getId());
        long checkIns = checkInRepository.countByMemberProfileId(profile.getId());

        String status = "NO_PLAN";
        String planName = "None";
        LocalDate endDate = null;
        Long daysRemaining = 0L;

        if (sub.isPresent()) {
            MemberSubscription s = sub.get();
            planName = s.getPlan().getName();
            endDate = s.getEndDate();
            LocalDate today = LocalDate.now();

            if (today.isAfter(endDate)) {
                status = "EXPIRED";
            } else {
                daysRemaining = ChronoUnit.DAYS.between(today, endDate);
                status = daysRemaining <= 7 ? "EXPIRING_SOON" : "ACTIVE";
            }
        }

        return MemberDetailResponse.builder()
                .memberProfileId(profile.getId())
                .userId(user.getId())
                .memberCode(profile.getMemberCode())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .avatarUrl(user.getAvatarUrl())
                .dateOfBirth(profile.getDateOfBirth())
                .gender(profile.getGender())
                .emergencyContactName(profile.getEmergencyContactName())
                .emergencyContactPhone(profile.getEmergencyContactPhone())
                .assignedTrainerId(profile.getAssignedTrainer() != null ? profile.getAssignedTrainer().getId() : null)
                .assignedTrainerName(profile.getAssignedTrainer() != null ? profile.getAssignedTrainer().getFullName() : "Unassigned")
                .joinDate(profile.getJoinDate())
                .subscriptionStatus(status)
                .currentPlanName(planName)
                .currentPlanEndDate(endDate)
                .daysRemaining(daysRemaining)
                .totalCheckIns(checkIns)
                .build();
    }
}
