package com.rapidresq.rescueteam.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.common.event.AssignmentAcknowledgedEvent;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.operator.repository.IncidentNoteRepository;
import com.rapidresq.operator.service.IncidentLifecycleService;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

import static com.rapidresq.TestData.assignment;
import static com.rapidresq.TestData.incident;
import static com.rapidresq.TestData.member;
import static com.rapidresq.TestData.principal;
import static com.rapidresq.TestData.team;
import static com.rapidresq.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssignmentServiceTest {

    @Mock
    AssignmentRepository assignmentRepository;
    @Mock
    IncidentRepository incidentRepository;
    @Mock
    RescueTeamRepository teamRepository;
    @Mock
    UserRepository userRepository;
    @Mock
    IncidentNoteRepository noteRepository;
    @Mock
    IncidentLifecycleService lifecycle;
    @Mock
    AuditService auditService;
    @Mock
    ApplicationEventPublisher events;

    AssignmentService service;

    final User operator = user(10L, Role.OPERATOR);
    final User citizen = user(20L, Role.CITIZEN);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-03-01T12:00:00Z"), ZoneOffset.UTC);
        service = new AssignmentService(assignmentRepository, teamRepository, userRepository, noteRepository,
                lifecycle, auditService, events, clock);
    }

    private void stubIncident(Incident incident) {
        when(incidentRepository.findDetailedById(incident.getId())).thenReturn(Optional.of(incident));
    }

    @Test
    void onlyMembersOfAssignedTeamCanAcknowledge() {
        RescueTeam assigned = team(5L, TeamAvailability.DISPATCHED);
        RescueTeam other = team(6L, TeamAvailability.AVAILABLE);
        Assignment a = assignment(3L, incident(1L, citizen, IncidentStatus.ASSIGNED), assigned, operator);
        when(assignmentRepository.findDetailedById(3L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.acknowledge(principal(member(30L, other)), 3L))
                .isInstanceOf(ForbiddenOperationException.class);
        assertThatThrownBy(() -> service.acknowledge(principal(operator), 3L))
                .isInstanceOf(ForbiddenOperationException.class);
        assertThat(a.getStatus()).isEqualTo(AssignmentStatus.PENDING);
    }

    @Test
    void acknowledgementNotifiesDispatcherViaEvent() {
        RescueTeam assigned = team(5L, TeamAvailability.DISPATCHED);
        Assignment a = assignment(3L, incident(1L, citizen, IncidentStatus.ASSIGNED), assigned, operator);
        when(assignmentRepository.findDetailedById(3L)).thenReturn(Optional.of(a));

        service.acknowledge(principal(member(30L, assigned)), 3L);

        assertThat(a.getStatus()).isEqualTo(AssignmentStatus.ACKNOWLEDGED);
        verify(events).publishEvent(new AssignmentAcknowledgedEvent(3L, 1L, 5L, 10L));
    }

    @Test
    void resolvingFreesTheTeamAndResolvesIncident() {
        RescueTeam assigned = team(5L, TeamAvailability.DISPATCHED);
        Incident incident = incident(1L, citizen, IncidentStatus.IN_PROGRESS);
        Assignment a = assignment(3L, incident, assigned, operator);
        a.acknowledge(Instant.now());
        a.start(Instant.now());
        User crew = member(30L, assigned);
        when(assignmentRepository.findDetailedById(3L)).thenReturn(Optional.of(a));
        when(userRepository.getReferenceById(30L)).thenReturn(crew);
        when(teamRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(assigned));

        service.resolve(principal(crew), 3L, "  Fire extinguished, scene safe.  ");

        assertThat(a.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);
        assertThat(assigned.getAvailability()).isEqualTo(TeamAvailability.AVAILABLE);
        assertThat(incident.getResolutionNotes()).isEqualTo("Fire extinguished, scene safe.");
        verify(lifecycle).transition(eq(incident), eq(IncidentStatus.RESOLVED), eq(crew), anyString());
        verify(noteRepository).save(any());
    }

    @Test
    void rescueTeamCannotListAnotherTeamsAssignments() {
        RescueTeam mine = team(5L, TeamAvailability.AVAILABLE);
        assertThatThrownBy(() -> service.list(principal(member(30L, mine)), 6L, null, false, null))
                .isInstanceOf(ForbiddenOperationException.class);
    }
}
