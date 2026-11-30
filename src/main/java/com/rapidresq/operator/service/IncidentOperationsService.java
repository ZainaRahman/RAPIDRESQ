package com.rapidresq.operator.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.citizen.dto.IncidentDtos.IncidentDetailResponse;
import com.rapidresq.citizen.dto.IncidentDtos.NoteRequest;
import com.rapidresq.citizen.dto.IncidentDtos.NoteResponse;
import com.rapidresq.citizen.dto.IncidentDtos.StatusChangeRequest;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.citizen.service.IncidentReportService;
import com.rapidresq.common.exception.BadRequestException;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.operator.entity.IncidentNote;
import com.rapidresq.operator.entity.NoteType;
import com.rapidresq.operator.repository.IncidentNoteRepository;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.repository.AssignmentRepository;

import static com.rapidresq.admin.service.AuditService.details;

/**
 * Operator side of incidents: verifying, rejecting or cancelling a report, overriding the calculated priority
 * and writing notes. (A citizen may also cancel their own report here, before verification.)
 * Dispatch-related transitions (ASSIGNED, IN_PROGRESS, RESOLVED) are only reachable through the assignment workflow.
 */
@Service
public class IncidentOperationsService {

    private final IncidentRepository incidentRepository;
    private final IncidentNoteRepository noteRepository;
    private final AssignmentRepository assignmentRepository;
    private final UserRepository userRepository;
    private final DispatchService dispatchService;
    private final IncidentLifecycleService lifecycle;
    private final IncidentAccessPolicy accessPolicy;
    private final IncidentReportService reportService;
    private final AuditService auditService;

    public IncidentOperationsService(IncidentRepository incidentRepository, IncidentNoteRepository noteRepository,
                                     AssignmentRepository assignmentRepository, UserRepository userRepository, DispatchService dispatchService,
                                     IncidentLifecycleService lifecycle, IncidentAccessPolicy accessPolicy, IncidentReportService reportService,
                                     AuditService auditService) {
        this.incidentRepository = incidentRepository;
        this.noteRepository = noteRepository;
        this.assignmentRepository = assignmentRepository;
        this.userRepository = userRepository;
        this.dispatchService = dispatchService;
        this.lifecycle = lifecycle;
        this.accessPolicy = accessPolicy;
        this.reportService = reportService;
        this.auditService = auditService;
    }

    /** Verify, reject or cancel. */
    @Transactional
    public IncidentDetailResponse changeStatus(UserPrincipal principal, Long id, StatusChangeRequest request) {
        Incident incident = load(id);
        accessPolicy.assertCanView(principal, incident);
        IncidentStatus target = request.status();
        String reason = request.reason() == null || request.reason().isBlank() ? null : request.reason().trim();
        switch (target) {
            case VERIFIED -> requireStaff(principal);
            case REJECTED -> {
                requireStaff(principal);
                requireReason(reason);
            }
            case CANCELLED -> {
                requireStaff(principal);
                if (!accessPolicy.canCancel(principal, incident)) {
                    throw new ForbiddenOperationException("This incident can no longer be cancelled");
                }
                requireReason(reason);
            }
            default -> throw new BadRequestException("USE_ASSIGNMENT_WORKFLOW",
                    target + " is set through the rescue team assignment workflow");
        }
        User actor = userRepository.getReferenceById(principal.id());
        if (target == IncidentStatus.CANCELLED) {
            dispatchService.releaseActiveForIncident(incident, principal, "Incident cancelled: " + reason);
        }
        lifecycle.transition(incident, target, actor, reason);
        return reportService.toDetail(principal, incident);
    }

    @Transactional
    public void cancelReport(UserPrincipal principal, Long id) {
        Incident incident = load(id);
        boolean owner = accessPolicy.isOwner(principal, incident);
        if (!principal.isStaff() && !owner) {
            throw new ForbiddenOperationException("You can only cancel your own incident report");
        }
        if (incident.getStatus().isTerminal()) {
            throw new BusinessRuleException("INCIDENT_ALREADY_CLOSED", "A closed incident cannot be cancelled");
        }
        if (!principal.isStaff() && incident.getStatus() != IncidentStatus.REPORTED) {
            throw new BusinessRuleException("REPORT_CANNOT_BE_CANCELLED",
                    "A reporter may cancel an incident only before it is verified");
        }
        String reason = principal.isStaff() ? "Cancelled by staff" : "Cancelled by reporter";
        if (principal.isStaff()) {
            dispatchService.releaseActiveForIncident(incident, principal, reason);
        }
        User actor = userRepository.getReferenceById(principal.id());
        lifecycle.transition(incident, IncidentStatus.CANCELLED, actor, reason);
    }

    @Transactional
    public NoteResponse addNote(UserPrincipal principal, Long id, NoteRequest request) {
        Incident incident = load(id);
        NoteType type;
        if (principal.isStaff()) {
            type = NoteType.OPERATIONAL;
        } else if (principal.role() == Role.RESCUE_TEAM && principal.teamId() != null
                && assignmentRepository.findFirstByIncidentIdAndStatusIn(id, AssignmentStatus.ACTIVE)
                .filter(a -> a.getTeam().getId().equals(principal.teamId())).isPresent()) {
            type = NoteType.PROGRESS_UPDATE;
        } else {
            throw new ForbiddenOperationException("Only operators or the currently assigned team can add notes");
        }
        User author = userRepository.getReferenceById(principal.id());
        IncidentNote note = noteRepository.save(new IncidentNote(incident, author, type, request.content().trim()));
        auditService.record(principal, AuditAction.INCIDENT_NOTE_ADDED, AuditEntity.INCIDENT, id,
                details("noteId", note.getId(), "type", type));
        return NoteResponse.from(note);
    }

    private Incident load(Long id) {
        return incidentRepository.findDetailedById(id).orElseThrow(() -> new ResourceNotFoundException("Incident", id));
    }

    private static void requireStaff(UserPrincipal principal) {
        if (!principal.isStaff()) {
            throw new ForbiddenOperationException("Only operators and administrators can perform this action");
        }
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.length() < 5) {
            throw new BadRequestException("REASON_REQUIRED", "A reason of at least 5 characters is required");
        }
    }
}
