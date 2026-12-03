package com.rapidresq.rescueteam.service;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.common.exception.BadRequestException;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.entity.TeamType;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RescueTeamServiceTest {

    @Mock
    RescueTeamRepository teamRepository;
    @Mock
    UserRepository userRepository;
    @Mock
    AssignmentRepository assignmentRepository;
    @Mock
    AuditService auditService;

    RescueTeamService service;

    @BeforeEach
    void setUp() {
        service = new RescueTeamService(teamRepository, userRepository, assignmentRepository, auditService);
        lenient().when(assignmentRepository.findActiveByTeamId(anyLong(), any())).thenReturn(Optional.empty());
        lenient().when(userRepository.findByTeamIdAndActiveTrue(anyLong())).thenReturn(List.of());
    }

    @Test
    void memberCanTakeOwnTeamOffDuty() {
        RescueTeam mine = team(5L, TeamAvailability.AVAILABLE);
        when(teamRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(mine));
        service.changeAvailability(principal(member(1L, mine)), 5L, TeamAvailability.OFF_DUTY);
        assertThat(mine.getAvailability()).isEqualTo(TeamAvailability.OFF_DUTY);
    }

    @Test
    void memberCannotChangeAnotherTeam() {
        RescueTeam mine = team(5L, TeamAvailability.AVAILABLE);
        assertThatThrownBy(() -> service.changeAvailability(principal(member(1L, mine)), 6L, TeamAvailability.OFF_DUTY))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void operatorsCannotChangeAvailability() {
        assertThatThrownBy(() -> service.changeAvailability(principal(user(1L, Role.OPERATOR)), 5L,
                TeamAvailability.AVAILABLE)).isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void dispatchedCannotBeSetManually() {
        assertThatThrownBy(() -> service.changeAvailability(principal(user(1L, Role.ADMIN)), 5L,
                TeamAvailability.DISPATCHED)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void dispatchedTeamCannotGoOffDuty() {
        RescueTeam busy = team(5L, TeamAvailability.DISPATCHED);
        when(teamRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(busy));
        assertThatThrownBy(() -> service.changeAvailability(principal(user(1L, Role.ADMIN)), 5L,
                TeamAvailability.OFF_DUTY)).isInstanceOf(BusinessRuleException.class);
        assertThat(busy.getAvailability()).isEqualTo(TeamAvailability.DISPATCHED);
    }

    @Test
    void citizenCannotViewTeam() {
        assertThatThrownBy(() -> service.get(principal(user(1L, Role.CITIZEN)), 5L))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void duplicateTeamNameIsRejected() {
        when(teamRepository.existsByNameIgnoreCase(eq("Alpha"))).thenReturn(true);
        assertThatThrownBy(() -> service.create(principal(user(1L, Role.ADMIN)),
                new com.rapidresq.rescueteam.dto.TeamDtos.RescueTeamRequest("Alpha", TeamType.GENERAL, null, null, null,
                        null, null))).isInstanceOf(BusinessRuleException.class);
    }
}
