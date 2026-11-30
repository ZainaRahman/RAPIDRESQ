package com.rapidresq.operator.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.repository.AssignmentRepository;

/**
 * Resource-level authorization for incidents (ownership and team membership). Centralising these rules
 * keeps controllers thin and lets the same rules drive the {@code allowedActions} hint returned to clients.
 */
@Component
public class IncidentAccessPolicy {

    public static final String VERIFY = "VERIFY";
    public static final String REJECT = "REJECT";
    public static final String CANCEL = "CANCEL";
    public static final String ASSIGN = "ASSIGN";
    public static final String REASSIGN = "REASSIGN";
    public static final String ADD_NOTE = "ADD_NOTE";
    public static final String ACKNOWLEDGE = "ACKNOWLEDGE";
    public static final String START = "START";
    public static final String RESOLVE = "RESOLVE";

    private final AssignmentRepository assignmentRepository;
    private final IncidentStateMachine stateMachine;

    public IncidentAccessPolicy(AssignmentRepository assignmentRepository, IncidentStateMachine stateMachine) {
        this.assignmentRepository = assignmentRepository;
        this.stateMachine = stateMachine;
    }

    public boolean isOwner(UserPrincipal principal, Incident incident) {
        return incident.getReporter().getId().equals(principal.id());
    }

    public boolean isAssignedTeamMember(UserPrincipal principal, Incident incident) {
        return principal.role() == Role.RESCUE_TEAM && principal.teamId() != null
                && assignmentRepository.existsByIncidentIdAndTeamId(incident.getId(), principal.teamId());
    }

    public boolean canView(UserPrincipal principal, Incident incident) {
        return principal.isStaff() || isOwner(principal, incident) || isAssignedTeamMember(principal, incident);
    }

    /** Internal details: operational notes, priority breakdown, dispatch history. */
    public boolean canViewOperationalDetails(UserPrincipal principal, Incident incident) {
        return principal.isStaff() || isAssignedTeamMember(principal, incident);
    }

    public void assertCanView(UserPrincipal principal, Incident incident) {
        if (!canView(principal, incident)) {
            throw new ForbiddenOperationException("You do not have access to this incident");
        }
    }

    /** Only operators and administrators may cancel, and only while the incident is still open. */
    public boolean canCancel(UserPrincipal principal, Incident incident) {
        return principal.isStaff() && !incident.getStatus().isTerminal();
    }

    public List<String> allowedActions(UserPrincipal principal, Incident incident, Assignment active) {
        List<String> actions = new ArrayList<>();
        IncidentStatus status = incident.getStatus();
        if (principal.isStaff()) {
            if (stateMachine.canTransition(status, IncidentStatus.VERIFIED)) {
                actions.add(VERIFY);
            }
            if (stateMachine.canTransition(status, IncidentStatus.REJECTED)) {
                actions.add(REJECT);
            }
            if (status == IncidentStatus.VERIFIED) {
                actions.add(ASSIGN);
            }
            if (status == IncidentStatus.ASSIGNED || status == IncidentStatus.IN_PROGRESS) {
                actions.add(REASSIGN);
            }
            actions.add(ADD_NOTE);
        }
        if (canCancel(principal, incident)) {
            actions.add(CANCEL);
        }
        if (active != null && principal.role() == Role.RESCUE_TEAM
                && active.getTeam().getId().equals(principal.teamId())) {
            actions.add(ADD_NOTE);
            switch (active.getStatus()) {
                case PENDING -> actions.add(ACKNOWLEDGE);
                case ACKNOWLEDGED -> actions.add(START);
                case IN_PROGRESS -> actions.add(RESOLVE);
                default -> {
                    // no team action
                }
            }
        }
        return actions;
    }
}
