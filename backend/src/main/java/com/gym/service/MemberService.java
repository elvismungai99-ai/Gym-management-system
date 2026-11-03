package com.gym.service;

import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.MemberDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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
    private final AuditService auditService;

    @Value("${gym.member-code-prefix:GYM}")
    private String memberCodePrefix = "GYM";

    @Value("${gym.check-in.expiring-soon-days:7}")
    private int expiringSoonDays = 7;

    @Transactional(readOnly = true)
    public List<MemberDetailResponse> getAllMembers() {
        return memberProfileRepository.findAll().stream()
                .map(this::mapToMemberDetail)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PagedResponse<MemberDetailResponse> getMembersPaged(int page, int size, String search, String status) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<MemberProfile> profilePage;

        if (search != null && !search.trim().isEmpty()) {
            profilePage = memberProfileRepository.searchMembersPaged(search.trim(), pageable);
        } else {
            profilePage = memberProfileRepository.findAllPaged(pageable);
        }

        List<MemberDetailResponse> mapped = profilePage.getContent().stream()
                .map(this::mapToMemberDetail)
                .filter(m -> {
                    if (status != null && !status.trim().isEmpty() && !"ALL".equalsIgnoreCase(status)) {
                        return status.equalsIgnoreCase(m.getSubscriptionStatus());
                    }
                    return true;
                })
                .collect(Collectors.toList());

        return PagedResponse.fromPage(profilePage, mapped);
    }

    @Transactional(readOnly = true)
    public MemberDetailResponse getMemberById(UUID memberProfileId) {
        MemberProfile profile = memberProfileRepository.findById(memberProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        return mapToMemberDetail(profile);
    }

    @Transactional
    public MemberDetailResponse createMember(CreateMemberRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new IllegalArgumentException("A user with this email already exists");
        }

        User user = User.builder()
                .email(request.getEmail().trim().toLowerCase())
                .password(passwordEncoder.encode(request.getPassword()))
                .firstName(request.getFirstName().trim())
                .lastName(request.getLastName().trim())
                .phone(request.getPhone())
                .role(Role.ROLE_MEMBER)
                .status(UserStatus.ACTIVE)
                .emailVerified(true)
                .build();

        User savedUser = userRepository.save(user);

        User trainer = null;
        if (request.getAssignedTrainerId() != null) {
            trainer = userRepository.findById(request.getAssignedTrainerId()).orElse(null);
        }

        String memberCode = memberCodePrefix + "-" + (1000 + (Math.abs(savedUser.getId().hashCode()) % 9000));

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

        auditService.log("MEMBER_CREATED", "MEMBER_PROFILE", savedProfile.getId().toString(),
                String.format("Created member profile for %s (%s)", savedUser.getEmail(), savedProfile.getMemberCode()));

        return mapToMemberDetail(savedProfile);
    }

    @Transactional
    public MemberDetailResponse assignTrainer(UUID memberProfileId, UUID trainerId) {
        MemberProfile profile = memberProfileRepository.findById(memberProfileId)
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));

        User trainer = userRepository.findById(trainerId)
                .orElseThrow(() -> new ResourceNotFoundException("Trainer not found"));

        profile.setAssignedTrainer(trainer);
        MemberProfile saved = memberProfileRepository.save(profile);

        auditService.log("TRAINER_ASSIGNED", "MEMBER_PROFILE", profile.getId().toString(),
                String.format("Assigned trainer %s to member %s", trainer.getFullName(), profile.getUser().getFullName()));

        return mapToMemberDetail(saved);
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
                status = daysRemaining <= expiringSoonDays ? "EXPIRING_SOON" : "ACTIVE";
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
