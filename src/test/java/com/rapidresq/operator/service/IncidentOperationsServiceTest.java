package com.rapidresq.operator.service;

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

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.citizen.dto.IncidentDtos.NoteRequest;
import com.rapidresq.citizen.dto.IncidentDtos.StatusChangeRequest;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.citizen.service.IncidentReportService;
import com.rapidresq.citizen.service.priority.DefaultPriorityStrategy;
import com.rapidresq.citizen.service.priority.FirePriorityStrategy;
import com.rapidresq.citizen.service.priority.PriorityEngine;
import com.rapidresq.citizen.service.priority.PriorityStrategyFactory;
import com.rapidresq.common.exception.BadRequestException;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.operator.repository.IncidentNoteRepository;
import com.rapidresq.operator.repository.IncidentStatusHistoryRepository;
import com.rapidresq.rescueteam.repository.AssignmentRepository;

import static com.rapidresq.TestData.incident;
import static com.rapidresq.TestData.principal;
import static com.rapidresq.TestData.user;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentOperationsServiceTest {

    @Mock
    IncidentRepository incidentRepository;
    @Mock
    IncidentStatusHistoryRepository historyRepository;
    @Mock
    IncidentNoteRepository noteRepository;
    @Mock
    AssignmentRepository assignmentRepository;
    @Mock
    DispatchService dispatchService;
    @Mock
    UserRepository userRepository;
    @Mock
    IncidentLifecycleService lifecycle;
    @Mock
    AuditService auditService;
    @Mock
    ApplicationEventPublisher events;

    IncidentReportService reportService;
    IncidentOperationsService operations;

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
        operations = new IncidentOperationsService(incidentRepository, noteRepository, assignmentRepository,
                userRepository, dispatchService, lifecycle, policy, reportService, auditService);
        lenient().when(historyRepository.findByIncidentIdOrderByChangedAtAscIdAsc(anyLong())).thenReturn(List.of());
        lenient().when(noteRepository.findByIncidentIdOrderByCreatedAtAscIdAsc(anyLong())).thenReturn(List.of());
        lenient().when(assignmentRepository.findByIncidentIdOrderByAssignedAtDescIdDesc(anyLong())).thenReturn(List.of());
    }

    private Incident stub(Incident incident) {
        when(incidentRepository.findDetailedById(incident.getId())).thenReturn(Optional.of(incident));
        return incident;
    }

    @Test
    void citizenCannotVerify() {
        stub(incident(50L, citizen, IncidentStatus.REPORTED));
        assertThatThrownBy(() -> operations.changeStatus(principal(citizen), 50L,
                new StatusChangeRequest(IncidentStatus.VERIFIED, null))).isInstanceOf(ForbiddenOperationException.class);
        verify(lifecycle, never()).transition(any(), any(), any(), any());
    }

    @Test
    void citizenCannotCancelOwnReport() {
        stub(incident(50L, citizen, IncidentStatus.REPORTED));
        assertThatThrownBy(() -> operations.changeStatus(principal(citizen), 50L,
                new StatusChangeRequest(IncidentStatus.CANCELLED, "False alarm, all fine")))
                .isInstanceOf(ForbiddenOperationException.class);
        verify(lifecycle, never()).transition(any(), any(), any(), any());
    }

    @Test
    void rejectionRequiresReason() {
        stub(incident(50L, citizen, IncidentStatus.REPORTED));
        assertThatThrownBy(() -> operations.changeStatus(principal(operator), 50L,
                new StatusChangeRequest(IncidentStatus.REJECTED, " "))).isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("REASON_REQUIRED");
    }

    @Test
    void dispatchStatusesCannotBeSetDirectly() {
        stub(incident(50L, citizen, IncidentStatus.VERIFIED));
        assertThatThrownBy(() -> operations.changeStatus(principal(operator), 50L,
                new StatusChangeRequest(IncidentStatus.RESOLVED, null))).isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo("USE_ASSIGNMENT_WORKFLOW");
    }

    @Test
    void operatorCancellationReleasesActiveAssignment() {
        when(userRepository.getReferenceById(3L)).thenReturn(operator);
        Incident incident = stub(incident(50L, citizen, IncidentStatus.ASSIGNED));
        operations.changeStatus(principal(operator), 50L, new StatusChangeRequest(IncidentStatus.CANCELLED, "Caller withdrew"));
        verify(dispatchService).releaseActiveForIncident(eq(incident), any(), any());
    }

    @Test
    void citizensCannotAddNotes() {
        stub(incident(50L, citizen, IncidentStatus.REPORTED));
        assertThatThrownBy(() -> operations.addNote(principal(citizen), 50L, new NoteRequest("hello")))
                .isInstanceOf(ForbiddenOperationException.class);
    }
}
