package com.rapidresq.admin.entity;

public enum AuditAction {
    INCIDENT_CREATED,
    INCIDENT_STATUS_CHANGED,
    /** No longer recorded (operational notes were removed); kept so older audit entries still load. */
    INCIDENT_NOTE_ADDED,
    ASSIGNMENT_CREATED,
    ASSIGNMENT_REASSIGNED,
    ASSIGNMENT_ACKNOWLEDGED,
    ASSIGNMENT_STARTED,
    ASSIGNMENT_COMPLETED,
    ASSIGNMENT_RELEASED,
    TEAM_CREATED,
    TEAM_UPDATED,
    TEAM_DEACTIVATED,
    TEAM_AVAILABILITY_CHANGED
}

