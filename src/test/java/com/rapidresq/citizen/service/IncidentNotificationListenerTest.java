package com.rapidresq.citizen.service;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.Notification;
import com.rapidresq.citizen.entity.NotificationType;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.citizen.repository.NotificationRepository;
import com.rapidresq.common.event.IncidentAssignedEvent;
import com.rapidresq.common.event.IncidentReportedEvent;
import com.rapidresq.common.event.IncidentStatusChangedEvent;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

import static com.rapidresq.TestData.incident;
import static com.rapidresq.TestData.member;
import static com.rapidresq.TestData.team;
import static com.rapidresq.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentNotificationListenerTest {

    @Mock
    IncidentRepository incidentRepository;
    @Mock
    UserRepository userRepository;
    @Mock
    RescueTeamRepository teamRepository;
    @Mock
    AssignmentRepository assignmentRepository;
    @Mock
    NotificationRepository notificationRepository;

    IncidentNotificationListener listener;

    final User reporter = user(1L, Role.CITIZEN);
    final User operatorA = user(2L, Role.OPERATOR);
    final User operatorB = user(3L, Role.OPERATOR);

    @BeforeEach
    void setUp() {
        listener = new IncidentNotificationListener(incidentRepository, userRepository, teamRepository,
                assignmentRepository, notificationRepository, new NotificationFactory());
    }

    @SuppressWarnings("unchecked")
    private List<Notification> savedNotifications() {
        ArgumentCaptor<List<Notification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    void newReportNotifiesReporterAndEveryOperator() {
        Incident incident = incident(10L, reporter, IncidentStatus.REPORTED);
        when(incidentRepository.findDetailedById(10L)).thenReturn(Optional.of(incident));
        when(userRepository.findByRoleAndActiveTrue(Role.OPERATOR)).thenReturn(List.of(operatorA, operatorB));

        listener.onIncidentReported(new IncidentReportedEvent(10L, 1L));

        List<Notification> saved = savedNotifications();
        assertThat(saved).extracting(n -> n.getRecipient().getId()).containsExactly(1L, 2L, 3L);
        assertThat(saved.get(0).getType()).isEqualTo(NotificationType.INCIDENT_SUBMITTED);
        assertThat(saved.get(1).getType()).isEqualTo(NotificationType.INCIDENT_NEW_FOR_REVIEW);
        assertThat(saved).allSatisfy(n -> assertThat(n.getIncidentId()).isEqualTo(10L));
    }

    @Test
    void operatorFilingAReportIsNotNotifiedTwice() {
        Incident incident = incident(10L, operatorA, IncidentStatus.REPORTED);
        when(incidentRepository.findDetailedById(10L)).thenReturn(Optional.of(incident));
        when(userRepository.findByRoleAndActiveTrue(Role.OPERATOR)).thenReturn(List.of(operatorA, operatorB));

        listener.onIncidentReported(new IncidentReportedEvent(10L, 2L));

        assertThat(savedNotifications()).extracting(n -> n.getRecipient().getId()).containsExactly(2L, 3L);
    }

    @Test
    void verificationNotifiesReporter() {
        Incident incident = incident(10L, reporter, IncidentStatus.VERIFIED);
        when(incidentRepository.findDetailedById(10L)).thenReturn(Optional.of(incident));

        listener.onStatusChanged(new IncidentStatusChangedEvent(10L, IncidentStatus.REPORTED, IncidentStatus.VERIFIED, 2L, null));

        List<Notification> saved = savedNotifications();
        assertThat(saved).singleElement().extracting(Notification::getType).isEqualTo(NotificationType.INCIDENT_VERIFIED);
    }

    @Test
    void rejectionMessageIncludesReason() {
        Incident incident = incident(10L, reporter, IncidentStatus.REJECTED);
        when(incidentRepository.findDetailedById(10L)).thenReturn(Optional.of(incident));

        listener.onStatusChanged(new IncidentStatusChangedEvent(10L, IncidentStatus.REPORTED, IncidentStatus.REJECTED,
                2L, "Duplicate report"));

        assertThat(savedNotifications().get(0).getMessage()).contains("Duplicate report");
    }

    @Test
    void reporterIsNotNotifiedOfTheirOwnCancellation() {
        Incident incident = incident(10L, reporter, IncidentStatus.CANCELLED);
        when(incidentRepository.findDetailedById(10L)).thenReturn(Optional.of(incident));

        listener.onStatusChanged(new IncidentStatusChangedEvent(10L, IncidentStatus.REPORTED, IncidentStatus.CANCELLED,
                1L, "False alarm"));

        verify(notificationRepository, never()).saveAll(any());
    }

    @Test
    void assignmentNotifiesReporterTeamAndReleasedTeam() {
        RescueTeam newTeam = team(5L, TeamAvailability.DISPATCHED);
        Incident incident = incident(10L, reporter, IncidentStatus.ASSIGNED);
        when(incidentRepository.findDetailedById(10L)).thenReturn(Optional.of(incident));
        when(teamRepository.findById(5L)).thenReturn(Optional.of(newTeam));
        when(userRepository.findByTeamIdAndActiveTrue(5L)).thenReturn(List.of(member(30L, newTeam)));
        when(userRepository.findByTeamIdAndActiveTrue(4L)).thenReturn(List.of(member(40L, team(4L, TeamAvailability.AVAILABLE))));

        listener.onIncidentAssigned(new IncidentAssignedEvent(10L, 99L, 5L, 4L, 2L));

        assertThat(savedNotifications()).extracting(Notification::getType).containsExactly(
                NotificationType.INCIDENT_ASSIGNED, NotificationType.ASSIGNMENT_RECEIVED,
                NotificationType.ASSIGNMENT_RELEASED);
    }

    @Test
    void factoryHasNoReporterMessageForAssignedStatus() {
        // ASSIGNED is announced by the dedicated assignment event, so the status listener stays silent.
        assertThat(new NotificationFactory().statusChangedForReporter(reporter,
                incident(10L, reporter, IncidentStatus.ASSIGNED), IncidentStatus.ASSIGNED, null)).isEmpty();
    }
}
