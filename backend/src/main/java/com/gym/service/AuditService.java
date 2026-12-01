package com.gym.service;

import com.gym.config.ClientIpResolver;
import com.gym.dto.AuditDTOs.AuditLogResponse;
import com.gym.dto.PagedResponse;
import com.gym.entity.AuditLog;
import com.gym.entity.User;
import com.gym.repository.AuditLogRepository;
import com.gym.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final ClientIpResolver clientIpResolver;

    public AuditService(AuditLogRepository auditLogRepository, UserRepository userRepository) {
        this(auditLogRepository, userRepository, new ClientIpResolver(""));
    }

    @Autowired
    public AuditService(AuditLogRepository auditLogRepository, UserRepository userRepository, ClientIpResolver clientIpResolver) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
        this.clientIpResolver = clientIpResolver != null ? clientIpResolver : new ClientIpResolver("");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(String action, String entityType, String entityId, String details) {
        String actorEmail = "SYSTEM";
        String actorRole = "SYSTEM";
        UUID actorId = null;

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            actorEmail = auth.getName();
            actorRole = auth.getAuthorities().stream()
                    .findFirst()
                    .map(Object::toString)
                    .orElse("UNKNOWN");
            actorId = userRepository.findByEmail(actorEmail)
                    .map(User::getId)
                    .orElse(null);
        }

        String ipAddress = extractClientIp();
        saveLog(action, entityType, entityId, details, actorId, actorEmail, actorRole, ipAddress);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(String action, String entityType, String entityId, String details, String actorEmail, String actorRole) {
        UUID actorId = userRepository.findByEmail(actorEmail)
                .map(User::getId)
                .orElse(null);
        String ipAddress = extractClientIp();
        saveLog(action, entityType, entityId, details, actorId, actorEmail, actorRole, ipAddress);
    }

    private void saveLog(String action, String entityType, String entityId, String details,
                         UUID actorId, String actorEmail, String actorRole, String ipAddress) {
        AuditLog auditLog = AuditLog.builder()
                .timestamp(LocalDateTime.now())
                .actorId(actorId)
                .actorEmail(actorEmail)
                .actorRole(actorRole)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .details(details)
                .ipAddress(ipAddress)
                .build();

        auditLogRepository.save(auditLog);
        log.info("[SECURITY_AUDIT] action={} entityType={} entityId={} actor={}({}) ip={}",
                action, entityType, entityId, actorEmail, actorRole, ipAddress);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> getAuditLogs(int page, int size, String action, String entityType, String actorEmail) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<AuditLog> logPage;

        if (action != null && !action.isBlank()) {
            logPage = auditLogRepository.findByActionContainingIgnoreCaseOrderByTimestampDesc(action.trim(), pageable);
        } else if (entityType != null && !entityType.isBlank()) {
            logPage = auditLogRepository.findByEntityTypeOrderByTimestampDesc(entityType.trim(), pageable);
        } else if (actorEmail != null && !actorEmail.isBlank()) {
            logPage = auditLogRepository.findByActorEmailContainingIgnoreCaseOrderByTimestampDesc(actorEmail.trim(), pageable);
        } else {
            logPage = auditLogRepository.findAllByOrderByTimestampDesc(pageable);
        }

        List<AuditLogResponse> responseList = logPage.getContent().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return PagedResponse.fromPage(logPage, responseList);
    }

    private AuditLogResponse mapToResponse(AuditLog log) {
        return AuditLogResponse.builder()
                .id(log.getId())
                .timestamp(log.getTimestamp())
                .actorId(log.getActorId())
                .actorEmail(log.getActorEmail())
                .actorRole(log.getActorRole())
                .action(log.getAction())
                .entityType(log.getEntityType())
                .entityId(log.getEntityId())
                .details(log.getDetails())
                .ipAddress(log.getIpAddress())
                .build();
    }

    private String extractClientIp() {
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                return clientIpResolver.resolve(attributes.getRequest());
            }
        } catch (Exception ignored) {
        }
        return "127.0.0.1";
    }
}

