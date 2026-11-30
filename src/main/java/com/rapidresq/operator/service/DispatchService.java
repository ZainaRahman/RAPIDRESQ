package com.rapidresq.operator.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.common.event.IncidentAssignedEvent;
import com.rapidresq.common.exception.BadRequestException;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.rescueteam.dto.AssignmentRequests.CreateAssignmentRequest;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

import static com.rapidresq.admin.service.AuditService.details;

/**
 * Operator dispatch workflow: assigning (or reassigning) a rescue team and releasing a team when an incident is
 * cancelled. Multi-step operations (assignment + team availability + incident status + history + audit) run in one
 * transaction. Concurrent dispatches are serialised by a row lock on the team, and the database's partial unique
 * indexes guarantee at most one active assignment per incident and per team.
 */
@Service
public class DispatchService {

    private final AssignmentRepository assignmentRepository;
    private final IncidentRepository incidentRepository;
    private final RescueTeamRepository teamRepository;
    private final UserRepository userRepository;
    private final IncidentLifecycleService lifecycle;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public DispatchService(AssignmentRepository assignmentRepository, IncidentRepository incidentRepository,
                           RescueTeamRepository teamRepository, UserRepository userRepository, IncidentLifecycleService lifecycle,
                           AuditService auditService, ApplicationEventPublisher events, Clock clock) {
        this.assignmentRepository = assignmentRepository;
        this.incidentRepository = incidentRepository;
        this.teamRepository = teamRepository;
        this.userRepository = userRepository;
        this.lifecycle = lifecycle;
        this.auditService = auditService;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public AssignmentResponse assign(UserPrincipal principal, CreateAssignmentRequest request) {
        if (!principal.isStaff()) {
            throw new ForbiddenOperationException("Only operators and administrators can assign rescue teams");
        }
        Incident incident = incidentRepository.findDetailedById(request.incidentId())
                .orElseThrow(() -> new ResourceNotFoundException("Incident", request.incidentId()));
        IncidentStatus status = incident.getStatus();
        boolean reassignment = status == IncidentStatus.ASSIGNED || status == IncidentStatus.IN_PROGRESS;
        if (status != IncidentStatus.VERIFIED && !reassignment) {
            throw new BusinessRuleException("INCIDENT_NOT_ASSIGNABLE",
                    "Only verified or currently assigned incidents can receive a team (current status: " + status + ")");
        }
        Optional<Assignment> current = assignmentRepository.findFirstByIncidentIdAndStatusIn(incident.getId(),
                AssignmentStatus.ACTIVE);
        if (current.isPresent() && current.get().getTeam().getId().equals(request.teamId())) {
            throw new BusinessRuleException("ALREADY_ASSIGNED", "This team is already assigned to the incident");
        }
        if (current.isPresent() && isBlank(request.reassignReason())) {
            throw new BadRequestException("REASSIGN_REASON_REQUIRED", "A reason is required to reassign an incident");
        }

        RescueTeam team = lockTeams(request.teamId(), current.map(a -> a.getTeam().getId()).orElse(null));
        if (!team.canAcceptAssignment()) {
            throw new BusinessRuleException("TEAM_UNAVAILABLE",
                    team.getName() + " cannot accept assignments (" + (team.isActive() ? team.getAvailability()
                            : "INACTIVE") + ")");
        }

        User actor = userRepository.getReferenceById(principal.id());
        Instant now = clock.instant();
        Long previousTeamId = null;
        if (current.isPresent()) {
            Assignment previous = current.get();
            previousTeamId = previous.getTeam().getId();
            release(previous, principal, "Reassigned: " + request.reassignReason().trim(), now);
            // Flush the release before inserting, so the partial unique index sees the old row as inactive.
            assignmentRepository.flush();
        }

        Assignment assignment = assignmentRepository.save(
                new Assignment(incident, team, actor, trimToNull(request.note()), now));
        team.setAvailability(TeamAvailability.DISPATCHED);
        incident.setAssignedTeam(team);
        String reason = current.isPresent()
                ? "Reassigned to " + team.getName() + ": " + request.reassignReason().trim()
                : "Dispatched " + team.getName();
        lifecycle.transition(incident, IncidentStatus.ASSIGNED, actor, reason);
        auditService.record(principal, current.isPresent() ? AuditAction.ASSIGNMENT_REASSIGNED
                        : AuditAction.ASSIGNMENT_CREATED, AuditEntity.ASSIGNMENT, assignment.getId(),
                details("incidentId", incident.getId(), "teamId", team.getId(), "previousTeamId", previousTeamId));
        events.publishEvent(new IncidentAssignedEvent(incident.getId(), assignment.getId(), team.getId(),
                previousTeamId, principal.id()));
        return AssignmentResponse.from(assignment);
    }

    /** Used when an incident is cancelled: ends the active assignment and frees the team. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseActiveForIncident(Incident incident, UserPrincipal principal, String reason) {
        assignmentRepository.findFirstByIncidentIdAndStatusIn(incident.getId(), AssignmentStatus.ACTIVE)
                .ifPresent(active -> {
                    teamRepository.findByIdForUpdate(active.getTeam().getId());
                    release(active, principal, reason, clock.instant());
                });
    }

    private void release(Assignment assignment, UserPrincipal principal, String reason, Instant at) {
        assignment.release(reason, at);
        assignment.getTeam().setAvailability(TeamAvailability.AVAILABLE);
        auditService.record(principal, AuditAction.ASSIGNMENT_RELEASED, AuditEntity.ASSIGNMENT, assignment.getId(),
                details("incidentId", assignment.getIncident().getId(), "teamId", assignment.getTeam().getId(),
                        "reason", reason));
    }

    /** Locks the involved team rows in ascending id order to avoid deadlocks; returns the target team. */
    private RescueTeam lockTeams(Long targetTeamId, Long previousTeamId) {
        if (previousTeamId != null && previousTeamId < targetTeamId) {
            teamRepository.findByIdForUpdate(previousTeamId);
        }
        RescueTeam target = teamRepository.findByIdForUpdate(targetTeamId)
                .orElseThrow(() -> new ResourceNotFoundException("Rescue team", targetTeamId));
        if (previousTeamId != null && previousTeamId > targetTeamId) {
            teamRepository.findByIdForUpdate(previousTeamId);
        }
        return target;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trimToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }
}
