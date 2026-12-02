package com.rapidresq.common.event;

public record AssignmentAcknowledgedEvent(Long assignmentId, Long incidentId, Long teamId, Long assignedById) {
}
