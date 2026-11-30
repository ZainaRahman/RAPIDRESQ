package com.rapidresq.operator.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.common.event.IncidentStatusChangedEvent;
import com.rapidresq.operator.entity.IncidentStatusHistory;
import com.rapidresq.operator.repository.IncidentStatusHistoryRepository;

import static com.rapidresq.admin.service.AuditService.details;

/**
 * The only component allowed to change an incident's status. Every transition is validated by the
 * {@link IncidentStateMachine}, appended to the status history, audited and published as a domain event -
 * all inside the caller's transaction ({@code MANDATORY}), so they succeed or fail together.
 */
@Service
public class IncidentLifecycleService {

    private final IncidentStateMachine stateMachine;
    private final IncidentStatusHistoryRepository historyRepository;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public IncidentLifecycleService(IncidentStateMachine stateMachine,
                                    IncidentStatusHistoryRepository historyRepository, AuditService auditService,
                                    ApplicationEventPublisher events, Clock clock) {
        this.stateMachine = stateMachine;
        this.historyRepository = historyRepository;
        this.auditService = auditService;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordCreation(Incident incident, User actor, Instant at) {
        historyRepository.save(new IncidentStatusHistory(incident, null, IncidentStatus.REPORTED, actor,
                "Incident reported", at));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void transition(Incident incident, IncidentStatus target, User actor, String reason) {
        transitionAt(incident, target, actor, reason, clock.instant());
    }

    /** Variant with an explicit timestamp, used by the development seeder to build realistic timelines. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void transitionAt(Incident incident, IncidentStatus target, User actor, String reason, Instant at) {
        IncidentStatus from = incident.getStatus();
        stateMachine.validate(from, target);
        incident.setStatus(target);
        switch (target) {
            case VERIFIED -> incident.setVerifiedAt(at);
            case RESOLVED -> incident.setResolvedAt(at);
            case REJECTED, CANCELLED -> incident.setStatusReason(reason);
            default -> {
                // no additional timestamps
            }
        }
        historyRepository.save(new IncidentStatusHistory(incident, from, target, actor, reason, at));
        auditService.record(actor, AuditAction.INCIDENT_STATUS_CHANGED, AuditEntity.INCIDENT, incident.getId(),
                details("from", from, "to", target, "reason", reason));
        events.publishEvent(new IncidentStatusChangedEvent(incident.getId(), from, target, actor.getId(), reason));
    }
}
