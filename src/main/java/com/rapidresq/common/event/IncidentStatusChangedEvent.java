package com.rapidresq.common.event;

import com.rapidresq.citizen.entity.IncidentStatus;

public record IncidentStatusChangedEvent(Long incidentId, IncidentStatus fromStatus, IncidentStatus toStatus,
                                         Long actorId, String reason) {
}
