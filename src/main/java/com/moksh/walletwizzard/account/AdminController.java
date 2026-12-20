package com.moksh.walletwizzard.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The owner's admin actions, for when someone abuses the service: pause an account (for a while or until lifted),
 * lift it, or see its state. Needs the X-Admin-Key header to equal ADMIN_API_KEY; without that key configured these
 * endpoints don't exist (404). Wrong keys are slowed down by the rate limiter like any other request.
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/users")
public class AdminController {

    /** "Until lifted": a pause with no end date. */
    static final Instant INDEFINITE = Instant.parse("9999-12-31T00:00:00Z");

    public record BlockRequest(@NotBlank @Email String email, @Positive Long minutes, @Size(max = 200) String reason) {}
    public record EmailRequest(@NotBlank @Email String email) {}

    private final JdbcTemplate jdbc;
    private final byte[] key;

    public AdminController(JdbcTemplate jdbc, @Value("${app.admin.key:}") String key) {
        this.jdbc = jdbc;
        this.key = key.getBytes(StandardCharsets.UTF_8);
    }

    /** Pauses the account; [minutes] null = until lifted. Takes effect on its next request. */
    @PostMapping("/block")
    public Map<String, Object> block(@RequestHeader(value = "X-Admin-Key", required = false) String given, @Valid @RequestBody BlockRequest r) {
        authorize(given);
        Instant until = r.minutes() == null ? INDEFINITE : Instant.now().plus(Duration.ofMinutes(r.minutes()));
        UUID id = jdbc.queryForObject("SELECT admin_set_block(?, ?, ?)", UUID.class, r.email(), Timestamp.from(until), r.reason());
        if (id == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No account with that email.");
        log.warn("ADMIN blocked user {} until {} ({})", id, until, r.reason());
        return status(r.email());
    }

    @PostMapping("/unblock")
    public Map<String, Object> unblock(@RequestHeader(value = "X-Admin-Key", required = false) String given, @Valid @RequestBody EmailRequest r) {
        authorize(given);
        UUID id = jdbc.queryForObject("SELECT admin_set_block(?, NULL, NULL)", UUID.class, r.email());
        if (id == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No account with that email.");
        log.warn("ADMIN unblocked user {}", id);
        return status(r.email());
    }

    @GetMapping("/status")
    public Map<String, Object> status(@RequestHeader(value = "X-Admin-Key", required = false) String given, @RequestParam String email) {
        authorize(given);
        return status(email);
    }

    private Map<String, Object> status(String email) {
        return jdbc.query("SELECT * FROM admin_user_status(?)", rs -> {
            if (!rs.next()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No account with that email.");
            Timestamp until = rs.getTimestamp("blocked_until");
            boolean blocked = until != null && until.toInstant().isAfter(Instant.now());
            var m = new java.util.LinkedHashMap<String, Object>();
            m.put("id", rs.getObject("id"));
            m.put("name", rs.getString("name"));
            m.put("createdAt", rs.getTimestamp("created_at").toInstant());
            m.put("blocked", blocked);
            m.put("blockedUntil", blocked ? (until.toInstant().equals(INDEFINITE) ? "until lifted" : until.toInstant().toString()) : null);
            m.put("reason", blocked ? rs.getString("blocked_reason") : null);
            return m;
        }, email);
    }

    private void authorize(String given) {
        if (key.length == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (given == null || !MessageDigest.isEqual(key, given.getBytes(StandardCharsets.UTF_8))) {
            log.warn("ADMIN request with a wrong key");
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not allowed.");
        }
    }
}
