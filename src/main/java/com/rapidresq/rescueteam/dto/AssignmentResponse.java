package com.rapidresq.rescueteam.dto;

import java.time.Instant;

import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.PriorityLevel;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.AssignmentStatus;

public record AssignmentResponse(Long id, Long incidentId, String incidentReference, String incidentTitle,
                                 IncidentCategory incidentCategory, PriorityLevel incidentPriority, IncidentStatus incidentStatus,
                                 String incidentAddress, Long teamId, String teamName, Long assignedById, String assignedByName,
                                 AssignmentStatus status, String dispatchNote, String releaseReason, Instant assignedAt,
                                 Instant acknowledgedAt, Instant startedAt, Instant completedAt, Instant releasedAt) {

    public static AssignmentResponse from(Assignment a) {
        Incident i = a.getIncident();
        return new AssignmentResponse(a.getId(), i.getId(), i.getReference(), i.getTitle(), i.getCategory(),
                i.getPriority(), i.getStatus(), i.getAddress(), a.getTeam().getId(), a.getTeam().getName(),
                a.getAssignedBy().getId(), a.getAssignedBy().getFullName(), a.getStatus(), a.getDispatchNote(),
                a.getReleaseReason(), a.getAssignedAt(), a.getAcknowledgedAt(), a.getStartedAt(),
                a.getCompletedAt(), a.getReleasedAt());
    }
}
