package com.rapidresq.admin.dto;

import java.time.Instant;

import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditLog;

public record AuditLogResponse(Long id, Long actorId, String actorEmail, AuditAction action, String entityType,
                               String entityId, String details, String ipAddress, Instant createdAt) {

    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(log.getId(), log.getActorId(), log.getActorEmail(), log.getAction(),
                log.getEntityType(), log.getEntityId(), log.getDetails(), log.getIpAddress(), log.getCreatedAt());
    }
}
