package com.rapidresq.common.security;

import java.io.IOException;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;


public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String AUTH_ERROR_ATTRIBUTE = "rapidresq.authError";
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository userRepository) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            chain.doFilter(request, response);
            return;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        try {
            JwtService.TokenClaims claims = jwtService.parse(token);
            Optional<User> user = userRepository.findById(claims.userId());
            if (user.isEmpty() || !user.get().isActive() || user.get().getTokenVersion() != claims.tokenVersion()) {
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, AuthError.TOKEN_REVOKED);
            } else {
                UserPrincipal principal = UserPrincipal.from(user.get());
                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                        principal, null, principal.getAuthorities());
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        } catch (ExpiredJwtException ex) {
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, AuthError.TOKEN_EXPIRED);
        } catch (JwtException | IllegalArgumentException ex) {
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, AuthError.TOKEN_INVALID);
        }
        chain.doFilter(request, response);
    }

    public enum AuthError {
        TOKEN_EXPIRED("Your session has expired. Please sign in again."),
        TOKEN_INVALID("The access token is invalid."),
        TOKEN_REVOKED("The access token has been revoked. Please sign in again.");

        private final String message;

        AuthError(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }
    }
}
