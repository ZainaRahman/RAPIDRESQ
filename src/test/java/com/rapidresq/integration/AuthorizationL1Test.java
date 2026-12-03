package com.rapidresq.integration;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.rescueteam.entity.RescueTeam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


/** Role-based access control and data isolation between users, checked through the REST API. */
class AuthorizationL1Test extends Layer1TestSupport {

    @Test
    void citizenCannotAccessAnotherCitizensIncident() throws Exception {
        String alice = registerCitizen("alice@it.local");
        String bob = registerCitizen("bob@it.local");
        long aliceIncident = createIncident(alice, "Alice's kitchen fire");

        getAs("/api/v1/incidents/" + aliceIncident, bob).andExpect(status().isForbidden());
        getAs("/api/v1/incidents", bob).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        getAs("/api/v1/incidents", alice).andExpect(jsonPath("$.totalElements").value(1));
        send(post("/api/v1/incidents/" + aliceIncident + "/status"), bob,
                Map.of("status", "CANCELLED", "reason", "Not my incident"))
                .andExpect(status().isForbidden());
    }

    @Test
    void citizenCannotPerformOperatorActions() throws Exception {
        RescueTeam team = createTeam("Team X");
        String citizen = registerCitizen("eve@it.local");
        long id = createIncident(citizen, "Self-reported fire");

        send(post("/api/v1/incidents/" + id + "/status"), citizen, Map.of("status", "VERIFIED"))
                .andExpect(status().isForbidden());
        send(post("/api/v1/incidents/" + id + "/status"), citizen,
                Map.of("status", "CANCELLED", "reason", "False alarm, all fine"))
                .andExpect(status().isForbidden());
        send(post("/api/v1/assignments"), citizen, Map.of("incidentId", id, "teamId", team.getId()))
                .andExpect(status().isForbidden());
        getAs("/api/v1/rescue-teams", citizen).andExpect(status().isForbidden());
        getAs("/api/v1/dashboard/operator", citizen).andExpect(status().isForbidden());
    }

    @Test
    void citizenCannotEscalateOwnPrivileges() throws Exception {
        String citizen = registerCitizen("climber@it.local");
        long myId = userRepository.findByEmail("climber@it.local").orElseThrow().getId();

        getAs("/api/v1/users", citizen).andExpect(status().isForbidden());
        send(put("/api/v1/users/" + myId), citizen, Map.of("fullName", "Climber", "role", "ADMIN"))
                .andExpect(status().isForbidden());
        send(put("/api/v1/users/me"), citizen, Map.of("fullName", "Climber", "role", "ADMIN"))
                .andExpect(status().isBadRequest()); // unknown field "role" rejected
        getAs("/api/v1/audit-logs", citizen).andExpect(status().isForbidden());
        getAs("/api/v1/auth/me", citizen).andExpect(jsonPath("$.role").value("CITIZEN"));
    }

