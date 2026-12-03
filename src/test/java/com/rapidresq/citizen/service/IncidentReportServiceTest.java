package com.rapidresq.citizen.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.citizen.dto.IncidentDtos.CreateIncidentRequest;
import com.rapidresq.citizen.dto.IncidentDtos.IncidentDetailResponse;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.PriorityLevel;
import com.rapidresq.citizen.entity.Severity;
import com.rapidresq.citizen.entity.Urgency;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.citizen.service.priority.DefaultPriorityStrategy;
import com.rapidresq.citizen.service.priority.FirePriorityStrategy;
import com.rapidresq.citizen.service.priority.PriorityEngine;
import com.rapidresq.citizen.service.priority.PriorityStrategyFactory;
import com.rapidresq.common.event.IncidentReportedEvent;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.operator.repository.IncidentNoteRepository;
import com.rapidresq.operator.repository.IncidentStatusHistoryRepository;
import com.rapidresq.operator.service.IncidentAccessPolicy;
import com.rapidresq.operator.service.IncidentLifecycleService;
import com.rapidresq.operator.service.IncidentStateMachine;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.repository.AssignmentRepository;

import static com.rapidresq.TestData.incident;
import static com.rapidresq.TestData.member;
import static com.rapidresq.TestData.principal;
import static com.rapidresq.TestData.team;
import static com.rapidresq.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentReportServiceTest {

    @Mock
    IncidentRepository incidentRepository;
    @Mock
    IncidentStatusHistoryRepository historyRepository;
    @Mock
    IncidentNoteRepository noteRepository;
    @Mock
    AssignmentRepository assignmentRepository;
    @Mock
    UserRepository userRepository;
    @Mock
    IncidentLifecycleService lifecycle;
    @Mock
    AuditService auditService;
    @Mock
    ApplicationEventPublisher events;

    IncidentReportService reportService;

    final User citizen = user(1L, Role.CITIZEN);
    final User otherCitizen = user(2L, Role.CITIZEN);
    final User operator = user(3L, Role.OPERATOR);

    @BeforeEach
    void setUp() {
        PriorityEngine engine = new PriorityEngine(new PriorityStrategyFactory(
                List.of(new FirePriorityStrategy(), new DefaultPriorityStrategy())));
        IncidentStateMachine machine = IncidentStateMachine.getInstance();
        IncidentAccessPolicy policy = new IncidentAccessPolicy(assignmentRepository, machine);
        Clock clock = Clock.fixed(Instant.parse("2026-03-01T12:00:00Z"), ZoneOffset.UTC);
        reportService = new IncidentReportService(incidentRepository, historyRepository, noteRepository,
                assignmentRepository, userRepository, engine, lifecycle, policy, auditService, events, clock);
        lenient().when(historyRepository.findByIncidentIdOrderByChangedAtAscIdAsc(anyLong())).thenReturn(List.of());
        lenient().when(noteRepository.findByIncidentIdOrderByCreatedAtAscIdAsc(anyLong())).thenReturn(List.of());
        lenient().when(assignmentRepository.findByIncidentIdOrderByAssignedAtDescIdDesc(anyLong())).thenReturn(List.of());
    }

    private Incident stub(Incident incident) {
        when(incidentRepository.findDetailedById(incident.getId())).thenReturn(Optional.of(incident));
        return incident;
    }

    @Test
    void createCalculatesPriorityServerSideAndPublishesEvent() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(citizen));
        when(incidentRepository.save(any(Incident.class))).thenAnswer(inv -> inv.getArgument(0));
        CreateIncidentRequest request = new CreateIncidentRequest(IncidentCategory.FIRE, "House fire",
                "Smoke from the roof of a house", "12 Main Street", null, null, Severity.CRITICAL, Urgency.IMMEDIATE, 3);

        IncidentDetailResponse response = reportService.create(principal(citizen), request);

        assertThat(response.status()).isEqualTo(IncidentStatus.REPORTED);
        assertThat(response.priority()).isEqualTo(PriorityLevel.CRITICAL);
        assertThat(response.priorityScore()).isEqualTo(15 + 35 + 30 + 8 + 5);
        // Citizens do not see the internal priority breakdown or notes.
        assertThat(response.priorityAssessment()).isNull();
        assertThat(response.notes()).isNull();
        verify(lifecycle).recordCreation(any(), eq(citizen), any());
        verify(events).publishEvent(any(IncidentReportedEvent.class));
        verify(auditService).record(any(com.rapidresq.common.security.UserPrincipal.class), eq(AuditAction.INCIDENT_CREATED),
                any(), any(), any());
    }

    @Test
    void rescueTeamsCannotCreateReports() {
        var crew = principal(member(9L, team(1L, TeamAvailability.AVAILABLE)));
        assertThatThrownBy(() -> reportService.create(crew, null)).isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void citizenCannotViewAnotherCitizensIncident() {
        stub(incident(50L, citizen, IncidentStatus.REPORTED));
        assertThatThrownBy(() -> reportService.get(principal(otherCitizen), 50L))
                .isInstanceOf(ForbiddenOperationException.class);
    }
}
