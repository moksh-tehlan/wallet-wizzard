package com.moksh.walletwizzard.plan;

import com.moksh.walletwizzard.config.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Free vs Pro. Tracking is free; the AI and planning features are Pro. New accounts get Pro free for
 * {@link #TRIAL_DAYS} days. Checks run on the server, so a modified app can't get around them.
 */
@Service
public class Plans {

    public static final int TRIAL_DAYS = 7;
    public static final int FREE_BUDGETS = 3;
    public static final int FREE_GOALS = 1;
    public static final int FREE_ASSISTANT_PER_MONTH = 5;
    /** Pro's fair-use limit: far above real use, but caps the cost of a runaway script or a shared account. */
    public static final int PRO_ASSISTANT_PER_MONTH = 600;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    public enum Tier { FREE, TRIAL, PRO }

    /** What the app shows: the tier, until when, and the Free allowances. */
    public record Status(Tier tier, Instant trialEndsAt, Instant proUntil, boolean renewing,
                         int assistantUsed, int assistantLimit, int budgetLimit, int goalLimit) {}

    private final JdbcTemplate jdbc;
    private final PlayBilling play;

    public Plans(JdbcTemplate jdbc, PlayBilling play) {
        this.jdbc = jdbc;
        this.play = play;
    }

    @Transactional
    public Status status() {
        UUID user = TenantContext.getCurrentUser();
        play.recheckIfLapsed(user);
        Map<String, Object> u = jdbc.queryForMap("SELECT trial_ends_at, pro_until FROM users WHERE id = ?", user);
        Instant trial = instant(u.get("trial_ends_at"));
        Instant pro = instant(u.get("pro_until"));
        Instant now = Instant.now();
        Tier tier = pro != null && pro.isAfter(now) ? Tier.PRO : trial != null && trial.isAfter(now) ? Tier.TRIAL : Tier.FREE;
        boolean renewing = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT COALESCE(bool_or(auto_renewing), false) FROM play_purchases WHERE user_id = ? AND expires_at > now()",
                Boolean.class, user));
        return new Status(tier, trial, pro, renewing, assistantUsed(user), FREE_ASSISTANT_PER_MONTH, FREE_BUDGETS, FREE_GOALS);
    }

    public boolean isPro() {
        return status().tier() != Tier.FREE;
    }

    /** Throws 402 unless Pro (or trial). */
    public void requirePro(String feature, String message) {
        if (!isPro()) throw new ProRequiredException(feature, message);
    }

    /** Counts one assistant question; on Free, only {@link #FREE_ASSISTANT_PER_MONTH} a month. */
    @Transactional
    public void useAssistantQuestion() {
        UUID user = TenantContext.getCurrentUser();
        if (isPro()) {
            Integer used = jdbc.queryForObject("""
                    INSERT INTO plan_usage (user_id, period, assistant_pro) VALUES (?, ?, 1)
                    ON CONFLICT (user_id, period) DO UPDATE SET assistant_pro = plan_usage.assistant_pro + 1
                    RETURNING assistant_pro""", Integer.class, user, period());
            if (used != null && used > PRO_ASSISTANT_PER_MONTH) {
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                        "You've asked " + PRO_ASSISTANT_PER_MONTH + " questions this month, the fair-use limit. It resets on the 1st.");
            }
            return;
        }
        if (assistantUsed(user) >= FREE_ASSISTANT_PER_MONTH) {
            throw new ProRequiredException("assistant",
                    "You've used your " + FREE_ASSISTANT_PER_MONTH + " free questions this month. Get Pro to keep asking.");
        }
        jdbc.update("""
                INSERT INTO plan_usage (user_id, period, assistant) VALUES (?, ?, 1)
                ON CONFLICT (user_id, period) DO UPDATE SET assistant = plan_usage.assistant + 1""", user, period());
    }

    /** Before creating the (n+1)th budget. */
    public void checkBudgetLimit() {
        if (isPro()) return;
        Integer n = jdbc.queryForObject("SELECT count(*) FROM budgets WHERE user_id = ?", Integer.class, TenantContext.getCurrentUser());
        if (n != null && n >= FREE_BUDGETS) {
            throw new ProRequiredException("budgets", "Free includes " + FREE_BUDGETS + " budgets. Get Pro for as many as you like.");
        }
    }

    /** Before creating the (n+1)th goal. */
    public void checkGoalLimit() {
        if (isPro()) return;
        Integer n = jdbc.queryForObject("SELECT count(*) FROM goals WHERE user_id = ? AND status <> 'ARCHIVED'", Integer.class, TenantContext.getCurrentUser());
        if (n != null && n >= FREE_GOALS) {
            throw new ProRequiredException("goals", "Free includes " + FREE_GOALS + " goal. Get Pro for as many as you like.");
        }
    }

    /** New accounts: Pro free for a week. Caller has app.current_user_id set to [user]. */
    public void startTrial(UUID user) {
        jdbc.update("UPDATE users SET trial_ends_at = now() + make_interval(days => ?) WHERE id = ?", TRIAL_DAYS, user);
    }

    private int assistantUsed(UUID user) {
        List<Integer> r = jdbc.queryForList("SELECT assistant FROM plan_usage WHERE user_id = ? AND period = ?", Integer.class, user, period());
        return r.isEmpty() ? 0 : r.getFirst();
    }

    private static String period() {
        return YearMonth.now(IST).toString();
    }

    static Instant instant(Object o) {
        if (o == null) return null;
        if (o instanceof java.sql.Timestamp t) return t.toInstant();
        if (o instanceof OffsetDateTime d) return d.toInstant();
        if (o instanceof Instant i) return i;
        throw new IllegalStateException("Unexpected time " + o.getClass());
    }
}
