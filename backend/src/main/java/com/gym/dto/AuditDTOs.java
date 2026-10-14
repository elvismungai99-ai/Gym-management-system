package com.gym.dto;

import lombok.*;

import java.time.LocalDateTime;
import java.util.UUID;

public class AuditDTOs {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AuditLogResponse {
        private UUID id;
        private LocalDateTime timestamp;
        private UUID actorId;
        private String actorEmail;
        private String actorRole;
        private String action;
        private String entityType;
        private String entityId;
        private String details;
        private String ipAddress;
    }
}

