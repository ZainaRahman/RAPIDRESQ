package com.rapidresq.common.security;

import java.io.IOException;

import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Component;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.common.service.AuthService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Runs after the sign-in form is posted to /login.
 * The sign-in page also sends the account type the user picked; it must match the account's real role.
 */
@Component
public class SessionLoginHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private final AuthService authService;
    private final AuthRateLimiter rateLimiter;

    public SessionLoginHandler(AuthService authService, AuthRateLimiter rateLimiter) {
        this.authService = authService;
        this.rateLimiter = rateLimiter;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        UserPrincipal user = (UserPrincipal) authentication.getPrincipal();
        Role chosenRole = chosenRole(request);
        rateLimiter.reset(rateLimitKey(request));

        if (chosenRole != null && chosenRole != user.role()) {
            authService.recordRoleMismatch(user.email(), chosenRole);
            new SecurityContextLogoutHandler().logout(request, response, authentication);
            response.sendRedirect("/login?error=role&role=" + chosenRole + "&actual=" + user.role());
            return;
        }
        authService.recordLoginSuccess(user);
        response.sendRedirect("/app/dashboard");
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        rateLimiter.recordAttempt(rateLimitKey(request));
        String reason = exception instanceof DisabledException ? "ACCOUNT_DISABLED" : "BAD_CREDENTIALS";
        authService.recordLoginFailure(request.getParameter("email"), reason);
        Role chosenRole = chosenRole(request);
        response.sendRedirect("/login?error" + (chosenRole == null ? "" : "&role=" + chosenRole));
    }

    static String rateLimitKey(HttpServletRequest request) {
        return "login:" + ClientIp.of(request);
    }

    private static Role chosenRole(HttpServletRequest request) {
        String value = request.getParameter("role");
        for (Role role : Role.values()) {
            if (role.name().equals(value)) {
                return role;
            }
        }
        return null;
    }
}
