package com.rapidresq.common.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import com.rapidresq.admin.entity.User;
import com.rapidresq.common.config.AppProperties;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;


@Service
public class JwtService {

    static final int MIN_SECRET_BYTES = 32;
    static final String DEV_SECRET_MARKER = "dev-only";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TOKEN_VERSION = "ver";

    private final SecretKey key;
    private final Duration expiration;
    private final String issuer;

    public JwtService(AppProperties properties, Environment environment) {
        String secret = properties.jwt().secret();
        validateSecret(secret, Arrays.asList(environment.getActiveProfiles()).contains("prod"));
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expiration = properties.jwt().expiration();
        this.issuer = properties.jwt().issuer() == null ? "rapidresq" : properties.jwt().issuer();
    }

    static void validateSecret(String secret, boolean production) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET must be configured");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes long");
        }
        if (production && secret.contains(DEV_SECRET_MARKER)) {
            throw new IllegalStateException("The development JWT secret must not be used in production");
        }
    }

    public IssuedToken issue(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(expiration);
        String token = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .subject(String.valueOf(user.getId()))
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        return new IssuedToken(token, expiresAt);
    }


    public TokenClaims parse(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        try {
            Long userId = Long.valueOf(claims.getSubject());
            Integer version = claims.get(CLAIM_TOKEN_VERSION, Integer.class);
            return new TokenClaims(userId, version == null ? -1 : version);
        } catch (RuntimeException ex) {
            throw new JwtException("Malformed token claims", ex);
        }
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }

    public record TokenClaims(Long userId, int tokenVersion) {
    }
}
