package com.rapidresq.citizen.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.Notification;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.citizen.repository.NotificationRepository;
import com.rapidresq.common.event.AssignmentAcknowledgedEvent;
import com.rapidresq.common.event.IncidentAssignedEvent;
import com.rapidresq.common.event.IncidentReportedEvent;
import com.rapidresq.common.event.IncidentStatusChangedEvent;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

/**
 * Observer pattern: reacts to incident lifecycle events and generates in-app notifications.
 * <p>
 * Listeners run {@code AFTER_COMMIT} in a new transaction, so notifications are only produced for changes
 * that were actually committed, and a notification failure can never roll back an emergency operation.
 * Trade-off: if writing a notification fails it is logged, not retried (a transactional outbox would be the
 * production-grade improvement; see docs/DESIGN_PATTERNS.md).
 */
@Component
public class IncidentNotificationListener {

    private static final Logger log = LoggerFactory.getLogger(IncidentNotificationListener.class);

    private final IncidentRepository incidentRepository;
    private final UserRepository userRepository;
    private final RescueTeamRepository teamRepository;
    private final AssignmentRepository assignmentRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationFactory factory;

    public IncidentNotificationListener(IncidentRepository incidentRepository, UserRepository userRepository,
                                        RescueTeamRepository teamRepository, AssignmentRepository assignmentRepository,
                                        NotificationRepository notificationRepository, NotificationFactory factory) {
        this.incidentRepository = incidentRepository;
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.assignmentRepository = assignmentRepository;
        this.notificationRepository = notificationRepository;
        this.factory = factory;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onIncidentReported(IncidentReportedEvent event) {
        Incident incident = loadIncident(event.incidentId());
        if (incident == null) {
            return;
        }
        List<Notification> batch = new ArrayList<>();
        batch.add(factory.reportReceived(incident.getReporter(), incident));
        for (User operator : userRepository.findByRoleAndActiveTrue(Role.OPERATOR)) {
            if (!operator.getId().equals(event.reporterId())) {
                batch.add(factory.newIncidentForReview(operator, incident));
            }
        }
        save(batch);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onStatusChanged(IncidentStatusChangedEvent event) {
        Incident incident = loadIncident(event.incidentId());
        if (incident == null) {
            return;
        }
        List<Notification> batch = new ArrayList<>();
        User reporter = incident.getReporter();
        if (!reporter.getId().equals(event.actorId())) {
            factory.statusChangedForReporter(reporter, incident, event.toStatus(), event.reason()).ifPresent(batch::add);
        }
        if (event.toStatus() == IncidentStatus.RESOLVED) {
            assignmentRepository.findByIncidentIdOrderByAssignedAtDescIdDesc(incident.getId()).stream()
                    .filter(a -> a.getStatus() == AssignmentStatus.COMPLETED)
                    .map(Assignment::getAssignedBy)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .ifPresent(operator -> batch.add(factory.resolvedForOperator(operator, incident)));
        }
        save(batch);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onIncidentAssigned(IncidentAssignedEvent event) {
        Incident incident = loadIncident(event.incidentId());
        RescueTeam team = teamRepository.findById(event.teamId()).orElse(null);
        if (incident == null || team == null) {
            return;
        }
        List<Notification> batch = new ArrayList<>();
        batch.add(factory.teamAssigned(incident.getReporter(), incident, team));
        userRepository.findByTeamIdAndActiveTrue(team.getId())
                .forEach(member -> batch.add(factory.assignmentReceived(member, incident)));
        if (event.isReassignment()) {
            userRepository.findByTeamIdAndActiveTrue(event.previousTeamId())
                    .forEach(member -> batch.add(factory.assignmentReleased(member, incident)));
        }
        save(batch);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onAssignmentAcknowledged(AssignmentAcknowledgedEvent event) {
        Incident incident = loadIncident(event.incidentId());
        RescueTeam team = teamRepository.findById(event.teamId()).orElse(null);
        User operator = userRepository.findById(event.assignedById()).orElse(null);
        if (incident == null || team == null || operator == null || !operator.isActive()) {
            return;
        }
        save(List.of(factory.assignmentAcknowledged(operator, incident, team)));
    }

    private Incident loadIncident(Long id) {
        Incident incident = incidentRepository.findDetailedById(id).orElse(null);
        if (incident == null) {
            log.warn("Skipping notifications: incident {} no longer exists", id);
        }
        return incident;
    }

    private void save(List<Notification> notifications) {
        if (!notifications.isEmpty()) {
            notificationRepository.saveAll(notifications);
        }
    }
}

