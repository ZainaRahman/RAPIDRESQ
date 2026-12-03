package com.rapidresq;

import java.time.Instant;
import java.util.List;

import org.springframework.test.util.ReflectionTestUtils;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.citizen.dto.PriorityAssessment;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.PriorityLevel;
import com.rapidresq.citizen.entity.Severity;
import com.rapidresq.citizen.entity.Urgency;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.entity.TeamType;


public final class TestData {

    private TestData() {
    }

    public static User user(long id, Role role) {
        User user = new User(role.name() + " " + id, role.name().toLowerCase() + id + "@test.local", "hash", null, role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    public static User member(long id, RescueTeam team) {
        User user = user(id, Role.RESCUE_TEAM);
        user.setTeam(team);
        return user;
    }

    public static UserPrincipal principal(User user) {
        return UserPrincipal.from(user);
    }

    public static RescueTeam team(long id, TeamAvailability availability) {
        RescueTeam team = new RescueTeam("Team " + id, TeamType.GENERAL);
        team.setAvailability(availability);
        ReflectionTestUtils.setField(team, "id", id);
        return team;
    }

    public static Incident incident(long id, User reporter, IncidentStatus status) {
        Incident incident = new Incident(IncidentCategory.FIRE, "Test incident", "Test description", "Test address",
                null, null, Severity.HIGH, Urgency.HIGH, 2, reporter);
        incident.applyAssessment(new PriorityAssessment(60, PriorityLevel.HIGH, "test", List.of()));
        ReflectionTestUtils.setField(incident, "id", id);
        ReflectionTestUtils.setField(incident, "status", status);
        return incident;
    }

    public static Assignment assignment(long id, Incident incident, RescueTeam team, User assignedBy) {
        Assignment assignment = new Assignment(incident, team, assignedBy, null, Instant.parse("2026-01-01T00:00:00Z"));
        ReflectionTestUtils.setField(assignment, "id", id);
        return assignment;
    }
}
