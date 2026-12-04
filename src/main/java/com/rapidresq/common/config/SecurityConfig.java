package com.rapidresq.common.config;

import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.common.security.AuthRateLimiter;
import com.rapidresq.common.security.LoginRateLimitFilter;
import com.rapidresq.common.security.MetricsScrapeTokenFilter;
import com.rapidresq.common.security.RestAccessDeniedHandler;
import com.rapidresq.common.security.RestAuthenticationEntryPoint;
import com.rapidresq.common.security.SessionLoginHandler;
import com.rapidresq.common.security.UserPrincipal;
import com.rapidresq.common.service.AuthService;

/**
 * Session-based security, as in the University Management System project:
 * <ul>
 *   <li>Browsers sign in with the form on /login; Spring keeps the user in the HTTP session.</li>
 *   <li>REST clients (curl, Postman) send HTTP Basic credentials with each request instead.</li>
 *   <li>Passwords are hashed with BCrypt.</li>
 *   <li>Pages need a signed-in user (otherwise redirect to /login); the API answers 401/403 as JSON.</li>
 *   <li>CSRF protection stays on for browser requests.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    /** Every request under /api/ is a REST call: answer with JSON instead of redirecting to the sign-in page. */
    private static final RequestMatcher API_REQUEST = request -> request.getServletPath().startsWith("/api/");

    /**
     * Requests that carry their own credentials (HTTP Basic) cannot be forged by another website,
     * so they do not need a CSRF token. Browser requests rely on the session cookie and still do.
     */
    private static final RequestMatcher HAS_AUTHORIZATION_HEADER = request -> request.getHeader("Authorization") != null;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(UserRepository userRepository) {
        return email -> userRepository.findByEmail(User.normalizeEmail(email))
                .map(UserPrincipal::from)
                .orElseThrow(() -> new UsernameNotFoundException("No account for " + email));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, SessionLoginHandler loginHandler,
                                                   AuthRateLimiter rateLimiter, AuthService authService,
                                                   RestAuthenticationEntryPoint restEntryPoint,
                                                   RestAccessDeniedHandler restAccessDenied,
                                                   Environment environment,
                                                   @Value("${app.monitoring.scrape-token:}") String scrapeToken)
            throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/", "/login", "/register", "/css/**", "/js/**",
                                "/favicon.ico", "/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/monitoring/heartbeat").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/actuator/prometheus").permitAll()
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .permitAll()
                        .requestMatchers("/api/v1/audit-logs/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/users/me", "/api/v1/users/me/**").authenticated()
                        .requestMatchers("/api/v1/users/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/dashboard/operator").hasAnyRole("OPERATOR", "ADMIN")
                        .requestMatchers("/api/v1/dashboard/rescue-team").hasRole("RESCUE_TEAM")
                        .requestMatchers("/api/v1/dashboard/citizen").hasRole("CITIZEN")
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .usernameParameter("email")
                        .successHandler(loginHandler)
                        .failureHandler(loginHandler)
                        .permitAll())
                .httpBasic(basic -> basic.authenticationEntryPoint(restEntryPoint))
                .logout(logout -> logout
                        .addLogoutHandler((request, response, authentication) -> {
                            if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal user) {
                                authService.recordLogout(user);
                            }
                        })
                        .logoutSuccessUrl("/login?logout"))
                .csrf(csrf -> csrf.ignoringRequestMatchers(HAS_AUTHORIZATION_HEADER))
                .exceptionHandling(errors -> errors
                        .defaultAuthenticationEntryPointFor(restEntryPoint, API_REQUEST)
                        .defaultAccessDeniedHandlerFor(restAccessDenied, API_REQUEST))
                .addFilterBefore(new LoginRateLimitFilter(rateLimiter), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new MetricsScrapeTokenFilter(scrapeToken,
                                environment.acceptsProfiles(Profiles.of("dev"))
                                        && !environment.acceptsProfiles(Profiles.of("prod"))),
                        UsernamePasswordAuthenticationFilter.class)
                .cors(Customizer.withDefaults())
                .headers(headers -> headers
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "
                                        + "script-src 'self'; object-src 'none'; frame-ancestors 'none'"))
                        // Location is allowed for our own pages only ("Use my location" on the report form);
                        // camera and microphone stay blocked.
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy",
                                "camera=(), microphone=(), geolocation=(self)")));
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = properties.cors().allowedOrigins() == null ? List.of()
                : properties.cors().allowedOrigins();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept", "X-CSRF-TOKEN"));
        config.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
