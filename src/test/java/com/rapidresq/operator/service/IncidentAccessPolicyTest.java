package com.rapidresq.operator.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.repository.AssignmentRepository;

import static com.rapidresq.TestData.assignment;
import static com.rapidresq.TestData.incident;
import static com.rapidresq.TestData.member;
import static com.rapidresq.TestData.principal;
import static com.rapidresq.TestData.team;
import static com.rapidresq.TestData.user;
import static com.rapidresq.operator.service.IncidentAccessPolicy.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentAccessPolicyTest {

    @Mock
    AssignmentRepository assignmentRepository;

    final User citizen = user(1L, Role.CITIZEN);
    final User operator = user(2L, Role.OPERATOR);

    private IncidentAccessPolicy policy() {
        return new IncidentAccessPolicy(assignmentRepository, IncidentStateMachine.getInstance());
    }

    @Test
    void operatorActionsOnNewReport() {
        Incident incident = incident(10L, citizen, IncidentStatus.REPORTED);
        assertThat(policy().allowedActions(principal(operator), incident, null))
                .containsExactlyInAnyOrder(VERIFY, REJECT, ADD_NOTE, CANCEL)
                .doesNotContain(ASSIGN);
    }

    @Test
    void operatorCanAssignOnlyVerifiedIncident() {
        assertThat(policy().allowedActions(principal(operator), incident(10L, citizen, IncidentStatus.VERIFIED), null))
                .contains(ASSIGN).doesNotContain(VERIFY, REASSIGN);
    }

    @Test
    void ownerHasNoActionsOnOwnReport() {
        assertThat(policy().allowedActions(principal(citizen), incident(10L, citizen, IncidentStatus.REPORTED), null))
                .isEmpty();
        assertThat(policy().allowedActions(principal(citizen), incident(10L, citizen, IncidentStatus.VERIFIED), null))
                .isEmpty();
    }

    @Test
    void teamActionsFollowAssignmentStatus() {
        RescueTeam team = team(5L, TeamAvailability.DISPATCHED);
        Incident incident = incident(10L, citizen, IncidentStatus.ASSIGNED);
        Assignment active = assignment(3L, incident, team, operator);
        var crew = principal(member(30L, team));

        assertThat(policy().allowedActions(crew, incident, active)).containsExactlyInAnyOrder(ADD_NOTE, ACKNOWLEDGE);
        active.acknowledge(java.time.Instant.now());
        assertThat(policy().allowedActions(crew, incident, active)).contains(START);
        active.start(java.time.Instant.now());
        assertThat(policy().allowedActions(crew, incident, active)).contains(RESOLVE);
    }

    @Test
    void otherTeamGetsNoActionsAndCannotView() {
        RescueTeam assigned = team(5L, TeamAvailability.DISPATCHED);
        RescueTeam other = team(6L, TeamAvailability.AVAILABLE);
        Incident incident = incident(10L, citizen, IncidentStatus.ASSIGNED);
        Assignment active = assignment(3L, incident, assigned, operator);
        var outsider = principal(member(40L, other));
        when(assignmentRepository.existsByIncidentIdAndTeamId(10L, 6L)).thenReturn(false);

        assertThat(policy().allowedActions(outsider, incident, active)).isEmpty();
        assertThat(policy().canView(outsider, incident)).isFalse();
    }
}
