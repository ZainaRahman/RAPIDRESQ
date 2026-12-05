package com.rapidresq.common.security;

import java.io.IOException;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Stops a sign-in attempt before the password is checked when this account has failed too often recently. */
public class LoginRateLimitFilter extends OncePerRequestFilter {

    private final AuthRateLimiter rateLimiter;

    public LoginRateLimitFilter(AuthRateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean signIn = "POST".equals(request.getMethod()) && "/login".equals(request.getServletPath());
        if (signIn && !rateLimiter.isAllowed(SessionLoginHandler.rateLimitKey(request))) {
            response.sendRedirect("/login?error=locked");
            return;
        }
        chain.doFilter(request, response);
    }
}
