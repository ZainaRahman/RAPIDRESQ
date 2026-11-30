package com.rapidresq.citizen.entity;

import java.util.EnumSet;
import java.util.Set;

public enum IncidentStatus {
    REPORTED,
    VERIFIED,
    ASSIGNED,
    IN_PROGRESS,
    RESOLVED,
    REJECTED,
    CANCELLED;

    public static final Set<IncidentStatus> OPEN = EnumSet.of(REPORTED, VERIFIED, ASSIGNED, IN_PROGRESS);
    public static final Set<IncidentStatus> RESPONDING = EnumSet.of(ASSIGNED, IN_PROGRESS);
    public static final Set<IncidentStatus> TERMINAL = EnumSet.of(RESOLVED, REJECTED, CANCELLED);

    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }
}

