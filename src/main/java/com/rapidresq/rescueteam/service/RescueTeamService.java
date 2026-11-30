package com.rapidresq.rescueteam.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.admin.entity.AuditAction;
import com.rapidresq.admin.entity.AuditEntity;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.admin.service.AuditService;
import com.rapidresq.common.exception.BadRequestException;
import com.rapidresq.common.exception.BusinessRuleException;
import com.rapidresq.common.exception.ForbiddenOperationException;
import com.rapidresq.common.exception.ResourceNotFoundException;
import com.rapidresq.common.repository.CountProjection;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.web.PageResponse;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.dto.TeamDtos.ActiveAssignmentSummary;
import com.rapidresq.rescueteam.dto.TeamDtos.RescueTeamRequest;
import com.rapidresq.rescueteam.dto.TeamDtos.RescueTeamResponse;
import com.rapidresq.rescueteam.dto.TeamDtos.TeamMemberResponse;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.entity.TeamType;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

import static com.rapidresq.admin.service.AuditService.details;

@Service
public class RescueTeamService {

    private final RescueTeamRepository teamRepository;
    private final UserRepository userRepository;
    private final AssignmentRepository assignmentRepository;
    private final AuditService auditService;

    public RescueTeamService(RescueTeamRepository teamRepository, UserRepository userRepository,
                             AssignmentRepository assignmentRepository, AuditService auditService) {
        this.teamRepository = teamRepository;
        this.userRepository = userRepository;
        this.assignmentRepository = assignmentRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<RescueTeamResponse> list(TeamAvailability availability, TeamType type, Boolean active) {
        List<RescueTeam> teams = teamRepository.search(availability, type, active);
        Map<Long, Long> members = memberCounts();
        Map<Long, ActiveAssignmentSummary> activeByTeam = activeAssignments();
        return teams.stream()
                .map(t -> RescueTeamResponse.from(t, members.getOrDefault(t.getId(), 0L), activeByTeam.get(t.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public RescueTeamResponse get(UserPrincipal principal, Long id) {
        assertCanView(principal, id);
        return toResponse(load(id));
    }

    @Transactional(readOnly = true)
    public RescueTeamResponse myTeam(UserPrincipal principal) {
        if (principal.teamId() == null) {
            throw new ResourceNotFoundException("Rescue team for user", principal.id());
        }
        return toResponse(load(principal.teamId()));
    }

    @Transactional
    public RescueTeamResponse create(UserPrincipal admin, RescueTeamRequest request) {
        String name = request.name().trim();
        if (teamRepository.existsByNameIgnoreCase(name)) {
            throw new BusinessRuleException("TEAM_NAME_IN_USE", "A team with this name already exists");
        }
        RescueTeam team = new RescueTeam(name, request.type());
        apply(team, request);
        teamRepository.save(team);
        auditService.record(admin, AuditAction.TEAM_CREATED, AuditEntity.RESCUE_TEAM, team.getId(),
                details("name", name, "type", request.type()));
        return toResponse(team);
    }

    @Transactional
    public RescueTeamResponse update(UserPrincipal admin, Long id, RescueTeamRequest request) {
        RescueTeam team = load(id);
        String name = request.name().trim();
        if (teamRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new BusinessRuleException("TEAM_NAME_IN_USE", "A team with this name already exists");
        }
        if (Boolean.FALSE.equals(request.active()) && team.getAvailability() == TeamAvailability.DISPATCHED) {
            throw new BusinessRuleException("TEAM_DISPATCHED", "A dispatched team cannot be deactivated");
        }
        team.setName(name);
        team.setType(request.type());
        apply(team, request);
        auditService.record(admin, AuditAction.TEAM_UPDATED, AuditEntity.RESCUE_TEAM, id,
                details("name", name, "type", request.type(), "active", team.isActive()));
        return toResponse(team);
    }

    @Transactional
    public void deactivate(UserPrincipal admin, Long id) {
        RescueTeam team = teamRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rescue team", id));
        if (team.getAvailability() == TeamAvailability.DISPATCHED
                || assignmentRepository.existsByTeamIdAndStatusIn(id, AssignmentStatus.ACTIVE)) {
            throw new BusinessRuleException("TEAM_DISPATCHED",
                    "A team with an active assignment cannot be deactivated");
        }
        if (team.isActive()) {
            team.setActive(false);
            team.setAvailability(TeamAvailability.OFF_DUTY);
            auditService.record(admin, AuditAction.TEAM_DEACTIVATED, AuditEntity.RESCUE_TEAM, id, null);
        }
    }

    /**
     * Admins may change any team; rescue-team members only their own. DISPATCHED is controlled by the
     * assignment workflow and a dispatched team cannot go off duty until its assignment ends.
     */
    @Transactional
    public RescueTeamResponse changeAvailability(UserPrincipal principal, Long id, TeamAvailability target) {
        if (principal.role() != Role.ADMIN && !(principal.role() == Role.RESCUE_TEAM && id.equals(principal.teamId()))) {
            throw new ForbiddenOperationException("You can only change the availability of your own team");
        }
        if (target == TeamAvailability.DISPATCHED) {
            throw new BadRequestException("AVAILABILITY_MANAGED_BY_DISPATCH",
                    "DISPATCHED is set automatically when a team is assigned");
        }
        RescueTeam team = teamRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rescue team", id));
        if (team.getAvailability() == TeamAvailability.DISPATCHED
                || assignmentRepository.existsByTeamIdAndStatusIn(id, AssignmentStatus.ACTIVE)) {
            throw new BusinessRuleException("TEAM_DISPATCHED",
                    "The team has an active assignment; complete or release it first");
        }
        TeamAvailability previous = team.getAvailability();
        if (previous != target) {
            team.setAvailability(target);
            auditService.record(principal, AuditAction.TEAM_AVAILABILITY_CHANGED, AuditEntity.RESCUE_TEAM, id,
                    details("from", previous, "to", target));
        }
        return toResponse(team);
    }

    @Transactional(readOnly = true)
    public List<TeamMemberResponse> members(UserPrincipal principal, Long id) {
        assertCanView(principal, id);
        load(id);
        return userRepository.findByTeamIdAndActiveTrue(id).stream().map(TeamMemberResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<AssignmentResponse> assignmentHistory(UserPrincipal principal, Long id, Pageable pageable) {
        assertCanView(principal, id);
        load(id);
        return PageResponse.of(assignmentRepository.search(id, List.of(AssignmentStatus.values()), pageable),
                AssignmentResponse::from);
    }

    private void assertCanView(UserPrincipal principal, Long teamId) {
        if (principal.isStaff()) {
            return;
        }
        if (principal.role() == Role.RESCUE_TEAM && teamId.equals(principal.teamId())) {
            return;
        }
        throw new ForbiddenOperationException("You do not have access to this team");
    }

    private void apply(RescueTeam team, RescueTeamRequest request) {
        team.setDescription(blankToNull(request.description()));
        team.setContactName(blankToNull(request.contactName()));
        team.setContactPhone(blankToNull(request.contactPhone()));
        team.setBaseLocation(blankToNull(request.baseLocation()));
        if (request.active() != null) {
            team.setActive(request.active());
        }
    }

    private RescueTeamResponse toResponse(RescueTeam team) {
        ActiveAssignmentSummary active = assignmentRepository
                .findActiveByTeamId(team.getId(), AssignmentStatus.ACTIVE)
                .map(RescueTeamService::summary)
                .orElse(null);
        long members = userRepository.findByTeamIdAndActiveTrue(team.getId()).size();
        return RescueTeamResponse.from(team, members, active);
    }

    private Map<Long, Long> memberCounts() {
        Map<Long, Long> counts = new HashMap<>();
        for (CountProjection row : userRepository.countActiveMembersByTeam()) {
            counts.put(((Number) row.getBucket()).longValue(), row.getTotal());
        }
        return counts;
    }

    private Map<Long, ActiveAssignmentSummary> activeAssignments() {
        return assignmentRepository.findAllActive(AssignmentStatus.ACTIVE).stream()
                .collect(Collectors.toMap(a -> a.getTeam().getId(), RescueTeamService::summary, (a, b) -> a));
    }

    private static ActiveAssignmentSummary summary(Assignment a) {
        return new ActiveAssignmentSummary(a.getId(), a.getIncident().getId(), a.getIncident().getReference(),
                a.getIncident().getTitle(), a.getStatus());
    }

    private RescueTeam load(Long id) {
        return teamRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Rescue team", id));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
