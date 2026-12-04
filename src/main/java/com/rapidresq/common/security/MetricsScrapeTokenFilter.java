package com.rapidresq.common.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public final class MetricsScrapeTokenFilter extends OncePerRequestFilter {

    private static final String METRICS_PATH = "/actuator/prometheus";
    private static final String BEARER_PREFIX = "Bearer ";

    private final String expectedToken;
    private final boolean allowUnauthenticated;

    public MetricsScrapeTokenFilter(String expectedToken, boolean allowUnauthenticated) {
        this.expectedToken = expectedToken == null ? "" : expectedToken;
        this.allowUnauthenticated = allowUnauthenticated;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !METRICS_PATH.equals(request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (expectedToken.isBlank() && allowUnauthenticated) {
            chain.doFilter(request, response);
            return;
        }

        if (!hasValidToken(request)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader("WWW-Authenticate", "Bearer");
            return;
        }

        chain.doFilter(request, response);
    }

    private boolean hasValidToken(HttpServletRequest request) {
        if (expectedToken.isBlank()) {
            return false;
        }
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0,
                BEARER_PREFIX.length())) {
            return false;
        }
        byte[] suppliedToken = authorization.substring(BEARER_PREFIX.length()).trim()
                .getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedToken.getBytes(StandardCharsets.UTF_8), suppliedToken);
    }
}
