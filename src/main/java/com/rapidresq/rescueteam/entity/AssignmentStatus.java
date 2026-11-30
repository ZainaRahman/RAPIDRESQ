package com.rapidresq.rescueteam.entity;

import java.util.EnumSet;
import java.util.Set;

public enum AssignmentStatus {
    PENDING,
    ACKNOWLEDGED,
    IN_PROGRESS,
    COMPLETED,
    RELEASED;

    public static final Set<AssignmentStatus> ACTIVE = EnumSet.of(PENDING, ACKNOWLEDGED, IN_PROGRESS);

    public boolean isActive() {
        return ACTIVE.contains(this);
    }
}
