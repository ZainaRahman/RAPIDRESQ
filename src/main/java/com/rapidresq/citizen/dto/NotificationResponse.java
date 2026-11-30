package com.rapidresq.citizen.dto;

import java.time.Instant;

import com.rapidresq.citizen.entity.Notification;
import com.rapidresq.citizen.entity.NotificationType;

public record NotificationResponse(Long id, NotificationType type, String title, String message, Long incidentId,
                                   boolean read, Instant createdAt, Instant readAt) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getIncidentId(),
                n.isRead(), n.getCreatedAt(), n.getReadAt());
    }
}
