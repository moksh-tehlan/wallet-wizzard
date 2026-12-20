package com.moksh.walletwizzard.goals;

import com.moksh.walletwizzard.config.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Savings goals: a bike, a trip, a gift, an emergency fund. Each has a target, an optional date, and progress the user
 * adds to ("Add ₹5,000"). Row-level security limits every query to the signed-in user.
 */
@RestController
@RequestMapping("/api/goals")
public class Goals {

    public record Goal(UUID id, String name, String icon, BigDecimal target, BigDecimal saved, LocalDate targetDate, String status) {}

    public record GoalRequest(
            @NotBlank @Size(max = 80) String name,
            @Size(max = 30) String icon,
            @NotNull @DecimalMin("1") BigDecimal target,
            LocalDate targetDate,
            @Pattern(regexp = "ACTIVE|DONE|ARCHIVED") String status) {}

    /** amount may be negative to take money back out (never below zero saved). */
    public record Contribution(@NotNull BigDecimal amount) {}

    private static final RowMapper<Goal> ROW = (rs, i) -> new Goal(
            rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("icon"), rs.getBigDecimal("target"),
            rs.getBigDecimal("saved"), rs.getObject("target_date", LocalDate.class), rs.getString("status"));

    private final JdbcTemplate jdbc;
    private final com.moksh.walletwizzard.plan.Plans plans;

    public Goals(JdbcTemplate jdbc, com.moksh.walletwizzard.plan.Plans plans) {
        this.jdbc = jdbc;
        this.plans = plans;
    }

    @GetMapping
    public List<Goal> list() {
        return jdbc.query("SELECT * FROM goals WHERE user_id = ? AND status <> 'ARCHIVED' ORDER BY status, target_date NULLS LAST, created_at",
                ROW, user());
    }

    @PostMapping
    public ResponseEntity<Goal> create(@Valid @RequestBody GoalRequest r) {
        plans.checkGoalLimit();
        Goal g = jdbc.queryForObject("""
                INSERT INTO goals (user_id, name, icon, target, target_date) VALUES (?, ?, ?, ?, ?) RETURNING *
                """, ROW, user(), r.name().strip(), icon(r.icon()), r.target(), r.targetDate());
        return ResponseEntity.status(HttpStatus.CREATED).body(g);
    }

    @PutMapping("/{id}")
    public Goal update(@PathVariable UUID id, @Valid @RequestBody GoalRequest r) {
        return one(jdbc.query("""
                UPDATE goals SET name = ?, icon = ?, target = ?, target_date = ?, status = COALESCE(?, status), updated_at = now()
                WHERE id = ? AND user_id = ? RETURNING *
                """, ROW, r.name().strip(), icon(r.icon()), r.target(), r.targetDate(), r.status(), id, user()));
    }

    /** Adds to (or takes from) what's been put aside; reaching the target marks the goal DONE. */
    @PostMapping("/{id}/contribute")
    public Goal contribute(@PathVariable UUID id, @Valid @RequestBody Contribution c) {
        return one(jdbc.query("""
                UPDATE goals SET saved = GREATEST(saved + ?, 0),
                       status = CASE WHEN GREATEST(saved + ?, 0) >= target THEN 'DONE' WHEN status = 'DONE' THEN 'ACTIVE' ELSE status END,
                       updated_at = now()
                WHERE id = ? AND user_id = ? RETURNING *
                """, ROW, c.amount(), c.amount(), id, user()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        if (jdbc.update("DELETE FROM goals WHERE id = ? AND user_id = ?", id, user()) == 0) throw notFound();
        return ResponseEntity.noContent().build();
    }

    private static String icon(String icon) {
        return icon == null || icon.isBlank() ? "savings" : icon.strip();
    }

    private static Goal one(List<Goal> rows) {
        if (rows.isEmpty()) throw notFound();
        return rows.getFirst();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "That goal doesn't exist.");
    }

    private static UUID user() {
        UUID user = TenantContext.getCurrentUser();
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in first.");
        return user;
    }
}
