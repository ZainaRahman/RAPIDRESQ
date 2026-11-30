package com.rapidresq.citizen.service;

import java.time.Clock;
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
import com.rapidresq.citizen.dto.IncidentDtos.CreateIncidentRequest;
import com.rapidresq.citizen.dto.IncidentDtos.IncidentDetailResponse;
import com.rapidresq.citizen.dto.IncidentDtos.IncidentSummaryResponse;
import com.rapidresq.citizen.dto.IncidentDtos.NoteResponse;
import com.rapidresq.citizen.dto.IncidentDtos.ReporterInfo;
import com.rapidresq.citizen.dto.IncidentDtos.StatusHistoryResponse;
import com.rapidresq.citizen.dto.IncidentSearchCriteria;
import com.rapidresq.citizen.dto.PriorityAssessment;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.citizen.repository.IncidentSpecifications;
import com.rapidresq.citizen.service.priority.PriorityEngine;
import com.rapidresq.common.event.IncidentReportedEvent;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageResponse;
import com.rapidresq.operator.repository.IncidentNoteRepository;
import com.rapidresq.operator.repository.IncidentStatusHistoryRepository;
import com.rapidresq.operator.service.IncidentAccessPolicy;
import com.rapidresq.operator.service.IncidentLifecycleService;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.repository.AssignmentRepository;

import static com.rapidresq.admin.service.AuditService.details;

/**
 * Citizen side of incidents: reporting an emergency, searching the reports a caller may see, and building
 * the per-viewer incident detail. Operator actions (verify, reject, priority, notes) live in
 * {@code operator.service.IncidentOperationsService}.
 */
@Service
public class IncidentReportService {

    private final IncidentRepository incidentRepository;
    private final IncidentStatusHistoryRepository historyRepository;
    private final IncidentNoteRepository noteRepository;
    private final AssignmentRepository assignmentRepository;
    private final UserRepository userRepository;
    private final PriorityEngine priorityEngine;
    private final IncidentLifecycleService lifecycle;
    private final IncidentAccessPolicy accessPolicy;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public IncidentReportService(IncidentRepository incidentRepository,
                                 IncidentStatusHistoryRepository historyRepository, IncidentNoteRepository noteRepository,
                                 AssignmentRepository assignmentRepository, UserRepository userRepository, PriorityEngine priorityEngine,
                                 IncidentLifecycleService lifecycle, IncidentAccessPolicy accessPolicy, AuditService auditService,
                                 ApplicationEventPublisher events, Clock clock) {
        this.incidentRepository = incidentRepository;
        this.historyRepository = historyRepository;
        this.noteRepository = noteRepository;
        this.assignmentRepository = assignmentRepository;
        this.userRepository = userRepository;
        this.priorityEngine = priorityEngine;
        this.lifecycle = lifecycle;
        this.accessPolicy = accessPolicy;
        this.auditService = auditService;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public IncidentDetailResponse create(UserPrincipal principal, CreateIncidentRequest request) {
        if (principal.role() == Role.RESCUE_TEAM) {
            throw new ForbiddenOperationException("Rescue team accounts cannot submit incident reports");
        }
        User reporter = userRepository.findById(principal.id())
                .orElseThrow(() -> new ResourceNotFoundException("User", principal.id()));
        PriorityAssessment assessment = priorityEngine.assess(new PriorityInput(request.category(),
                request.severity(), request.urgency(), request.peopleAffected()));
        Incident incident = new Incident(request.category(), request.title().trim(), request.description().trim(),
                request.address().trim(), request.latitude(), request.longitude(), request.severity(),
                request.urgency(), request.peopleAffected(), reporter);
        incident.applyAssessment(assessment);
        incidentRepository.save(incident);
        lifecycle.recordCreation(incident, reporter, clock.instant());
        auditService.record(principal, AuditAction.INCIDENT_CREATED, AuditEntity.INCIDENT, incident.getId(),
                details("category", incident.getCategory(), "priority", incident.getPriority(), "score",
                        incident.getPriorityScore()));
        events.publishEvent(new IncidentReportedEvent(incident.getId(), reporter.getId()));
        return toDetail(principal, incident);
    }

    @Transactional(readOnly = true)
    public PageResponse<IncidentSummaryResponse> search(UserPrincipal principal, IncidentSearchCriteria criteria,
                                                        Pageable pageable) {
        var spec = IncidentSpecifications.visibleTo(principal).and(IncidentSpecifications.matching(criteria));
        return PageResponse.of(incidentRepository.findAll(spec, pageable), IncidentSummaryResponse::from);
    }

    @Transactional(readOnly = true)
    public IncidentDetailResponse get(UserPrincipal principal, Long id) {
        Incident incident = load(id);
        accessPolicy.assertCanView(principal, incident);
        return toDetail(principal, incident);
    }

    /**
     * Builds the incident view for this caller. Internal details (notes, dispatch history, priority breakdown)
     * are filled only for staff and the assigned team; citizens receive {@code null} for them.
     */
    public IncidentDetailResponse toDetail(UserPrincipal principal, Incident incident) {
        boolean operational = accessPolicy.canViewOperationalDetails(principal, incident);
        boolean seesReporter = operational || accessPolicy.isOwner(principal, incident);
        List<StatusHistoryResponse> history = historyRepository
                .findByIncidentIdOrderByChangedAtAscIdAsc(incident.getId()).stream()
                .map(StatusHistoryResponse::from).toList();
        List<NoteResponse> notes = null;
        List<AssignmentResponse> assignments = null;
        PriorityAssessment assessment = null;
        Assignment active = null;
        if (operational) {
            notes = noteRepository.findByIncidentIdOrderByCreatedAtAscIdAsc(incident.getId()).stream()
                    .map(NoteResponse::from).toList();
            List<Assignment> all = incident.getId() == null ? List.of()
                    : assignmentRepository.findByIncidentIdOrderByAssignedAtDescIdDesc(incident.getId());
            assignments = all.stream().map(AssignmentResponse::from).toList();
            active = all.stream().filter(a -> a.getStatus().isActive()).findFirst().orElse(null);
            assessment = priorityEngine.assess(new PriorityInput(incident.getCategory(), incident.getSeverity(),
                    incident.getUrgency(), incident.getPeopleAffected()));
        }
        User reporter = incident.getReporter();
        return new IncidentDetailResponse(incident.getId(), incident.getReference(), incident.getCategory(),
                incident.getTitle(), incident.getDescription(), incident.getAddress(), incident.getLatitude(),
                incident.getLongitude(), incident.getSeverity(), incident.getUrgency(), incident.getPeopleAffected(),
                incident.getPriority(), incident.getCalculatedPriority(), incident.getPriorityScore(),
                incident.getStatus(), incident.getStatusReason(), incident.getResolutionNotes(),
                seesReporter ? new ReporterInfo(reporter.getId(), reporter.getFullName(), reporter.getEmail(),
                        reporter.getPhone()) : null,
                incident.getAssignedTeam() == null ? null : incident.getAssignedTeam().getId(),
                incident.getAssignedTeam() == null ? null : incident.getAssignedTeam().getName(),
                incident.getCreatedAt(), incident.getUpdatedAt(), incident.getVerifiedAt(), incident.getResolvedAt(),
                assessment, history, notes, assignments, active == null ? null : AssignmentResponse.from(active),
                accessPolicy.allowedActions(principal, incident, active));
    }

    private Incident load(Long id) {
        return incidentRepository.findDetailedById(id).orElseThrow(() -> new ResourceNotFoundException("Incident", id));
    }
}
