package com.rapidresq.operator.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rapidresq.citizen.dto.IncidentDtos.IncidentSummaryResponse;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.PriorityLevel;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.citizen.repository.NotificationRepository;
import com.rapidresq.common.repository.CountProjection;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.operator.dto.DashboardDtos.ActivityItem;
import com.rapidresq.operator.dto.DashboardDtos.CitizenDashboard;
import com.rapidresq.operator.dto.DashboardDtos.CountItem;
import com.rapidresq.operator.dto.DashboardDtos.OperatorDashboard;
import com.rapidresq.operator.dto.DashboardDtos.RescueTeamDashboard;
import com.rapidresq.operator.repository.IncidentStatusHistoryRepository;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.dto.TeamDtos.RescueTeamResponse;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;
import com.rapidresq.rescueteam.service.RescueTeamService;

/**
 * Builds role-specific dashboards from live database aggregates (no mock data).
 * <p>
 * Proxy pattern - <b>Real subject</b> (the lab's {@code RealImage}). Clients reach it only through
 * {@link CachingDashboardProxy}; {@code @Lazy} means it is created the first time the proxy needs it.
 */
@Lazy
@Service
@Transactional(readOnly = true)
public class DashboardService implements DashboardProvider {

    private static final int TREND_DAYS = 14;

    private final IncidentRepository incidentRepository;
    private final IncidentStatusHistoryRepository historyRepository;
    private final AssignmentRepository assignmentRepository;
    private final RescueTeamRepository teamRepository;
    private final RescueTeamService teamService;
    private final NotificationRepository notificationRepository;
    private final Clock clock;

    public DashboardService(IncidentRepository incidentRepository, IncidentStatusHistoryRepository historyRepository,
                            AssignmentRepository assignmentRepository, RescueTeamRepository teamRepository,
                            RescueTeamService teamService, NotificationRepository notificationRepository, Clock clock) {
        this.incidentRepository = incidentRepository;
        this.historyRepository = historyRepository;
        this.assignmentRepository = assignmentRepository;
        this.teamRepository = teamRepository;
        this.teamService = teamService;
        this.notificationRepository = notificationRepository;
        this.clock = clock;
    }

    @Override
    public CitizenDashboard citizen(UserPrincipal principal) {
        Long id = principal.id();
        Map<String, Long> byStatus = toMap(incidentRepository.countGroupedByStatusForReporter(id));
        long total = incidentRepository.countByReporterId(id);
        long active = sum(byStatus, IncidentStatus.OPEN);
        long resolved = byStatus.getOrDefault(IncidentStatus.RESOLVED.name(), 0L);
        return new CitizenDashboard(total, active, resolved, total - active - resolved,
                notificationRepository.countByRecipientIdAndReadFalse(id),
                complete(byStatus, IncidentStatus.values()),
                incidentRepository.findTop5ByReporterIdOrderByCreatedAtDesc(id).stream()
                        .map(IncidentSummaryResponse::from).toList(),
                historyRepository.findRecentForReporter(id, PageRequest.of(0, 8)).stream()
                        .map(ActivityItem::from).toList());
    }

    @Override
    public OperatorDashboard operator() {
        Map<String, Long> byStatus = toMap(incidentRepository.countGroupedByStatus());
        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        return new OperatorDashboard(total,
                byStatus.getOrDefault(IncidentStatus.REPORTED.name(), 0L),
                incidentRepository.countByStatusInAndPriorityIn(IncidentStatus.OPEN,
                        EnumSet.of(PriorityLevel.CRITICAL, PriorityLevel.HIGH)),
                byStatus.getOrDefault(IncidentStatus.VERIFIED.name(), 0L),
                sum(byStatus, IncidentStatus.RESPONDING),
                teamRepository.countByActiveTrueAndAvailability(TeamAvailability.AVAILABLE),
                teamRepository.countByActiveTrue(),
                complete(toMap(incidentRepository.countByCategory()), IncidentCategory.values()),
                complete(byStatus, IncidentStatus.values()),
                complete(toMap(incidentRepository.countByPriorityForStatuses(IncidentStatus.OPEN)),
                        PriorityLevel.values()),
                dailyTrend(),
                incidentRepository.findQueue(EnumSet.of(IncidentStatus.REPORTED, IncidentStatus.VERIFIED),
                        PageRequest.of(0, 8)).stream().map(IncidentSummaryResponse::from).toList(),
                historyRepository.findRecent(PageRequest.of(0, 10)).stream().map(ActivityItem::from).toList());
    }

    @Override
    public RescueTeamDashboard rescueTeam(UserPrincipal principal) {
        Long teamId = principal.teamId();
        if (teamId == null) {
            return new RescueTeamDashboard(null, null, 0, 0, 0, 0, List.of());
        }
        RescueTeamResponse team = teamService.myTeam(principal);
        AssignmentResponse current = assignmentRepository.findActiveByTeamId(teamId, AssignmentStatus.ACTIVE)
                .map(AssignmentResponse::from).orElse(null);
        List<AssignmentResponse> recent = assignmentRepository
                .search(teamId, List.of(AssignmentStatus.values()),
                        PageRequest.of(0, 8, Sort.by(Sort.Direction.DESC, "assignedAt", "id")))
                .map(AssignmentResponse::from).getContent();
        return new RescueTeamDashboard(team, current,
                assignmentRepository.countByTeamIdAndStatus(teamId, AssignmentStatus.PENDING),
                assignmentRepository.countByTeamIdAndStatus(teamId, AssignmentStatus.IN_PROGRESS),
                assignmentRepository.countByTeamIdAndStatus(teamId, AssignmentStatus.COMPLETED),
                assignmentRepository.countByTeamIdAndStatus(teamId, AssignmentStatus.RELEASED), recent);
    }

    /** Incidents created per UTC day for the last {@value #TREND_DAYS} days, including zero days. */
    private List<CountItem> dailyTrend() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDate start = today.minusDays(TREND_DAYS - 1L);
        Map<String, Long> counts = toMap(incidentRepository
                .countPerDaySince(start.atStartOfDay(ZoneOffset.UTC).toInstant()));
        List<CountItem> result = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(today); d = d.plus(1, ChronoUnit.DAYS)) {
            result.add(new CountItem(d.toString(), counts.getOrDefault(d.toString(), 0L)));
        }
        return result;
    }

    private static Map<String, Long> toMap(List<CountProjection> rows) {
        Map<String, Long> map = new LinkedHashMap<>();
        for (CountProjection row : rows) {
            map.put(String.valueOf(row.getBucket()), row.getTotal());
        }
        return map;
    }

    /** Ensures every enum value appears (with zero) so charts have a stable shape. */
    private static List<CountItem> complete(Map<String, Long> counts, Enum<?>[] values) {
        List<CountItem> items = new ArrayList<>();
        for (Enum<?> value : values) {
            items.add(new CountItem(value.name(), counts.getOrDefault(value.name(), 0L)));
        }
        return items;
    }

    private static long sum(Map<String, Long> counts, Iterable<IncidentStatus> statuses) {
        long total = 0;
        for (IncidentStatus status : statuses) {
            total += counts.getOrDefault(status.name(), 0L);
        }
        return total;
    }
}
