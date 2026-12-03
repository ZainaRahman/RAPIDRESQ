package com.rapidresq.integration;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamType;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

/**
 * Base class for the Layer 1 integration tests (same idea as UserManagementL1Test in the University Management
 * System project): the whole application runs - controllers, security, services, repositories - against a real
 * PostgreSQL database (see application-test.yml). Hibernate creates the tables; each test starts with them empty.
 *
 * <p>Test users act like a REST client: every request sends HTTP Basic credentials (email + password).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("Layer1")
abstract class Layer1TestSupport {

    protected static final String PASSWORD = "Passw0rd!23";

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected ObjectMapper json;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected UserRepository userRepository;
    @Autowired
    protected RescueTeamRepository teamRepository;
    @Autowired
    protected PasswordEncoder passwordEncoder;

    @BeforeEach
    void emptyTheDatabase() {
        jdbc.execute("TRUNCATE TABLE notifications, audit_logs, incident_status_history, assignments, incidents, "
                + "users, rescue_teams RESTART IDENTITY CASCADE");
    }

    // ---- test data --------------------------------------------------------------------------------

    /** Saves a user directly in the database and returns the email to act as. */
    protected String createUser(String email, Role role) {
        return createUser(email, role, null);
    }

    protected String createUser(String email, Role role, RescueTeam team) {
        User user = new User(role.name() + " user", email, passwordEncoder.encode(PASSWORD), null, role);
        user.setTeam(team);
        userRepository.save(user);
        return email;
    }

    protected RescueTeam createTeam(String name) {
        return teamRepository.save(new RescueTeam(name, TeamType.GENERAL));
    }

    /** Registers a citizen through the public API and returns the email to act as. */
    protected String registerCitizen(String email) throws Exception {
        mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("fullName", "Citizen " + email, "email", email, "password", PASSWORD))));
        return email;
    }

    protected long createIncident(String asUser, String title) throws Exception {
        MvcResult result = send(post("/api/v1/incidents"), asUser, Map.of(
                "category", "FIRE", "title", title, "description", "Smoke coming from the building",
                "address", "12 Integration Street", "severity", "HIGH", "urgency", "IMMEDIATE",
                "peopleAffected", 4)).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException(result.getResponse().getContentAsString());
        }
        return read(result).get("id").asLong();
    }

    // ---- HTTP helpers -----------------------------------------------------------------------------

    /** Sends a JSON request as the given user (HTTP Basic), or anonymously when {@code asUser} is null. */
    protected ResultActions send(MockHttpServletRequestBuilder request, String asUser, Object body) throws Exception {
        request.contentType(MediaType.APPLICATION_JSON);
        if (asUser != null) {
            request.with(httpBasic(asUser, PASSWORD));
        }
        if (body != null) {
            request.content(toJson(body));
        }
        return mvc.perform(request);
    }

    protected ResultActions getAs(String url, String asUser) throws Exception {
        return send(get(url), asUser, null);
    }

    protected String toJson(Object value) throws Exception {
        return json.writeValueAsString(value);
    }

    protected JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }
}
