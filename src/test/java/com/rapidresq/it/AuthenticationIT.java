package com.rapidresq.it;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.rapidresq.admin.entity.Role;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthenticationIT extends AbstractIntegrationTest {

    @Test
    void registrationCreatesCitizenWithHashedPassword() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("fullName", "Asha Citizen", "email", "Asha@Example.com", "password", PASSWORD))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("CITIZEN"))
                .andExpect(jsonPath("$.user.email").value("asha@example.com"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(PASSWORD).doesNotContain("$2a$").doesNotContainIgnoringCase("passwordHash");
        String stored = jdbc.queryForObject("select password_hash from users where email = 'asha@example.com'",
                String.class);
        assertThat(stored).startsWith("$2a$12$").isNotEqualTo(PASSWORD);
    }

    @Test
    void registrationCannotAssignPrivilegedRole() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("fullName", "Mallory", "email", "mallory@example.com", "password", PASSWORD,
                                "role", "ADMIN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        assertThat(userRepository.findByEmail("mallory@example.com")).isEmpty();
    }

    @Test
    void registrationValidatesInput() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("fullName", "X", "email", "not-an-email", "password", "short"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(3));
    }

    @Test
    void duplicateEmailIsRejected() throws Exception {
        registerCitizen("dup@example.com");
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("fullName", "Dup", "email", "DUP@example.com", "password", PASSWORD))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_IN_USE"));
    }

    @Test
    void loginWithValidCredentialsReturnsToken() throws Exception {
        createUser("op@example.com", Role.OPERATOR, null);
        String token = login("op@example.com");
        getAs("/api/v1/auth/me", token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OPERATOR"));
    }

    @Test
    void invalidCredentialsAreRejectedGenericallyAndAudited() throws Exception {
        createUser("op@example.com", Role.OPERATOR, null);
        for (String email : new String[] { "op@example.com", "nobody@example.com" }) {
            mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(toJson(Map.of("email", email, "password", "WrongPass123"))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.message").value("Invalid email or password"));
        }
        Integer failures = jdbc.queryForObject("select count(*) from audit_logs where action = 'LOGIN_FAILED'",
                Integer.class);
        assertThat(failures).isEqualTo(2);
        String details = jdbc.queryForObject("select string_agg(coalesce(details, ''), ',') from audit_logs", String.class);
        assertThat(details).doesNotContain("WrongPass123");
    }

    @Test
    void loginWithMatchingSelectedRoleSucceeds() throws Exception {
        createUser("op@example.com", Role.OPERATOR, null);
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "op@example.com", "password", PASSWORD, "role", "OPERATOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("OPERATOR"));
    }

    @Test
    void loginWithWrongSelectedRoleIsRefusedWithoutToken() throws Exception {
        createUser("citizen@example.com", Role.CITIZEN, null);
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "citizen@example.com", "password", PASSWORD, "role", "ADMIN"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_MISMATCH"))
                .andExpect(jsonPath("$.message").value("This account is registered as Citizen. Select \"Citizen\" to sign in."))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_logs where action = 'LOGIN_FAILED' and details like '%ROLE_MISMATCH%'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void wrongPasswordStillReturnsGenericErrorEvenWithRole() throws Exception {
        createUser("op@example.com", Role.OPERATOR, null);
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "op@example.com", "password", "WrongPass123", "role", "ADMIN"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void deactivatedUserCannotLogIn() throws Exception {
        var user = createUser("gone@example.com", Role.CITIZEN, null);
        user.setActive(false);
        userRepository.save(user);
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("email", "gone@example.com", "password", PASSWORD))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointsRequireToken() throws Exception {
        mvc.perform(get("/api/v1/incidents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void malformedTokenIsRejected() throws Exception {
        getAs("/api/v1/auth/me", "not.a.jwt")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        var user = createUser("late@example.com", Role.CITIZEN, null);
        String expired = Jwts.builder().issuer("rapidresq").subject(String.valueOf(user.getId())).claim("ver", 0)
                .issuedAt(Date.from(Instant.now().minusSeconds(3600)))
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor("test-only-jwt-secret-for-integration-tests-0123456789"
                        .getBytes(StandardCharsets.UTF_8)))
                .compact();
        getAs("/api/v1/auth/me", expired)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    }

    @Test
    void logoutRevokesExistingTokens() throws Exception {
        String token = registerCitizen("bye@example.com");
        perform(post("/api/v1/auth/logout"), token, null).andExpect(status().isNoContent());
        getAs("/api/v1/auth/me", token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    @Test
    void passwordChangeRequiresCurrentPasswordAndRevokesOldToken() throws Exception {
        String token = registerCitizen("pw@example.com");
        perform(put("/api/v1/users/me/password"), token,
                Map.of("currentPassword", "WrongPass999", "newPassword", "NewPassw0rd!"))
                .andExpect(status().isConflict());
        MvcResult changed = perform(put("/api/v1/users/me/password"), token,
                Map.of("currentPassword", PASSWORD, "newPassword", "NewPassw0rd!"))
                .andExpect(status().isOk()).andReturn();
        String newToken = read(changed).get("accessToken").asText();
        getAs("/api/v1/auth/me", token).andExpect(status().isUnauthorized());
        getAs("/api/v1/auth/me", newToken).andExpect(status().isOk());
    }

    @Test
    void securityHeadersArePresent() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().exists("Content-Security-Policy"));
    }

    @Test
    void corsAllowsOnlyConfiguredOrigin() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/v1/auth/login").header("Origin", "http://localhost:8080")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:8080"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/v1/auth/login").header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }
}
