package com.rapidresq.rescueteam.dto;

import java.time.Instant;

import com.rapidresq.admin.entity.User;
import com.rapidresq.rescueteam.entity.AssignmentStatus;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.entity.TeamType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class TeamDtos {

    private TeamDtos() {
    }

    public record RescueTeamRequest(
            @NotBlank @Size(min = 3, max = 100) String name,
            @NotNull TeamType type,
            @Size(max = 500) String description,
            @Size(max = 100) String contactName,
            @Pattern(regexp = "^$|^[+0-9 ()-]{6,30}$", message = "Phone number is invalid") String contactPhone,
            @Size(max = 200) String baseLocation,
            Boolean active) {
    }

    public record AvailabilityRequest(@NotNull TeamAvailability availability) {
    }

    public record ActiveAssignmentSummary(Long assignmentId, Long incidentId, String incidentReference,
                                          String incidentTitle, AssignmentStatus status) {
    }

    public record RescueTeamResponse(Long id, String name, TeamType type, String description,
                                     TeamAvailability availability, String contactName, String contactPhone, String baseLocation,
                                     boolean active, long memberCount, ActiveAssignmentSummary activeAssignment, Instant createdAt,
                                     Instant updatedAt) {

        public static RescueTeamResponse from(RescueTeam team, long memberCount, ActiveAssignmentSummary active) {
            return new RescueTeamResponse(team.getId(), team.getName(), team.getType(), team.getDescription(),
                    team.getAvailability(), team.getContactName(), team.getContactPhone(), team.getBaseLocation(),
                    team.isActive(), memberCount, active, team.getCreatedAt(), team.getUpdatedAt());
        }
    }

    public record TeamMemberResponse(Long id, String fullName, String email, String phone) {

        public static TeamMemberResponse from(User user) {
            return new TeamMemberResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhone());
        }
    }
}
