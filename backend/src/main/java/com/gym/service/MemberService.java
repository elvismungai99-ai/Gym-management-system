package com.gym.service;

import com.gym.config.ClientIpResolver;
import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.dto.MemberDTOs.*;
import com.gym.dto.PagedResponse;
import com.gym.entity.*;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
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

    @Autowired(required = false)
    private WaiverSignatureRepository waiverSignatureRepository;

    @Autowired(required = false)
    private QrPassService qrPassService;

    @Autowired(required = false)
    private ClientIpResolver clientIpResolver;

    @Value("${gym.member-code-prefix:GYM}")
    private String memberCodePrefix = "GYM";

    @Value("${gym.check-in.expiring-soon-days:7}")
    private int expiringSoonDays = 7;

    @Transactional(readOnly = true)
    public List<MemberDetailResponse> getAllMembers() {
        List<MemberProfile> profiles = memberProfileRepository.findAllPaged(PageRequest.of(0, 500)).getContent();
        return mapMemberDetailsBatch(profiles);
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

        List<MemberDetailResponse> mapped = mapMemberDetailsBatch(profilePage.getContent()).stream()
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
        return mapMemberDetailsBatch(List.of(profile)).get(0);
    }

    @Transactional(readOnly = true)
    public QrPassResponse getMyQrPass(String email) {
        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));

        MemberDetailResponse detail = mapMemberDetailsBatch(List.of(profile)).get(0);
        QrPassService.GeneratedQr qr = qrPassService != null
                ? qrPassService.generateForMember(profile.getMemberCode())
                : new QrPassService.GeneratedQr(profile.getMemberCode(), System.currentTimeMillis() / 1000L + 300);

        return QrPassResponse.builder()
                .memberCode(profile.getMemberCode())
                .fullName(user.getFullName())
                .qrPayload(qr.payload())
                .expiresAtEpochSeconds(qr.expiresAtEpochSeconds())
                .subscriptionStatus(detail.getSubscriptionStatus())
                .planName(detail.getCurrentPlanName())
                .waiverSigned(detail.isWaiverSigned())
                .build();
    }

    @Transactional(readOnly = true)
    public WaiverStatusResponse getMyWaiverStatus(String email) {
        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));

        if (waiverSignatureRepository == null) {
            return WaiverStatusResponse.builder()
                    .signed(false)
                    .currentVersion(WaiverSignature.CURRENT_VERSION)
                    .build();
        }
        return waiverSignatureRepository.findByMemberProfileIdAndWaiverVersion(profile.getId(), WaiverSignature.CURRENT_VERSION)
                .map(w -> WaiverStatusResponse.builder()
                        .signed(true)
                        .currentVersion(w.getWaiverVersion())
                        .signedFullName(w.getSignedFullName())
                        .emergencyContactName(w.getEmergencyContactName())
                        .emergencyContactPhone(w.getEmergencyContactPhone())
                        .medicalConditions(w.getMedicalConditions())
                        .parqCleared(w.isParqCleared())
                        .signedAt(w.getSignedAt())
                        .build())
                .orElseGet(() -> WaiverStatusResponse.builder()
                        .signed(false)
                        .currentVersion(WaiverSignature.CURRENT_VERSION)
                        .emergencyContactName(profile.getEmergencyContactName())
                        .emergencyContactPhone(profile.getEmergencyContactPhone())
                        .build());
    }

    @Transactional
    public WaiverStatusResponse signMyWaiver(String email, SignWaiverRequest request) {
        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));

        if (request.getEmergencyContactName() != null && !request.getEmergencyContactName().isBlank()) {
            profile.setEmergencyContactName(request.getEmergencyContactName().trim());
        }
        if (request.getEmergencyContactPhone() != null && !request.getEmergencyContactPhone().isBlank()) {
            profile.setEmergencyContactPhone(request.getEmergencyContactPhone().trim());
        }
        memberProfileRepository.save(profile);

        String ip = resolveIp();
        WaiverSignature signature = waiverSignatureRepository
                .findByMemberProfileIdAndWaiverVersion(profile.getId(), WaiverSignature.CURRENT_VERSION)
                .orElseGet(() -> WaiverSignature.builder()
                        .memberProfile(profile)
                        .waiverVersion(WaiverSignature.CURRENT_VERSION)
                        .build());
        signature.setSignedFullName(request.getSignedFullName().trim());
        signature.setEmergencyContactName(profile.getEmergencyContactName());
        signature.setEmergencyContactPhone(profile.getEmergencyContactPhone());
        signature.setMedicalConditions(request.getMedicalConditions());
        signature.setParqCleared(request.isParqCleared());
        signature.setAcceptedTerms(request.isAcceptedTerms());
        signature.setIpAddress(ip);

        WaiverSignature saved = waiverSignatureRepository.save(signature);
        auditService.log("WAIVER_SIGNED", "MEMBER_PROFILE", profile.getId().toString(),
                "Signed liability waiver " + saved.getWaiverVersion() + " (PAR-Q cleared=" + saved.isParqCleared() + ")",
                email, user.getRole().name());

        return WaiverStatusResponse.builder()
                .signed(true)
                .currentVersion(saved.getWaiverVersion())
                .signedFullName(saved.getSignedFullName())
                .emergencyContactName(saved.getEmergencyContactName())
                .emergencyContactPhone(saved.getEmergencyContactPhone())
                .medicalConditions(saved.getMedicalConditions())
                .parqCleared(saved.isParqCleared())
                .signedAt(saved.getSignedAt())
                .build();
    }

    @Transactional
    public MemberDetailResponse updateMyProfile(String email, UpdateMyProfileRequest request) {
        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));

        if (request.getPhone() != null) {
            user.setPhone(request.getPhone().trim());
            userRepository.save(user);
        }
        if (request.getDateOfBirth() != null) {
            profile.setDateOfBirth(request.getDateOfBirth());
        }
        if (request.getGender() != null) {
            profile.setGender(request.getGender().trim());
        }
        if (request.getEmergencyContactName() != null) {
            profile.setEmergencyContactName(request.getEmergencyContactName().trim());
        }
        if (request.getEmergencyContactPhone() != null) {
            profile.setEmergencyContactPhone(request.getEmergencyContactPhone().trim());
        }
        MemberProfile saved = memberProfileRepository.save(profile);
        return mapMemberDetailsBatch(List.of(saved)).get(0);
    }

    private String resolveIp() {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null && clientIpResolver != null) {
                return clientIpResolver.resolve(attrs.getRequest());
            }
            if (attrs != null) {
                return attrs.getRequest().getRemoteAddr();
            }
        } catch (Exception ignored) {
        }
        return "127.0.0.1";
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

    /** Batch-maps member profiles using 3 bulk queries instead of 3N queries for scalability. */
    private List<MemberDetailResponse> mapMemberDetailsBatch(List<MemberProfile> profiles) {
        if (profiles.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = profiles.stream().map(MemberProfile::getId).toList();

        Map<UUID, List<MemberSubscription>> subsByMember = subscriptionRepository.findByMemberProfileIdsWithPlan(ids)
                .stream()
                .collect(Collectors.groupingBy(s -> s.getMemberProfile().getId()));

        Map<UUID, Long> checkInCounts = new HashMap<>();
        for (Object[] row : checkInRepository.countTotalByMemberIds(ids)) {
            checkInCounts.put((UUID) row[0], (Long) row[1]);
        }

        Set<UUID> signedWaivers = waiverSignatureRepository != null
                ? new HashSet<>(waiverSignatureRepository.findSignedMemberIds(ids, WaiverSignature.CURRENT_VERSION))
                : Collections.emptySet();

        return profiles.stream()
                .map(p -> mapToMemberDetail(
                        p,
                        subsByMember.getOrDefault(p.getId(), Collections.emptyList()),
                        checkInCounts.getOrDefault(p.getId(), 0L),
                        signedWaivers.contains(p.getId())
                ))
                .toList();
    }

    private MemberDetailResponse mapToMemberDetail(MemberProfile profile) {
        List<MemberSubscription> subs = subscriptionRepository.findByMemberProfileIdOrderByCreatedAtDesc(profile.getId());
        long checkIns = checkInRepository.countByMemberProfileId(profile.getId());
        boolean waiverSigned = waiverSignatureRepository != null
                && waiverSignatureRepository.existsByMemberProfileIdAndWaiverVersion(profile.getId(), WaiverSignature.CURRENT_VERSION);
        return mapToMemberDetail(profile, subs, checkIns, waiverSigned);
    }

    private MemberDetailResponse mapToMemberDetail(MemberProfile profile, List<MemberSubscription> subs, long checkIns, boolean waiverSigned) {
        User user = profile.getUser();
        Optional<MemberSubscription> sub = subs.stream().max(Comparator.comparing(MemberSubscription::getEndDate));

        String status = "NO_PLAN";
        String planName = "None";
        LocalDate endDate = null;
        Long daysRemaining = 0L;

        if (sub.isPresent()) {
            MemberSubscription s = sub.get();
            planName = s.getPlan().getName();
            endDate = s.getEndDate();
            LocalDate today = LocalDate.now();

            if (s.getStatus() == SubscriptionStatus.FROZEN) {
                status = "FROZEN";
            } else if (s.getStatus() == SubscriptionStatus.CANCELLED) {
                status = "CANCELLED";
            } else if (today.isAfter(endDate)) {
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
                .waiverSigned(waiverSigned)
                .build();
    }
}
