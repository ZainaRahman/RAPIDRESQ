package com.rapidresq.operator.service;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.common.exception.InvalidStateTransitionException;

import static com.rapidresq.citizen.entity.IncidentStatus.ASSIGNED;
import static com.rapidresq.citizen.entity.IncidentStatus.CANCELLED;
import static com.rapidresq.citizen.entity.IncidentStatus.IN_PROGRESS;
import static com.rapidresq.citizen.entity.IncidentStatus.REJECTED;
import static com.rapidresq.citizen.entity.IncidentStatus.REPORTED;
import static com.rapidresq.citizen.entity.IncidentStatus.RESOLVED;
import static com.rapidresq.citizen.entity.IncidentStatus.VERIFIED;


public final class IncidentStateMachine {

    private static IncidentStateMachine instance = null;

    private static final Map<IncidentStatus, Set<IncidentStatus>> TRANSITIONS = new EnumMap<>(IncidentStatus.class);

    static {
        TRANSITIONS.put(REPORTED, EnumSet.of(VERIFIED, REJECTED, CANCELLED));
        TRANSITIONS.put(VERIFIED, EnumSet.of(ASSIGNED, REJECTED, CANCELLED));
        TRANSITIONS.put(ASSIGNED, EnumSet.of(IN_PROGRESS, ASSIGNED, CANCELLED));
        TRANSITIONS.put(IN_PROGRESS, EnumSet.of(RESOLVED, ASSIGNED, CANCELLED));
        TRANSITIONS.put(RESOLVED, EnumSet.noneOf(IncidentStatus.class));
        TRANSITIONS.put(REJECTED, EnumSet.noneOf(IncidentStatus.class));
        TRANSITIONS.put(CANCELLED, EnumSet.noneOf(IncidentStatus.class));
    }

    /** Private: prevents other classes from creating instances with {@code new}. */
    private IncidentStateMachine() {
    }

    /** Global access point; creates the single instance on first use (lazy initialisation). */
    public static synchronized IncidentStateMachine getInstance() {
        if (instance == null) {
            instance = new IncidentStateMachine();
        }
        return instance;
    }

    public boolean canTransition(IncidentStatus from, IncidentStatus to) {
        return TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    public void validate(IncidentStatus from, IncidentStatus to) {
        if (!canTransition(from, to)) {
            throw new InvalidStateTransitionException(from, to);
        }
    }

    public Set<IncidentStatus> allowedTargets(IncidentStatus from) {
        return Collections.unmodifiableSet(TRANSITIONS.getOrDefault(from, Set.of()));
    }
}
