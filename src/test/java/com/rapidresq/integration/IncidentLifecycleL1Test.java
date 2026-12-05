package com.rapidresq.integration;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end incident lifecycle through the REST API, against PostgreSQL. */
class IncidentLifecycleL1Test extends Layer1TestSupport {

    @Test
    void fullLifecycleFromReportToResolution() throws Exception {
        RescueTeam team = createTeam("Fire Unit IT");
        String operator = createUser("operator@it.local", Role.OPERATOR);
        String crew = createUser("crew@it.local", Role.RESCUE_TEAM, team);
        String citizen = registerCitizen("citizen@it.local");

        // 1. Citizen reports: server computes priority (15 + 25 + 30 + 8 + 5 = 83 -> CRITICAL)
        long id = createIncident(citizen, "Warehouse fire");
        getAs("/api/v1/incidents/" + id, citizen)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPORTED"))
                .andExpect(jsonPath("$.priorityScore").value(83))
                .andExpect(jsonPath("$.priority").value("CRITICAL"))
                .andExpect(jsonPath("$.reference").value(String.format("RR-%06d", id)))
                .andExpect(jsonPath("$.allowedActions.length()").value(0));

        // 2. Operator verifies and dispatches
        send(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VERIFIED"))
                .andExpect(jsonPath("$.priorityAssessment.factors.length()").value(5));
        MvcResult assigned = send(post("/api/v1/assignments"), operator,
                Map.of("incidentId", id, "teamId", team.getId(), "note", "Approach from north gate"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        long assignmentId = read(assigned).get("id").asLong();
        assertThat(teamRepository.findById(team.getId()).orElseThrow().getAvailability())
                .isEqualTo(TeamAvailability.DISPATCHED);

        // 3. Rescue team acknowledges and starts the response
        send(post("/api/v1/assignments/" + assignmentId + "/acknowledge"), crew, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        send(post("/api/v1/assignments/" + assignmentId + "/start"), crew, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.incidentStatus").value("IN_PROGRESS"));

        // 4. Rescue team resolves
        send(post("/api/v1/assignments/" + assignmentId + "/resolve"), crew,
                Map.of("resolutionNotes", "Fire extinguished, building handed over to owner."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));

        MvcResult detail = getAs("/api/v1/incidents/" + id, citizen).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolutionNotes").value("Fire extinguished, building handed over to owner."))
                .andExpect(jsonPath("$.assignments").doesNotExist())
                .andReturn();
        JsonNode history = read(detail).get("statusHistory");
        assertThat(history).extracting(h -> h.get("toStatus").asText())
                .containsExactly("REPORTED", "VERIFIED", "ASSIGNED", "IN_PROGRESS", "RESOLVED");
        assertThat(teamRepository.findById(team.getId()).orElseThrow().getAvailability())
                .isEqualTo(TeamAvailability.AVAILABLE);

        // 5. Notifications were delivered (observer runs after commit) and audit trail persisted
        getAs("/api/v1/notifications?unreadOnly=true", citizen).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5)); // received, verified, assigned, in progress, resolved
        getAs("/api/v1/notifications?unreadOnly=true", operator)
                .andExpect(jsonPath("$.totalElements").value(3)); // new report, acknowledged, resolved
        Integer audits = jdbc.queryForObject(
                "select count(*) from audit_logs where entity_type in ('INCIDENT', 'ASSIGNMENT')", Integer.class);
        assertThat(audits).isGreaterThanOrEqualTo(8);
    }

    @Test
    void reporterCanDeleteOnlyTheirUnverifiedReport() throws Exception {
        String alice = registerCitizen("alice@it.local");
        String bob = registerCitizen("bob@it.local");
        long report = createIncident(alice, "Unverified report");

        send(delete("/api/v1/incidents/" + report), alice, null)
                .andExpect(status().isNoContent());
        getAs("/api/v1/incidents/" + report, alice)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        long anotherReport = createIncident(alice, "Another report");
        send(delete("/api/v1/incidents/" + anotherReport), bob, null)
                .andExpect(status().isForbidden());

        String operator = createUser("operator@it.local", Role.OPERATOR);
        send(post("/api/v1/incidents/" + anotherReport + "/status"), operator, Map.of("status", "VERIFIED"))
                .andExpect(status().isOk());
        send(delete("/api/v1/incidents/" + anotherReport), alice, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_CANNOT_BE_CANCELLED"));
    }

    @Test
    void reassignmentKeepsHistoryAndFreesPreviousTeam() throws Exception {
        RescueTeam first = createTeam("Team One");
        RescueTeam second = createTeam("Team Two");
        String operator = createUser("operator@it.local", Role.OPERATOR);
        long id = createIncident(operator, "Chemical spill");
        send(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"));
        send(post("/api/v1/assignments"), operator, Map.of("incidentId", id, "teamId", first.getId()))
                .andExpect(status().isCreated());

        send(post("/api/v1/assignments"), operator, Map.of("incidentId", id, "teamId", second.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REASSIGN_REASON_REQUIRED"));
        send(post("/api/v1/assignments"), operator,
                Map.of("incidentId", id, "teamId", second.getId(), "reassignReason", "Hazmat specialists required"))
                .andExpect(status().isCreated());

        getAs("/api/v1/incidents/" + id, operator).andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedTeamName").value("Team Two"))
                .andExpect(jsonPath("$.assignments.length()").value(2))
                .andExpect(jsonPath("$.assignments[1].status").value("RELEASED"));
        assertThat(teamRepository.findById(first.getId()).orElseThrow().getAvailability())
                .isEqualTo(TeamAvailability.AVAILABLE);
    }

    @Test
    void unavailableTeamCannotBeAssigned() throws Exception {
        RescueTeam team = createTeam("Busy Team");
        team.setAvailability(TeamAvailability.OFF_DUTY);
        teamRepository.save(team);
        String operator = createUser("operator@it.local", Role.OPERATOR);
        long id = createIncident(operator, "Car crash");
        send(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"));

        send(post("/api/v1/assignments"), operator, Map.of("incidentId", id, "teamId", team.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_UNAVAILABLE"));
    }

    @Test
    void dispatchedTeamCannotTakeSecondIncident() throws Exception {
        RescueTeam team = createTeam("Single Team");
        String operator = createUser("operator@it.local", Role.OPERATOR);
        long a = createIncident(operator, "Incident A");
        long b = createIncident(operator, "Incident B");
        for (long id : new long[] { a, b }) {
            send(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"));
        }
        send(post("/api/v1/assignments"), operator, Map.of("incidentId", a, "teamId", team.getId()))
                .andExpect(status().isCreated());
        send(post("/api/v1/assignments"), operator, Map.of("incidentId", b, "teamId", team.getId()))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidTransitionsAreRejected() throws Exception {
        String operator = createUser("operator@it.local", Role.OPERATOR);
        long id = createIncident(operator, "Gas leak");

        // Cannot assign before verification
        RescueTeam team = createTeam("Gas Team");
        send(post("/api/v1/assignments"), operator, Map.of("incidentId", id, "teamId", team.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INCIDENT_NOT_ASSIGNABLE"));
        // Dispatch statuses cannot be set directly
        send(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "RESOLVED"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("USE_ASSIGNMENT_WORKFLOW"));
        // Terminal states are final
        send(post("/api/v1/incidents/" + id + "/status"), operator,
                Map.of("status", "REJECTED", "reason", "Prank call confirmed"))
                .andExpect(status().isOk());
        send(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    void searchFiltersAndPaginatesInTheDatabase() throws Exception {
        String operator = createUser("operator@it.local", Role.OPERATOR);
        for (int i = 0; i < 5; i++) {
            createIncident(operator, "Fire number " + i);
        }
        long verified = createIncident(operator, "Verified flood report");
        send(post("/api/v1/incidents/" + verified + "/status"), operator, Map.of("status", "VERIFIED"));

        getAs("/api/v1/incidents?size=2&page=1&sort=createdAt,asc", operator).andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.totalPages").value(3));
        getAs("/api/v1/incidents?status=VERIFIED", operator)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Verified flood report"));
        getAs("/api/v1/incidents?q=flood", operator).andExpect(jsonPath("$.totalElements").value(1));
        getAs("/api/v1/incidents?q=RR-" + verified, operator).andExpect(jsonPath("$.totalElements").value(1));
        getAs("/api/v1/incidents?sort=password,asc", operator).andExpect(status().isBadRequest());
    }

    @Test
    void dashboardsReflectDatabaseState() throws Exception {
        createTeam("Dash Team");
        String operator = createUser("operator@it.local", Role.OPERATOR);
        String citizen = registerCitizen("dash@it.local");
        createIncident(citizen, "Dashboard fire");

        getAs("/api/v1/dashboard/operator", operator).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalIncidents").value(1))
                .andExpect(jsonPath("$.unverified").value(1))
                .andExpect(jsonPath("$.availableTeams").value(1))
                .andExpect(jsonPath("$.byCategory").doesNotExist())
                .andExpect(jsonPath("$.byStatus").doesNotExist())
                .andExpect(jsonPath("$.openByPriority").doesNotExist())
                .andExpect(jsonPath("$.dailyTrend").doesNotExist());
        getAs("/api/v1/dashboard/citizen", citizen).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalReports").value(1))
                .andExpect(jsonPath("$.activeReports").value(1))
                .andExpect(jsonPath("$.byStatus").doesNotExist());
    }
}
