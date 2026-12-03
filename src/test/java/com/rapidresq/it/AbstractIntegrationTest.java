package com.rapidresq.it;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamType;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    protected static final String PASSWORD = "Passw0rd!23";

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("rapidresq_test");

    static {
        if (DockerClientFactory.instance().isDockerAvailable()) {
            POSTGRES.start();
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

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
    void cleanDatabase() {
        jdbc.execute("TRUNCATE TABLE notifications, audit_logs, incident_notes, incident_status_history, "
                + "assignments, incidents, users, rescue_teams RESTART IDENTITY CASCADE");
    }


    protected User createUser(String email, Role role, RescueTeam team) {
        User user = new User(role.name() + " user", email, passwordEncoder.encode(PASSWORD), null, role);
        user.setTeam(team);
        return userRepository.save(user);
    }

    protected RescueTeam createTeam(String name) {
        return teamRepository.save(new RescueTeam(name, TeamType.GENERAL));
    }

    protected String login(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("email", email, "password", PASSWORD)))).andReturn();
        if (result.getResponse().getStatus() != 200) {
            throw new IllegalStateException("Login failed for " + email + ": " + result.getResponse().getContentAsString());
        }
        return read(result).get("accessToken").asText();
    }

    protected String registerCitizen(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("fullName", "Citizen " + email, "email", email, "password", PASSWORD))))
                .andReturn();
        return read(result).get("accessToken").asText();
    }

    protected long createIncident(String token, String title) throws Exception {
        MvcResult result = perform(post("/api/v1/incidents"), token, Map.of(
                "category", "FIRE", "title", title, "description", "Smoke coming from the building",
                "address", "12 Integration Street", "severity", "HIGH", "urgency", "IMMEDIATE",
                "peopleAffected", 4)).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException(result.getResponse().getContentAsString());
        }
        return read(result).get("id").asLong();
    }

    // ---- HTTP helpers ---------------------------------------------------------------------------

    protected ResultActions perform(MockHttpServletRequestBuilder request, String token, Object body)
            throws Exception {
        request.contentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            request.content(toJson(body));
        }
        return mvc.perform(request);
    }

    protected ResultActions getAs(String url, String token) throws Exception {
        return perform(get(url), token, null);
    }

    protected String toJson(Object value) throws Exception {
        return json.writeValueAsString(value);
    }

    protected JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }
}
