package com.moksh.walletwizzard.account;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Six-digit one-time codes: stored hashed, valid 15 minutes, five tries, one use. A new code replaces any earlier
 * one for the same purpose. Callers set app.current_user_id first (row-level security).
 */
@Component
public class AuthCodes {

    public enum Purpose { VERIFY_EMAIL, RESET_PASSWORD }

    static final Duration TTL = Duration.ofMinutes(15);
    static final int MAX_ATTEMPTS = 5;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final BCryptPasswordEncoder HASH = new BCryptPasswordEncoder();
    private final JdbcTemplate jdbc;

    public AuthCodes(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** A fresh code (the old ones for this purpose stop working). */
    public String issue(UUID user, Purpose purpose) {
        String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
        jdbc.update("UPDATE auth_codes SET used_at = now() WHERE user_id = ? AND purpose = ? AND used_at IS NULL", user, purpose.name());
        jdbc.update("INSERT INTO auth_codes (user_id, purpose, code_hash, expires_at) VALUES (?, ?, ?, now() + ?::interval)",
                user, purpose.name(), HASH.encode(code), TTL.toMinutes() + " minutes");
        return code;
    }

    /** Seconds since the last code for this purpose was sent (null if none): to slow down resends. */
    public Long secondsSinceLast(UUID user, Purpose purpose) {
        List<Long> r = jdbc.queryForList("SELECT EXTRACT(EPOCH FROM now() - max(created_at))::bigint FROM auth_codes WHERE user_id = ? AND purpose = ?",
                Long.class, user, purpose.name());
        return r.isEmpty() ? null : r.getFirst();
    }

    /** True (and the code is used up) when [code] is the live code for [purpose]. */
    public boolean consume(UUID user, Purpose purpose, String code) {
        List<Map<String, Object>> live = jdbc.queryForList("""
                SELECT id, code_hash, attempts FROM auth_codes
                WHERE user_id = ? AND purpose = ? AND used_at IS NULL AND expires_at > now()
                ORDER BY created_at DESC LIMIT 1""", user, purpose.name());
        if (live.isEmpty()) return false;
        Map<String, Object> row = live.getFirst();
        UUID id = (UUID) row.get("id");
        if (((Number) row.get("attempts")).intValue() >= MAX_ATTEMPTS) return false;
        if (code == null || !code.trim().matches("\\d{6}") || !HASH.matches(code.trim(), (String) row.get("code_hash"))) {
            jdbc.update("UPDATE auth_codes SET attempts = attempts + 1 WHERE id = ?", id);
            return false;
        }
        jdbc.update("UPDATE auth_codes SET used_at = now() WHERE id = ?", id);
        return true;
    }
}
