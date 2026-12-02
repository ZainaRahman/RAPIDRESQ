package com.rapidresq.operator.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import com.rapidresq.common.event.IncidentAssignedEvent;
import com.rapidresq.common.exception.BadRequestException;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.operator.repository.IncidentNoteRepository;
import com.rapidresq.rescueteam.dto.AssignmentRequests.CreateAssignmentRequest;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

import static com.rapidresq.TestData.assignment;
import static com.rapidresq.TestData.incident;
import static com.rapidresq.TestData.principal;
import static com.rapidresq.TestData.team;
import static com.rapidresq.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispatchServiceTest {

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

    DispatchService service;

    final User operator = user(10L, Role.OPERATOR);
    final User citizen = user(20L, Role.CITIZEN);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-03-01T12:00:00Z"), ZoneOffset.UTC);
        service = new DispatchService(assignmentRepository, incidentRepository, teamRepository, userRepository,
                lifecycle, auditService, events, clock);
    }

    private void stubIncident(Incident incident) {
        when(incidentRepository.findDetailedById(incident.getId())).thenReturn(Optional.of(incident));
    }

    @Test
    void assignsAvailableTeamToVerifiedIncident() {
        Incident incident = incident(1L, citizen, IncidentStatus.VERIFIED);
        RescueTeam team = team(5L, TeamAvailability.AVAILABLE);
        stubIncident(incident);
        when(assignmentRepository.findFirstByIncidentIdAndStatusIn(eq(1L), any())).thenReturn(Optional.empty());
        when(teamRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(team));
        when(userRepository.getReferenceById(10L)).thenReturn(operator);
        when(assignmentRepository.save(any(Assignment.class))).thenAnswer(inv -> inv.getArgument(0));

        AssignmentResponse response = service.assign(principal(operator), new CreateAssignmentRequest(1L, 5L, "go", null));

        assertThat(response.status()).isEqualTo(AssignmentStatus.PENDING);
        assertThat(team.getAvailability()).isEqualTo(TeamAvailability.DISPATCHED);
        assertThat(incident.getAssignedTeam()).isSameAs(team);
        verify(lifecycle).transition(eq(incident), eq(IncidentStatus.ASSIGNED), eq(operator), anyString());
        ArgumentCaptor<IncidentAssignedEvent> event = ArgumentCaptor.forClass(IncidentAssignedEvent.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().isReassignment()).isFalse();
    }

    @Test
    void refusesUnavailableTeam() {
        Incident incident = incident(1L, citizen, IncidentStatus.VERIFIED);
        stubIncident(incident);
        when(assignmentRepository.findFirstByIncidentIdAndStatusIn(eq(1L), any())).thenReturn(Optional.empty());
        when(teamRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(team(5L, TeamAvailability.OFF_DUTY)));

        assertThatThrownBy(() -> service.assign(principal(operator), new CreateAssignmentRequest(1L, 5L, null, null)))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("TEAM_UNAVAILABLE");
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void refusesInactiveTeamEvenIfMarkedAvailable() {
        Incident incident = incident(1L, citizen, IncidentStatus.VERIFIED);
        RescueTeam inactive = team(5L, TeamAvailability.AVAILABLE);
        inactive.setActive(false);
        stubIncident(incident);
        when(assignmentRepository.findFirstByIncidentIdAndStatusIn(eq(1L), any())).thenReturn(Optional.empty());
        when(teamRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> service.assign(principal(operator), new CreateAssignmentRequest(1L, 5L, null, null)))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("INACTIVE");
    }

    @Test
    void refusesUnverifiedIncident() {
        stubIncident(incident(1L, citizen, IncidentStatus.REPORTED));
        assertThatThrownBy(() -> service.assign(principal(operator), new CreateAssignmentRequest(1L, 5L, null, null)))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("INCIDENT_NOT_ASSIGNABLE");
    }

    @Test
    void citizensCannotAssignTeams() {
        assertThatThrownBy(() -> service.assign(principal(citizen), new CreateAssignmentRequest(1L, 5L, null, null)))
                .isInstanceOf(ForbiddenOperationException.class);
        verify(incidentRepository, never()).findDetailedById(any());
    }

    @Test
    void reassignmentRequiresReason() {
        Incident incident = incident(1L, citizen, IncidentStatus.ASSIGNED);
        Assignment current = assignment(3L, incident, team(4L, TeamAvailability.DISPATCHED), operator);
        stubIncident(incident);
        when(assignmentRepository.findFirstByIncidentIdAndStatusIn(eq(1L), any())).thenReturn(Optional.of(current));

        assertThatThrownBy(() -> service.assign(principal(operator), new CreateAssignmentRequest(1L, 5L, null, " ")))
                .isInstanceOf(BadRequestException.class).extracting("code").isEqualTo("REASSIGN_REASON_REQUIRED");
    }

    @Test
    void reassignmentReleasesPreviousTeam() {
        Incident incident = incident(1L, citizen, IncidentStatus.ASSIGNED);
        RescueTeam oldTeam = team(4L, TeamAvailability.DISPATCHED);
        RescueTeam newTeam = team(5L, TeamAvailability.AVAILABLE);
        Assignment current = assignment(3L, incident, oldTeam, operator);
        stubIncident(incident);
        when(assignmentRepository.findFirstByIncidentIdAndStatusIn(eq(1L), any())).thenReturn(Optional.of(current));
        when(teamRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(oldTeam));
        when(teamRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(newTeam));
        when(userRepository.getReferenceById(10L)).thenReturn(operator);
        when(assignmentRepository.save(any(Assignment.class))).thenAnswer(inv -> inv.getArgument(0));

        service.assign(principal(operator), new CreateAssignmentRequest(1L, 5L, null, "Closer team available"));

        assertThat(current.getStatus()).isEqualTo(AssignmentStatus.RELEASED);
        assertThat(oldTeam.getAvailability()).isEqualTo(TeamAvailability.AVAILABLE);
        assertThat(newTeam.getAvailability()).isEqualTo(TeamAvailability.DISPATCHED);
        verify(assignmentRepository).flush();
        ArgumentCaptor<IncidentAssignedEvent> event = ArgumentCaptor.forClass(IncidentAssignedEvent.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue().previousTeamId()).isEqualTo(4L);
    }

    @Test
    void sameTeamCannotBeAssignedTwice() {
        Incident incident = incident(1L, citizen, IncidentStatus.ASSIGNED);
        Assignment current = assignment(3L, incident, team(5L, TeamAvailability.DISPATCHED), operator);
        stubIncident(incident);
        when(assignmentRepository.findFirstByIncidentIdAndStatusIn(eq(1L), any())).thenReturn(Optional.of(current));

        assertThatThrownBy(() -> service.assign(principal(operator), new CreateAssignmentRequest(1L, 5L, null, "x")))
                .isInstanceOf(BusinessRuleException.class).extracting("code").isEqualTo("ALREADY_ASSIGNED");
    }
}
