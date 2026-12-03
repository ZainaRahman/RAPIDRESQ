package com.rapidresq.citizen.service;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.rapidresq.admin.entity.User;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.Notification;
import com.rapidresq.citizen.entity.NotificationType;
import com.rapidresq.rescueteam.entity.RescueTeam;

/**
 * Factory pattern: the only place that knows how each kind of notification is worded. Listeners decide
 * <em>who</em> is notified; this factory decides <em>what</em> they receive, keeping message templates
 * consistent and testable.
 */
@Component
public class NotificationFactory {

    public Notification reportReceived(User reporter, Incident incident) {
        return new Notification(reporter, NotificationType.INCIDENT_SUBMITTED, "Report received",
                "Your report " + ref(incident) + " \"" + incident.getTitle()
                        + "\" was received and is awaiting operator verification.",
                incident.getId());
    }

    public Notification newIncidentForReview(User operator, Incident incident) {
        return new Notification(operator, NotificationType.INCIDENT_NEW_FOR_REVIEW,
                "New " + incident.getPriority() + " priority incident",
                ref(incident) + " " + humanize(incident.getCategory().name()) + " at " + incident.getAddress()
                        + " needs verification.",
                incident.getId());
    }

    /** Status updates sent to the reporter. ASSIGNED is covered by {@link #teamAssigned}. */
    public Optional<Notification> statusChangedForReporter(User reporter, Incident incident, IncidentStatus status,
                                                           String reason) {
        String suffix = reason == null || reason.isBlank() ? "" : " Reason: " + reason;
        return switch (status) {
            case VERIFIED -> Optional.of(new Notification(reporter, NotificationType.INCIDENT_VERIFIED,
                    "Report verified", "Your report " + ref(incident) + " was verified by an operator.",
                    incident.getId()));
            case REJECTED -> Optional.of(new Notification(reporter, NotificationType.INCIDENT_REJECTED,
                    "Report rejected", truncate("Your report " + ref(incident) + " was rejected." + suffix),
                    incident.getId()));
            case CANCELLED -> Optional.of(new Notification(reporter, NotificationType.INCIDENT_CANCELLED,
                    "Report cancelled", truncate("Report " + ref(incident) + " was cancelled." + suffix),
                    incident.getId()));
            case IN_PROGRESS -> Optional.of(new Notification(reporter, NotificationType.INCIDENT_IN_PROGRESS,
                    "Response in progress", "A rescue team is now actively responding to " + ref(incident) + ".",
                    incident.getId()));
            case RESOLVED -> Optional.of(new Notification(reporter, NotificationType.INCIDENT_RESOLVED,
                    "Incident resolved", "Incident " + ref(incident) + " has been marked as resolved.",
                    incident.getId()));
            default -> Optional.empty();
        };
    }

    public Notification resolvedForOperator(User operator, Incident incident) {
        return new Notification(operator, NotificationType.INCIDENT_RESOLVED, "Incident resolved",
                ref(incident) + " \"" + incident.getTitle() + "\" was resolved by "
                        + (incident.getAssignedTeam() == null ? "the assigned team"
                        : incident.getAssignedTeam().getName())
                        + ".",
                incident.getId());
    }

    public Notification teamAssigned(User reporter, Incident incident, RescueTeam team) {
        return new Notification(reporter, NotificationType.INCIDENT_ASSIGNED, "Rescue team assigned",
                team.getName() + " has been assigned to your report " + ref(incident) + ".", incident.getId());
    }

    public Notification assignmentReceived(User member, Incident incident) {
        return new Notification(member, NotificationType.ASSIGNMENT_RECEIVED,
                "New " + incident.getPriority() + " assignment",
                truncate(ref(incident) + " " + incident.getTitle() + " at " + incident.getAddress()
                        + ". Please acknowledge."),
                incident.getId());
    }

    public Notification assignmentReleased(User member, Incident incident) {
        return new Notification(member, NotificationType.ASSIGNMENT_RELEASED, "Assignment released",
                "Your team has been released from " + ref(incident) + ".", incident.getId());
    }

    public Notification assignmentAcknowledged(User operator, Incident incident, RescueTeam team) {
        return new Notification(operator, NotificationType.ASSIGNMENT_ACKNOWLEDGED, "Assignment acknowledged",
                team.getName() + " acknowledged " + ref(incident) + ".", incident.getId());
    }

    private static String ref(Incident incident) {
        return incident.getReference();
    }

    private static String humanize(String enumName) {
        String lower = enumName.replace('_', ' ').toLowerCase();
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static String truncate(String message) {
        return message.length() <= 500 ? message : message.substring(0, 497) + "...";
    }
}
