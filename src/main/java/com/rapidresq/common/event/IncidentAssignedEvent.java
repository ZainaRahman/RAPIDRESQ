package com.rapidresq.common.event;


public record IncidentAssignedEvent(Long incidentId, Long assignmentId, Long teamId, Long previousTeamId,
                                    Long actorId) {

    public boolean isReassignment() {
        return previousTeamId != null;
    }
}
