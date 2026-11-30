package com.rapidresq.rescueteam.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.common.event.AssignmentAcknowledgedEvent;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageResponse;
import com.rapidresq.operator.entity.IncidentNote;
import com.rapidresq.operator.entity.NoteType;
import com.rapidresq.operator.repository.IncidentNoteRepository;
import com.rapidresq.operator.service.IncidentLifecycleService;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

import static com.rapidresq.admin.service.AuditService.details;

@Service
public class AssignmentService {

    private final AssignmentRepository assignmentRepository;
    private final RescueTeamRepository teamRepository;
    private final UserRepository userRepository;
    private final IncidentNoteRepository noteRepository;
    private final IncidentLifecycleService lifecycle;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public AssignmentService(AssignmentRepository assignmentRepository, RescueTeamRepository teamRepository,
                             UserRepository userRepository, IncidentNoteRepository noteRepository, IncidentLifecycleService lifecycle,
                             AuditService auditService, ApplicationEventPublisher events, Clock clock) {
        this.assignmentRepository = assignmentRepository;
        this.teamRepository = teamRepository;
        this.userRepository = userRepository;
        this.noteRepository = noteRepository;
        this.lifecycle = lifecycle;
        this.auditService = auditService;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public AssignmentResponse acknowledge(UserPrincipal principal, Long assignmentId) {
        Assignment assignment = loadForTeamMember(principal, assignmentId);
        assignment.acknowledge(clock.instant());
        auditService.record(principal, AuditAction.ASSIGNMENT_ACKNOWLEDGED, AuditEntity.ASSIGNMENT, assignmentId,
                details("incidentId", assignment.getIncident().getId()));
        events.publishEvent(new AssignmentAcknowledgedEvent(assignmentId, assignment.getIncident().getId(),
                assignment.getTeam().getId(), assignment.getAssignedBy().getId()));
        return AssignmentResponse.from(assignment);
    }

    @Transactional
    public AssignmentResponse start(UserPrincipal principal, Long assignmentId) {
        Assignment assignment = loadForTeamMember(principal, assignmentId);
        assignment.start(clock.instant());
        User actor = userRepository.getReferenceById(principal.id());
        lifecycle.transition(assignment.getIncident(), IncidentStatus.IN_PROGRESS, actor,
                assignment.getTeam().getName() + " started the response");
        auditService.record(principal, AuditAction.ASSIGNMENT_STARTED, AuditEntity.ASSIGNMENT, assignmentId,
                details("incidentId", assignment.getIncident().getId()));
        return AssignmentResponse.from(assignment);
    }

    @Transactional
    public AssignmentResponse resolve(UserPrincipal principal, Long assignmentId, String resolutionNotes) {
        Assignment assignment = loadForTeamMember(principal, assignmentId);
        Instant now = clock.instant();
        assignment.complete(now);
        Incident incident = assignment.getIncident();
        User actor = userRepository.getReferenceById(principal.id());
        String notes = resolutionNotes.trim();
        incident.setResolutionNotes(notes);
        noteRepository.save(new IncidentNote(incident, actor, NoteType.RESOLUTION, notes));
        lifecycle.transition(incident, IncidentStatus.RESOLVED, actor, "Resolved by " + assignment.getTeam().getName());
        RescueTeam team = teamRepository.findByIdForUpdate(assignment.getTeam().getId()).orElseThrow();
        team.setAvailability(TeamAvailability.AVAILABLE);
        auditService.record(principal, AuditAction.ASSIGNMENT_COMPLETED, AuditEntity.ASSIGNMENT, assignmentId,
                details("incidentId", incident.getId()));
        return AssignmentResponse.from(assignment);
    }

    @Transactional(readOnly = true)
    public PageResponse<AssignmentResponse> list(UserPrincipal principal, Long teamId,
                                                 Collection<AssignmentStatus> statuses, boolean activeOnly, Pageable pageable) {
        Long effectiveTeam = teamId;
        if (principal.role() == Role.RESCUE_TEAM) {
            if (principal.teamId() == null) {
                throw new ForbiddenOperationException("Your account is not linked to a rescue team");
            }
            if (teamId != null && !teamId.equals(principal.teamId())) {
                throw new ForbiddenOperationException("You can only view your own team's assignments");
            }
            effectiveTeam = principal.teamId();
        } else if (!principal.isStaff()) {
            throw new ForbiddenOperationException("You do not have access to assignments");
        }
        Collection<AssignmentStatus> filter = activeOnly ? AssignmentStatus.ACTIVE
                : statuses == null || statuses.isEmpty() ? List.of(AssignmentStatus.values()) : statuses;
        return PageResponse.of(assignmentRepository.search(effectiveTeam, filter, pageable), AssignmentResponse::from);
    }

    @Transactional(readOnly = true)
    public AssignmentResponse get(UserPrincipal principal, Long id) {
        Assignment assignment = assignmentRepository.findDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Assignment", id));
        if (!principal.isStaff() && !isMemberOf(principal, assignment)) {
            throw new ForbiddenOperationException("You do not have access to this assignment");
        }
        return AssignmentResponse.from(assignment);
    }

    private Assignment loadForTeamMember(UserPrincipal principal, Long assignmentId) {
        Assignment assignment = assignmentRepository.findDetailedById(assignmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assignment", assignmentId));
        if (!isMemberOf(principal, assignment)) {
            throw new ForbiddenOperationException("Only members of the assigned team can update this assignment");
        }
        return assignment;
    }

    private static boolean isMemberOf(UserPrincipal principal, Assignment assignment) {
        return principal.role() == Role.RESCUE_TEAM && principal.teamId() != null
                && principal.teamId().equals(assignment.getTeam().getId());
    }
}

