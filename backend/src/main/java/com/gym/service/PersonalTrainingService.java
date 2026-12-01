package com.gym.service;

import com.gym.dto.PagedResponse;
import com.gym.dto.PtDTOs.*;
import com.gym.entity.*;
import com.gym.exception.BusinessRuleException;
import com.gym.exception.ResourceNotFoundException;
import com.gym.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PersonalTrainingService {

    private final PtPackageRepository ptPackageRepository;
    private final PtSessionRepository ptSessionRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final UserRepository userRepository;
    private final AuditService auditService;

    @Transactional
    public PtPackageResponse createPackage(CreatePtPackageRequest req, String actorEmail) {
        MemberProfile member = memberProfileRepository.findById(req.getMemberProfileId())
                .orElseThrow(() -> new ResourceNotFoundException("Member not found"));
        User trainer = userRepository.findById(req.getTrainerId())
                .orElseThrow(() -> new ResourceNotFoundException("Trainer not found"));
        if (trainer.getRole() != Role.ROLE_TRAINER) {
            throw new BusinessRuleException("INVALID_TRAINER", "Selected user is not a Trainer.");
        }

        PaymentMethod method = req.getPaymentMethod() != null ? req.getPaymentMethod() : PaymentMethod.CASH;
        String receipt = req.getMpesaReceipt() != null ? req.getMpesaReceipt().trim().toUpperCase() : null;
        if (method == PaymentMethod.MPESA && (receipt == null || !receipt.matches("^[A-Z0-9]{10}$"))) {
            throw new IllegalArgumentException("Enter the 10-character M-Pesa confirmation code.");
        }

        PtPackage saved = ptPackageRepository.save(PtPackage.builder()
                .memberProfile(member)
                .trainer(trainer)
                .packageName(req.getPackageName().trim())
                .totalSessions(req.getTotalSessions())
                .remainingSessions(req.getTotalSessions())
                .pricePaid(req.getPricePaid())
                .currency(BillingService.CURRENCY)
                .paymentMethod(method)
                .transactionId(receipt)
                .status(PtPackageStatus.ACTIVE)
                .expiresAt(req.getExpiresAt())
                .build());

        auditService.log("PT_PACKAGE_CREATED", "PT_PACKAGE", saved.getId().toString(),
                String.format("Created PT package '%s' (%d sessions) for %s with trainer %s",
                        saved.getPackageName(), saved.getTotalSessions(), member.getMemberCode(), trainer.getFullName()),
                actorEmail, "STAFF");
        return toPackageResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<PtPackageResponse> getMemberPackages(UUID memberProfileId) {
        return ptPackageRepository.findByMemberProfileId(memberProfileId).stream().map(this::toPackageResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<PtPackageResponse> getMyPackages(String email) {
        User user = userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getRole() == Role.ROLE_TRAINER) {
            return ptPackageRepository.findByTrainerIdAndStatus(user.getId(), PtPackageStatus.ACTIVE)
                    .stream().map(this::toPackageResponse).toList();
        }
        MemberProfile profile = memberProfileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));
        return ptPackageRepository.findByMemberProfileId(profile.getId()).stream().map(this::toPackageResponse).toList();
    }

    @Transactional(readOnly = true)
    public PagedResponse<PtPackageResponse> listAllPackages(int page, int size) {
        Page<PtPackage> result = ptPackageRepository.findAllPaged(PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size))));
        return PagedResponse.fromPage(result, result.getContent().stream().map(this::toPackageResponse).toList());
    }

    @Transactional
    public PtSessionResponse scheduleSession(SchedulePtSessionRequest req, String actorEmail) {
        User actor = userRepository.findByEmail(actorEmail).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        PtPackage pkg = ptPackageRepository.findById(req.getPtPackageId())
                .orElseThrow(() -> new ResourceNotFoundException("PT package not found"));

        if (actor.getRole() == Role.ROLE_MEMBER && !pkg.getMemberProfile().getUser().getId().equals(actor.getId())) {
            throw new AccessDeniedException("You can only schedule sessions from your own PT package.");
        }
        if (actor.getRole() == Role.ROLE_TRAINER && !pkg.getTrainer().getId().equals(actor.getId())) {
            throw new AccessDeniedException("You can only schedule sessions for your own PT packages.");
        }
        if (pkg.getStatus() != PtPackageStatus.ACTIVE || pkg.getRemainingSessions() <= 0) {
            throw new BusinessRuleException("PT_PACKAGE_EMPTY", "This PT package has no remaining sessions.");
        }
        if (pkg.getExpiresAt() != null && pkg.getExpiresAt().isBefore(LocalDate.now())) {
            pkg.setStatus(PtPackageStatus.EXPIRED);
            ptPackageRepository.save(pkg);
            throw new BusinessRuleException("PT_PACKAGE_EXPIRED", "This PT package has expired.");
        }

        pkg.setRemainingSessions(pkg.getRemainingSessions() - 1);
        if (pkg.getRemainingSessions() == 0) {
            pkg.setStatus(PtPackageStatus.EXHAUSTED);
        }
        ptPackageRepository.save(pkg);

        PtSession saved = ptSessionRepository.save(PtSession.builder()
                .ptPackage(pkg)
                .memberProfile(pkg.getMemberProfile())
                .trainer(pkg.getTrainer())
                .scheduledAt(req.getScheduledAt())
                .durationMinutes(req.getDurationMinutes())
                .status(PtSessionStatus.SCHEDULED)
                .notes(req.getNotes())
                .build());

        auditService.log("PT_SESSION_SCHEDULED", "PT_SESSION", saved.getId().toString(),
                String.format("Scheduled PT session on %s (remaining: %d)", saved.getScheduledAt(), pkg.getRemainingSessions()),
                actorEmail, actor.getRole().name());

        return toSessionResponse(saved);
    }

    @Transactional
    public PtSessionResponse updateSessionStatus(UUID sessionId, PtSessionStatus newStatus, String actorEmail) {
        User actor = userRepository.findByEmail(actorEmail).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        PtSession session = ptSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("PT session not found"));

        boolean isOwnerMember = actor.getRole() == Role.ROLE_MEMBER && session.getMemberProfile().getUser().getId().equals(actor.getId());
        boolean isOwnerTrainer = actor.getRole() == Role.ROLE_TRAINER && session.getTrainer().getId().equals(actor.getId());
        boolean isAdmin = actor.getRole() == Role.ROLE_ADMIN || actor.getRole() == Role.ROLE_SUPER_ADMIN;

        if (!isAdmin && !isOwnerTrainer && !(isOwnerMember && newStatus == PtSessionStatus.CANCELLED)) {
            throw new AccessDeniedException("You cannot update this PT session.");
        }

        PtSessionStatus previous = session.getStatus();
        if (previous == newStatus) {
            return toSessionResponse(session);
        }

        if (newStatus == PtSessionStatus.CANCELLED && previous == PtSessionStatus.SCHEDULED) {
            // Refund session credit when cancelled
            PtPackage pkg = session.getPtPackage();
            pkg.setRemainingSessions(pkg.getRemainingSessions() + 1);
            if (pkg.getStatus() == PtPackageStatus.EXHAUSTED) {
                pkg.setStatus(PtPackageStatus.ACTIVE);
            }
            ptPackageRepository.save(pkg);
        }

        session.setStatus(newStatus);
        if (newStatus == PtSessionStatus.COMPLETED) {
            session.setCompletedAt(LocalDateTime.now());
        }
        PtSession saved = ptSessionRepository.save(session);

        auditService.log("PT_SESSION_UPDATED", "PT_SESSION", saved.getId().toString(),
                String.format("PT session status changed %s -> %s", previous, newStatus),
                actorEmail, actor.getRole().name());
        return toSessionResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<PtSessionResponse> getMySessions(String email) {
        User actor = userRepository.findByEmail(email).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (actor.getRole() == Role.ROLE_TRAINER) {
            return ptSessionRepository.findByTrainerId(actor.getId()).stream().map(this::toSessionResponse).toList();
        }
        if (actor.getRole() == Role.ROLE_ADMIN || actor.getRole() == Role.ROLE_SUPER_ADMIN) {
            return ptSessionRepository.findRecentAll(PageRequest.of(0, 50)).stream().map(this::toSessionResponse).toList();
        }
        MemberProfile profile = memberProfileRepository.findByUserId(actor.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Member profile not found"));
        return ptSessionRepository.findByMemberProfileId(profile.getId()).stream().map(this::toSessionResponse).toList();
    }

    private PtPackageResponse toPackageResponse(PtPackage p) {
        return PtPackageResponse.builder()
                .id(p.getId())
                .memberProfileId(p.getMemberProfile().getId())
                .memberName(p.getMemberProfile().getUser().getFullName())
                .memberCode(p.getMemberProfile().getMemberCode())
                .trainerId(p.getTrainer().getId())
                .trainerName(p.getTrainer().getFullName())
                .packageName(p.getPackageName())
                .totalSessions(p.getTotalSessions())
                .remainingSessions(p.getRemainingSessions())
                .pricePaid(p.getPricePaid())
                .currency(p.getCurrency())
                .paymentMethod(p.getPaymentMethod())
                .status(p.getStatus())
                .expiresAt(p.getExpiresAt())
                .createdAt(p.getCreatedAt())
                .build();
    }

    private PtSessionResponse toSessionResponse(PtSession s) {
        return PtSessionResponse.builder()
                .id(s.getId())
                .ptPackageId(s.getPtPackage().getId())
                .packageName(s.getPtPackage().getPackageName())
                .memberProfileId(s.getMemberProfile().getId())
                .memberName(s.getMemberProfile().getUser().getFullName())
                .memberCode(s.getMemberProfile().getMemberCode())
                .trainerId(s.getTrainer().getId())
                .trainerName(s.getTrainer().getFullName())
                .scheduledAt(s.getScheduledAt())
                .durationMinutes(s.getDurationMinutes())
                .status(s.getStatus())
                .notes(s.getNotes())
                .completedAt(s.getCompletedAt())
                .build();
    }
}
