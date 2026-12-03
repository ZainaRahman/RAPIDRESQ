package com.rapidresq.it;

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

/** End-to-end incident lifecycle through the REST API against PostgreSQL. */
class IncidentLifecycleIT extends AbstractIntegrationTest {

    @Test
    void fullLifecycleFromReportToResolution() throws Exception {
        RescueTeam team = createTeam("Fire Unit IT");
        createUser("operator@it.local", Role.OPERATOR, null);
        createUser("crew@it.local", Role.RESCUE_TEAM, team);
        String citizen = registerCitizen("citizen@it.local");
        String operator = login("operator@it.local");
        String crew = login("crew@it.local");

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
        perform(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VERIFIED"))
                .andExpect(jsonPath("$.priorityAssessment.factors.length()").value(5));
        MvcResult assigned = perform(post("/api/v1/assignments"), operator,
                Map.of("incidentId", id, "teamId", team.getId(), "note", "Approach from north gate"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        long assignmentId = read(assigned).get("id").asLong();
        assertThat(teamRepository.findById(team.getId()).orElseThrow().getAvailability())
                .isEqualTo(TeamAvailability.DISPATCHED);

        // 3. Rescue team acknowledges, starts and adds a progress update
        perform(post("/api/v1/assignments/" + assignmentId + "/acknowledge"), crew, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        perform(post("/api/v1/assignments/" + assignmentId + "/start"), crew, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.incidentStatus").value("IN_PROGRESS"));
        perform(post("/api/v1/incidents/" + id + "/notes"), crew, Map.of("content", "Two hose lines deployed"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.type").value("PROGRESS_UPDATE"));

        // 4. Rescue team resolves
        perform(post("/api/v1/assignments/" + assignmentId + "/resolve"), crew,
                Map.of("resolutionNotes", "Fire extinguished, building handed over to owner."))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));

        MvcResult detail = getAs("/api/v1/incidents/" + id, citizen).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolutionNotes").value("Fire extinguished, building handed over to owner."))
                .andExpect(jsonPath("$.notes").doesNotExist())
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

        mvc.perform(delete("/api/v1/incidents/" + report).header("Authorization", "Bearer " + alice))
                .andExpect(status().isNoContent());
        getAs("/api/v1/incidents/" + report, alice)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        long anotherReport = createIncident(alice, "Another report");
        mvc.perform(delete("/api/v1/incidents/" + anotherReport).header("Authorization", "Bearer " + bob))
                .andExpect(status().isForbidden());

        createUser("operator@it.local", Role.OPERATOR, null);
        String operator = login("operator@it.local");
        perform(post("/api/v1/incidents/" + anotherReport + "/status"), operator, Map.of("status", "VERIFIED"))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/v1/incidents/" + anotherReport).header("Authorization", "Bearer " + alice))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_CANNOT_BE_CANCELLED"));
    }

    @Test
    void reassignmentKeepsHistoryAndFreesPreviousTeam() throws Exception {
        RescueTeam first = createTeam("Team One");
        RescueTeam second = createTeam("Team Two");
        createUser("operator@it.local", Role.OPERATOR, null);
        String operator = login("operator@it.local");
        long id = createIncident(operator, "Chemical spill");
        perform(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"));
        perform(post("/api/v1/assignments"), operator, Map.of("incidentId", id, "teamId", first.getId()))
                .andExpect(status().isCreated());

        perform(post("/api/v1/assignments"), operator, Map.of("incidentId", id, "teamId", second.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REASSIGN_REASON_REQUIRED"));
        perform(post("/api/v1/assignments"), operator,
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
        createUser("operator@it.local", Role.OPERATOR, null);
        String operator = login("operator@it.local");
        long id = createIncident(operator, "Car crash");
        perform(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"));

        perform(post("/api/v1/assignments"), operator, Map.of("incidentId", id, "teamId", team.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TEAM_UNAVAILABLE"));
    }

    @Test
    void dispatchedTeamCannotTakeSecondIncident() throws Exception {
        RescueTeam team = createTeam("Single Team");
        createUser("operator@it.local", Role.OPERATOR, null);
        String operator = login("operator@it.local");
        long a = createIncident(operator, "Incident A");
        long b = createIncident(operator, "Incident B");
        for (long id : new long[] { a, b }) {
            perform(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"));
        }
        perform(post("/api/v1/assignments"), operator, Map.of("incidentId", a, "teamId", team.getId()))
                .andExpect(status().isCreated());
        perform(post("/api/v1/assignments"), operator, Map.of("incidentId", b, "teamId", team.getId()))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidTransitionsAreRejected() throws Exception {
        createUser("operator@it.local", Role.OPERATOR, null);
        String operator = login("operator@it.local");
        long id = createIncident(operator, "Gas leak");

        // Cannot assign before verification
        RescueTeam team = createTeam("Gas Team");
        perform(post("/api/v1/assignments"), operator, Map.of("incidentId", id, "teamId", team.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INCIDENT_NOT_ASSIGNABLE"));
        // Dispatch statuses cannot be set directly
        perform(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "RESOLVED"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("USE_ASSIGNMENT_WORKFLOW"));
        // Terminal states are final
        perform(post("/api/v1/incidents/" + id + "/status"), operator,
                Map.of("status", "REJECTED", "reason", "Prank call confirmed"))
                .andExpect(status().isOk());
        perform(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    @Test
    void searchFiltersAndPaginatesInTheDatabase() throws Exception {
        createUser("operator@it.local", Role.OPERATOR, null);
        String operator = login("operator@it.local");
        for (int i = 0; i < 5; i++) {
            createIncident(operator, "Fire number " + i);
        }
        long verified = createIncident(operator, "Verified flood report");
        perform(post("/api/v1/incidents/" + verified + "/status"), operator, Map.of("status", "VERIFIED"));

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
    void historyTablesAreAppendOnly() throws Exception {
        createUser("operator@it.local", Role.OPERATOR, null);
        login("operator@it.local");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("delete from audit_logs"))
                .hasMessageContaining("append-only");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("update audit_logs set action = 'LOGOUT'"))
                .hasMessageContaining("append-only");
    }

    @Test
    void dashboardsReflectDatabaseState() throws Exception {
        createTeam("Dash Team");
        createUser("operator@it.local", Role.OPERATOR, null);
        String operator = login("operator@it.local");
        String citizen = registerCitizen("dash@it.local");
        createIncident(citizen, "Dashboard fire");

        getAs("/api/v1/dashboard/operator", operator).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalIncidents").value(1))
                .andExpect(jsonPath("$.unverified").value(1))
                .andExpect(jsonPath("$.availableTeams").value(1))
                .andExpect(jsonPath("$.dailyTrend.length()").value(14));
        getAs("/api/v1/dashboard/citizen", citizen).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalReports").value(1))
                .andExpect(jsonPath("$.activeReports").value(1));
    }
}
