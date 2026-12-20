package com.moksh.walletwizzard.config;

import com.moksh.walletwizzard.dto.UserRegistrationRequest;
import com.moksh.walletwizzard.service.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Runs after BearerTokenAuthenticationFilter (JWT is already validated at this point).
 * Extracts user identity from the JWT, stores the user ID in TenantContext (for RLS),
 * and ensures the user record exists in the database (creating it on first login).
 *
 * TenantContext is cleared in the finally block — critical for ThreadLocal hygiene in
 * a pooled-thread environment.
 */
@Component
@RequiredArgsConstructor
public class TenantFilter extends OncePerRequestFilter {

    private final UserService userService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            var authentication = org.springframework.security.core.context.SecurityContextHolder
                    .getContext().getAuthentication();

            if (authentication instanceof JwtAuthenticationToken jwtAuth) {
                Jwt jwt = jwtAuth.getToken();
                UUID userId = UUID.fromString(jwt.getSubject());
                TenantContext.setCurrentUser(userId);
                var user = userService.findOrCreate(new UserRegistrationRequest(userId, extractEmail(jwt), extractName(jwt)));
                if (user.isBlocked()) { // checked on every request, so a block bites straight away
                    writeBlocked(response, com.moksh.walletwizzard.account.AccountBlockedException.message(user.getBlockedUntil(), user.getBlockedReason()));
                    return;
                }
            }

            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private void writeBlocked(HttpServletResponse response, String message) throws IOException {
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("type", "about:blank");
        body.put("title", "Forbidden");
        body.put("status", 403);
        body.put("detail", message);
        body.put("blocked", true);
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setHeader(com.moksh.walletwizzard.account.AccountBlockedException.HEADER, "true");
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(JSON.writeValueAsString(body));
    }

    private static final tools.jackson.databind.ObjectMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    private String extractEmail(Jwt jwt) {
        // ID tokens have 'email'; Cognito access tokens carry it as 'username'
        String email = jwt.getClaimAsString("email");
        if (email != null && !email.isBlank()) return email;
        String username = jwt.getClaimAsString("username");
        if (username != null && !username.isBlank()) return username;
        throw new IllegalStateException(
                "JWT is missing both 'email' and 'username' claims. " +
                "Ensure the email scope is requested and the user pool is configured correctly.");
    }

    private String extractName(Jwt jwt) {
        String name = jwt.getClaimAsString("name");
        if (name != null && !name.isBlank()) return name;

        String given = jwt.getClaimAsString("given_name");
        String family = jwt.getClaimAsString("family_name");
        if (given != null && family != null) return (given + " " + family).trim();
        if (given != null) return given;
        if (family != null) return family;

        // Fall back to the portion before @ in the email/username
        String email = jwt.getClaimAsString("email");
        if (email == null) email = jwt.getClaimAsString("username");
        return email != null ? email.split("@")[0] : "User";
    }
}
