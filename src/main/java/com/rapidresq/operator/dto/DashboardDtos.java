package com.rapidresq.operator.dto;

import java.time.Instant;
import java.util.List;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.citizen.dto.IncidentDtos.IncidentSummaryResponse;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.operator.entity.IncidentStatusHistory;
import com.rapidresq.rescueteam.dto.AssignmentResponse;
import com.rapidresq.rescueteam.dto.TeamDtos.RescueTeamResponse;

/** Aggregates computed from the database for each role-specific dashboard. */
public final class DashboardDtos {

    private DashboardDtos() {
    }

    public record CountItem(String key, long count) {
    }

    public record ActivityItem(Long incidentId, String incidentReference, String incidentTitle,
                               IncidentStatus fromStatus, IncidentStatus toStatus, String actorName, Role actorRole, String reason,
                               Instant at) {

        public static ActivityItem from(IncidentStatusHistory h) {
            return new ActivityItem(h.getIncident().getId(), h.getIncident().getReference(),
                    h.getIncident().getTitle(), h.getFromStatus(), h.getToStatus(), h.getChangedBy().getFullName(),
                    h.getChangedBy().getRole(), h.getReason(), h.getChangedAt());
        }
    }

    public record CitizenDashboard(long totalReports, long activeReports, long resolvedReports, long closedReports,
                                   long unreadNotifications, List<CountItem> byStatus, List<IncidentSummaryResponse> recentReports,
                                   List<ActivityItem> recentActivity) {
    }

    public record OperatorDashboard(long totalIncidents, long unverified, long criticalOrHighOpen,
                                    long awaitingAssignment, long activeResponses, long availableTeams, long activeTeams,
                                    List<CountItem> byCategory, List<CountItem> byStatus, List<CountItem> openByPriority,
                                    List<CountItem> dailyTrend, List<IncidentSummaryResponse> priorityQueue,
                                    List<ActivityItem> recentActivity) {
    }

    public record RescueTeamDashboard(RescueTeamResponse team, AssignmentResponse currentAssignment,
                                      long pendingAcknowledgement, long inProgress, long completed, long released,
                                      List<AssignmentResponse> recentAssignments) {
    }
}
