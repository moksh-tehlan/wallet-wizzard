package com.moksh.walletwizzard.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.IpAddressMatcher;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final IpAddressMatcher LOCALHOST_V4 = new IpAddressMatcher("127.0.0.1");
    private static final IpAddressMatcher LOCALHOST_V6 = new IpAddressMatcher("::1");

    private final TenantFilter tenantFilter;
    private final RateLimitFilter rateLimitFilter;
    private final JwtConfig jwtConfig;

    /** Android REST API — validated with our own HS256 JWT. */
    @Bean
    @Order(1)
    @Profile("!local")
    public SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/**")
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        // A streamed answer (the assistant) finishes on an async dispatch of a request already authorized.
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ASYNC).permitAll()
                        .requestMatchers("/api/auth/register", "/api/auth/login", "/api/auth/refresh", "/api/auth/forgot-password", "/api/auth/reset-password", "/api/app/version", "/api/admin/**").permitAll() // admin: own key check
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(jwt -> jwt.decoder(jwtConfig.apiJwtDecoder())))
                .addFilterAfter(rateLimitFilter, BearerTokenAuthenticationFilter.class)
                .addFilterAfter(tenantFilter, RateLimitFilter.class);
        return http.build();
    }

    /** MCP + OAuth endpoints — validated with the external JWT issuer (Cognito). */
    @Bean
    @Order(2)
    @Profile("!local")
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/")
                            .access((a, ctx) -> new AuthorizationDecision(
                                LOCALHOST_V4.matches(ctx.getRequest()) ||
                                LOCALHOST_V6.matches(ctx.getRequest())))
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/info",
                                "/privacy",
                                "/terms",
                                "/.well-known/oauth-authorization-server",
                                "/.well-known/oauth-protected-resource",
                                "/oauth2/register",
                                "/oauth2/authorize",
                                "/oauth2/callback",
                                "/oauth2/token"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> {}))
                .addFilterAfter(tenantFilter, BearerTokenAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Prevents Spring Boot from auto-registering TenantFilter as a plain Servlet filter.
     * It is managed explicitly by the Security filter chain instead.
     */
    @Bean
    public FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(RateLimitFilter f) {
        var registration = new FilterRegistrationBean<>(f);
        registration.setEnabled(false); // runs inside the API security chain only
        return registration;
    }

    @Bean
    public FilterRegistrationBean<TenantFilter> tenantFilterRegistration(TenantFilter tenantFilter) {
        var registration = new FilterRegistrationBean<>(tenantFilter);
        registration.setEnabled(false);
        return registration;
    }
}
