package com.rapidresq.common.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.common.config.AppProperties;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-that-is-long-enough-0123456789";

    private static AppProperties props(String secret, Duration expiration) {
        return new AppProperties(new AppProperties.Jwt(secret, expiration, "rapidresq"),
                new AppProperties.Cors(null), new AppProperties.RateLimit(10, Duration.ofMinutes(5)),
                new AppProperties.Seed(false, false));
    }

    private static User user(long id, Role role) {
        User user = new User("Test User", "test@example.com", "hash", null, role);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private final JwtService service = new JwtService(props(SECRET, Duration.ofMinutes(30)), new MockEnvironment());

    @Test
    void issuedTokenRoundTrips() {
        JwtService.IssuedToken token = service.issue(user(42L, Role.OPERATOR));
        JwtService.TokenClaims claims = service.parse(token.token());
        assertThat(claims.userId()).isEqualTo(42L);
        assertThat(claims.tokenVersion()).isZero();
        assertThat(token.expiresAt()).isAfter(new Date().toInstant());
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = service.issue(user(1L, Role.CITIZEN)).token();
        String tampered = token.substring(0, token.length() - 4) + (token.endsWith("AAAA") ? "BBBB" : "AAAA");
        assertThatThrownBy(() -> service.parse(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String foreign = Jwts.builder().subject("1").issuer("rapidresq")
                .signWith(Keys.hmacShaKeyFor("another-secret-another-secret-0123456789".getBytes(StandardCharsets.UTF_8)))
                .compact();
        assertThatThrownBy(() -> service.parse(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void expiredTokenIsRejectedWithSpecificException() {
        JwtService shortLived = new JwtService(props(SECRET, Duration.ofSeconds(-5)), new MockEnvironment());
        String token = shortLived.issue(user(7L, Role.CITIZEN)).token();
        assertThatThrownBy(() -> service.parse(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void roleClaimIsNotTrustedForAuthorization() {
        // The filter reloads the role from the database; the token only identifies the user and version.
        JwtService.TokenClaims claims = service.parse(service.issue(user(5L, Role.ADMIN)).token());
        assertThat(claims).hasNoNullFieldsOrProperties();
        assertThat(JwtService.TokenClaims.class.getRecordComponents()).extracting("name")
                .containsExactly("userId", "tokenVersion");
    }

    @Test
    void missingOrShortSecretFailsFast() {
        assertThatThrownBy(() -> JwtService.validateSecret(null, false)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> JwtService.validateSecret("too-short", false))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32");
    }

    @Test
    void developmentSecretIsRefusedInProduction() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThatThrownBy(() -> new JwtService(props("dev-only-insecure-jwt-secret-change-me-0123456789",
                Duration.ofMinutes(5)), prod)).isInstanceOf(IllegalStateException.class);
    }
}