    @Test
    void operatorCannotUseAdminEndpoints() throws Exception {
        String operator = createUser("operator@it.local", Role.OPERATOR);
        getAs("/api/v1/users", operator).andExpect(status().isForbidden());
        getAs("/api/v1/audit-logs", operator).andExpect(status().isForbidden());
        send(post("/api/v1/rescue-teams"), operator, Map.of("name", "Rogue Team", "type", "GENERAL"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rescueTeamsAreIsolatedFromEachOther() throws Exception {
        RescueTeam alpha = createTeam("Alpha");
        RescueTeam bravo = createTeam("Bravo");
        String operator = createUser("operator@it.local", Role.OPERATOR);
        String alphaCrew = createUser("alpha@it.local", Role.RESCUE_TEAM, alpha);
        String bravoCrew = createUser("bravo@it.local", Role.RESCUE_TEAM, bravo);

        long id = createIncident(operator, "Building collapse");
        send(post("/api/v1/incidents/" + id + "/status"), operator, Map.of("status", "VERIFIED"));
        MvcResult created = send(post("/api/v1/assignments"), operator,
                Map.of("incidentId", id, "teamId", alpha.getId())).andReturn();
        long assignmentId = read(created).get("id").asLong();

        send(post("/api/v1/assignments/" + assignmentId + "/acknowledge"), bravoCrew, null)
                .andExpect(status().isForbidden());
        getAs("/api/v1/assignments/" + assignmentId, bravoCrew).andExpect(status().isForbidden());
        getAs("/api/v1/incidents/" + id, bravoCrew).andExpect(status().isForbidden());
        getAs("/api/v1/assignments?teamId=" + alpha.getId(), bravoCrew).andExpect(status().isForbidden());
        getAs("/api/v1/assignments", bravoCrew).andExpect(jsonPath("$.totalElements").value(0));
        send(patch("/api/v1/rescue-teams/" + alpha.getId() + "/availability"), bravoCrew,
                Map.of("availability", "OFF_DUTY")).andExpect(status().isForbidden());

        getAs("/api/v1/incidents/" + id, alphaCrew).andExpect(status().isOk());
        getAs("/api/v1/assignments", alphaCrew).andExpect(jsonPath("$.totalElements").value(1));
        send(post("/api/v1/assignments/" + assignmentId + "/acknowledge"), alphaCrew, null)
                .andExpect(status().isOk());
    }

    @Test
    void notificationsAreScopedToRecipient() throws Exception {
        String alice = registerCitizen("alice@it.local");
        String bob = registerCitizen("bob@it.local");
        createIncident(alice, "Alice's report");
        Long aliceNotification = jdbc.queryForObject(
                "select n.id from notifications n join users u on u.id = n.recipient_id where u.email = 'alice@it.local'",
                Long.class);
        send(patch("/api/v1/notifications/" + aliceNotification + "/read"), bob, null)
                .andExpect(status().isNotFound());
        send(patch("/api/v1/notifications/" + aliceNotification + "/read"), alice, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true));
    }

    @Test
    void adminCanCreatePrivilegedAccountsAndChangeRoles() throws Exception {
        RescueTeam team = createTeam("Admin Team");
        String admin = createUser("admin@it.local", Role.ADMIN);

        send(post("/api/v1/users"), admin, Map.of("fullName", "New Crew", "email", "crew@it.local",
                "password", PASSWORD, "role", "RESCUE_TEAM"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TEAM_REQUIRED"));
        MvcResult created = send(post("/api/v1/users"), admin, Map.of("fullName", "New Crew",
                "email", "crew@it.local", "password", PASSWORD, "role", "RESCUE_TEAM", "teamId", team.getId()))
                .andExpect(status().isCreated()).andReturn();
        long crewId = read(created).get("id").asLong();

        send(put("/api/v1/users/" + crewId), admin, Map.of("fullName", "New Operator", "role", "OPERATOR"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("OPERATOR"));
        getAs("/api/v1/auth/me", "crew@it.local").andExpect(jsonPath("$.role").value("OPERATOR"));

        long adminId = userRepository.findByEmail("admin@it.local").orElseThrow().getId();
        send(patch("/api/v1/users/" + adminId + "/status"), admin, Map.of("active", false))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SELF_DEACTIVATION"));
        getAs("/api/v1/audit-logs?action=USER_ROLE_CHANGED", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void adminCanLogicallyDeleteUsersAndTeams() throws Exception {
        String admin = createUser("admin@it.local", Role.ADMIN);
        createUser("disabled@it.local", Role.CITIZEN);
        RescueTeam team = createTeam("Retired Team");
        long userId = userRepository.findByEmail("disabled@it.local").orElseThrow().getId();

        send(delete("/api/v1/users/" + userId), admin, null)
                .andExpect(status().isNoContent());
        send(delete("/api/v1/rescue-teams/" + team.getId()), admin, null)
                .andExpect(status().isNoContent());

        assertThat(userRepository.findById(userId).orElseThrow().isActive()).isFalse();
        assertThat(teamRepository.findById(team.getId()).orElseThrow().isActive()).isFalse();
    }
}
