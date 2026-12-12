package com.moksh.walletwizzard.config;

import com.moksh.walletwizzard.dto.UserRegistrationRequest;
import com.moksh.walletwizzard.service.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import java.io.IOException;
import java.util.UUID;

/**
 * Local-only security config — active when SPRING_PROFILES_ACTIVE=local.
 *
 * Permits all requests. A request carrying a valid login token runs as that user (so several local
 * accounts can coexist); a request with no token runs as the hardcoded dev user (curl, local tools).
 * An invalid or expired token gets 401, so a client never silently sees another user's data.
 * Never loaded in staging or production.
 */
@Slf4j
@Configuration
@Profile("local")
@RequiredArgsConstructor
public class LocalSecurityConfig {

    // Fixed UUID used as the local dev user — stable across restarts
    public static final UUID LOCAL_USER_ID =
            UUID.fromString("00000000-0000-7000-8000-000000000001");

    private final UserService userService;
    private final JwtConfig jwtConfig;

    @Bean
    public SecurityFilterChain localFilterChain(HttpSecurity http) throws Exception {
        log.warn("Running with LOCAL security profile — all requests permitted, no JWT required");
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .addFilterBefore(new LocalTenantFilter(userService, jwtConfig.apiJwtDecoder()),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static class LocalTenantFilter extends OncePerRequestFilter {

        private final UserService userService;
        private final JwtDecoder jwtDecoder;

        LocalTenantFilter(UserService userService, JwtDecoder jwtDecoder) {
            this.userService = userService;
            this.jwtDecoder = jwtDecoder;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request,
                                        HttpServletResponse response,
                                        FilterChain chain) throws ServletException, IOException {
            try {
                String header = request.getHeader("Authorization");
                if (header != null && header.startsWith("Bearer ")) {
                    try {
                        Jwt jwt = jwtDecoder.decode(header.substring(7));
                        UUID userId = UUID.fromString(jwt.getSubject());
                        TenantContext.setCurrentUser(userId);
                        // Same as the production TenantFilter: make sure the user and their default accounts
                        // exist, seeded under their own RLS context (registration runs without one).
                        String email = jwt.getClaimAsString("email");
                        String name = jwt.getClaimAsString("name");
                        userService.findOrCreate(new UserRegistrationRequest(userId,
                                email != null ? email : userId + "@local.test", name != null ? name : "User"));
                    } catch (JwtException | IllegalArgumentException e) {
                        // Auth endpoints must still work with a stale token (login, refresh, register).
                        if (!request.getRequestURI().startsWith("/api/auth/")) {
                            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Invalid or expired token");
                            return;
                        }
                        TenantContext.setCurrentUser(LOCAL_USER_ID);
                    }
                } else {
                    TenantContext.setCurrentUser(LOCAL_USER_ID);
                    userService.findOrCreate(new UserRegistrationRequest(
                            LOCAL_USER_ID, "dev@local.test", "Local Dev User"));
                }
                chain.doFilter(request, response);
            } finally {
                TenantContext.clear();
            }
        }
    }
}
