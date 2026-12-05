package com.rapidresq.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;

/** Registration, session sign-in through the form, HTTP Basic for REST clients, CSRF and password change. */
class AuthenticationL1Test extends Layer1TestSupport {

    /** Posts the sign-in form exactly like the browser does (with the CSRF token). */
    private MvcResult signIn(String email, String password, String role) throws Exception {
        return mvc.perform(post("/login").with(csrf())
                        .param("email", email).param("password", password).param("role", role))
                .andReturn();
    }

    @Test
    void registrationCreatesCitizenWithBcryptPassword() throws Exception {
        mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("fullName", "Asha Citizen", "email", "Asha@Example.com",
                                "password", PASSWORD))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CITIZEN"))
                .andExpect(jsonPath("$.email").value("asha@example.com"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        User saved = userRepository.findByEmail("asha@example.com").orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2a$");
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPasswordHash())).isTrue();
    }

    @Test
    void registrationCannotChooseRoleOrReuseEmail() throws Exception {
        registerCitizen("dup@example.com");
        send(post("/api/v1/auth/register").with(csrf()), null,
                Map.of("fullName", "Dup", "email", "DUP@example.com", "password", PASSWORD))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_IN_USE"));
        send(post("/api/v1/auth/register").with(csrf()), null,
                Map.of("fullName", "Mallory", "email", "mallory@example.com", "password", PASSWORD, "role", "ADMIN"))
                .andExpect(status().isBadRequest());
        assertThat(userRepository.findByEmail("mallory@example.com")).isEmpty();
    }

    @Test
    void formSignInStartsASessionAndOpensTheDashboard() throws Exception {
        createUser("op@example.com", Role.OPERATOR);

        MvcResult result = signIn("op@example.com", PASSWORD, "OPERATOR");

        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/app/dashboard");
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        mvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OPERATOR"));
    }

    @Test
    void wrongPasswordOrWrongAccountTypeIsRefusedWithoutStoringAuthAuditEvents() throws Exception {
        createUser("citizen@example.com", Role.CITIZEN);

        assertThat(signIn("citizen@example.com", "WrongPass123", "CITIZEN").getResponse().getRedirectedUrl())
                .isEqualTo("/login?error&role=CITIZEN");
        assertThat(signIn("citizen@example.com", PASSWORD, "ADMIN").getResponse().getRedirectedUrl())
                .isEqualTo("/login?error=role&role=ADMIN&actual=CITIZEN");

        Integer authEntries = jdbc.queryForObject("select count(*) from audit_logs where entity_type in ('AUTH', 'USER')",
                Integer.class);
        assertThat(authEntries).isZero();

        Boolean ipColumnExists = jdbc.queryForObject("""
                select exists (
                    select 1 from information_schema.columns
                    where table_name = 'audit_logs' and column_name = 'ip_address'
                )
                """, Boolean.class);
        assertThat(ipColumnExists).isFalse();
    }

    @Test
    void deactivatedUserCannotSignIn() throws Exception {
        createUser("gone@example.com", Role.CITIZEN);
        User user = userRepository.findByEmail("gone@example.com").orElseThrow();
        user.setActive(false);
        userRepository.save(user);

        assertThat(signIn("gone@example.com", PASSWORD, "CITIZEN").getResponse().getRedirectedUrl())
                .startsWith("/login?error");
        getAs("/api/v1/auth/me", "gone@example.com").andExpect(status().isUnauthorized());
    }

    @Test
    void pagesAllowOwnLocationButBlockCameraAndMicrophone() throws Exception {
        // "Use my location" on the report form needs geolocation=(self); camera and microphone stay off.
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=(self)"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().exists("Content-Security-Policy"));
    }

    @Test
    void signedOutVisitorsAreSentToSignInAndApiCallsGet401() throws Exception {
        mvc.perform(get("/app/dashboard").accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://localhost/login"));
        mvc.perform(get("/api/v1/incidents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void httpBasicWorksForRestClientsWithoutCsrfToken() throws Exception {
        createUser("op@example.com", Role.OPERATOR);
        getAs("/api/v1/auth/me", "op@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("op@example.com"));
        // A POST with Basic credentials needs no CSRF token: another website cannot add this header.
        createIncident("op@example.com", "Reported by a REST client");
    }

    @Test
    void browserRequestsWithoutCsrfTokenAreRejected() throws Exception {
        createUser("op@example.com", Role.OPERATOR);
        MockHttpSession session = (MockHttpSession) signIn("op@example.com", PASSWORD, "OPERATOR")
                .getRequest().getSession(false);

        mvc.perform(put("/api/v1/users/me").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("fullName", "New Name"))))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/users/me").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(toJson(Map.of("fullName", "New Name"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("New Name"));
    }

    @Test
    void signOutEndsTheSession() throws Exception {
        createUser("bye@example.com", Role.CITIZEN);
        MockHttpSession session = (MockHttpSession) signIn("bye@example.com", PASSWORD, "CITIZEN")
                .getRequest().getSession(false);

        // A browser sends "Accept: text/html", so Spring answers with a redirect to the sign-in page.
        mvc.perform(post("/logout").session(session).with(csrf()).accept(MediaType.TEXT_HTML))
                .andExpect(redirectedUrl("/login?logout"));
        mvc.perform(get("/api/v1/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void passwordChangeNeedsTheCurrentPassword() throws Exception {
        String citizen = registerCitizen("pw@example.com");
        send(put("/api/v1/users/me/password"), citizen,
                Map.of("currentPassword", "WrongPass999", "newPassword", "NewPassw0rd!"))
                .andExpect(status().isConflict());
        send(put("/api/v1/users/me/password"), citizen,
                Map.of("currentPassword", PASSWORD, "newPassword", "NewPassw0rd!"))
                .andExpect(status().isOk());

        User user = userRepository.findByEmail("pw@example.com").orElseThrow();
        assertThat(passwordEncoder.matches("NewPassw0rd!", user.getPasswordHash())).isTrue();
    }
}
