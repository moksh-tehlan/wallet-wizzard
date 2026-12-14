package com.moksh.walletwizzard.ai;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * The user's persona for the AI: what they wrote about themselves, plus how they've labelled past transactions.
 * Row-level security limits every query to the current user; the user_id filters are belt and braces.
 */
@Component
public class AiProfileStore {

    static final int MAX_ABOUT = 4000;
    /** Past labels shown to the model: enough to learn habits, small enough to keep prompts cheap. */
    static final int MAX_EXAMPLES = 80;

    private final JdbcTemplate jdbc;

    public AiProfileStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String about(UUID user) {
        List<String> rows = jdbc.queryForList("SELECT about FROM ai_profiles WHERE user_id = ?", String.class, user);
        return rows.isEmpty() ? "" : rows.getFirst();
    }

    public void saveAbout(UUID user, String about) {
        jdbc.update("""
                INSERT INTO ai_profiles (user_id, about, updated_at) VALUES (?, ?, now())
                ON CONFLICT (user_id) DO UPDATE SET about = EXCLUDED.about, updated_at = now()
                """, user, about == null ? "" : about.strip());
    }

    /** "payee | title they gave it | category" for their most recent distinct income and expense labels. */
    public List<String> pastLabels(UUID user) {
        return jdbc.query("""
                SELECT COALESCE(NULLIF(e.merchant, ''), e.description) AS payee, e.description AS title, a.name AS category,
                       max(e.date) AS last
                FROM journal_entries e
                JOIN journal_entry_lines l ON l.journal_entry_id = e.id
                JOIN accounts a ON a.id = l.account_id
                WHERE e.user_id = ? AND a.type IN ('EXPENSE', 'INCOME') AND e.entry_type <> 'OPENING_BALANCE'
                GROUP BY 1, 2, 3
                ORDER BY last DESC
                LIMIT ?
                """, (rs, i) -> {
                    String payee = rs.getString("payee"), title = rs.getString("title");
                    return (payee.equalsIgnoreCase(title) ? payee : payee + " | " + title) + " -> " + rs.getString("category");
                }, user, MAX_EXAMPLES);
    }
}
