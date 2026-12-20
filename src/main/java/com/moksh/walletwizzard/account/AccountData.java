package com.moksh.walletwizzard.account;

import com.moksh.walletwizzard.config.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Everything a user has, as one export, and deleting all of it (the account included). */
@Service
public class AccountData {

    /**
     * Every table with a user's rows, children before parents, so deleting in this order never trips a foreign key.
     * journal_entry_tags has no user_id: it goes with its journal entries. A new table holding user data must be
     * added here (AccountDataTest fails until it is).
     */
    static final List<String> TABLES = List.of(
            "group_expense_splits", "group_expenses", "group_members", "expense_groups",
            "account_participants", "budgets", "goals", "ai_profiles", "net_worth_snapshots", "auth_codes", "play_purchases", "plan_usage",
            "loan_installments", "loan_participants", "loans", "subscriptions", "investments", "debt_records",
            "journal_entry_lines", "journal_entries", "people", "tags", "accounts");

    private final JdbcTemplate jdbc;

    public AccountData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** All the signed-in user's data, table by table (password hash left out). */
    @Transactional(readOnly = true)
    public Map<String, Object> export() {
        UUID user = TenantContext.getCurrentUser();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("exportedAt", Instant.now().toString());
        out.put("profile", jdbc.queryForMap("SELECT email, name, currency, created_at FROM users WHERE id = ?", user));
        Map<String, Object> tables = new LinkedHashMap<>();
        for (String t : TABLES.reversed()) {
            if (t.equals("auth_codes")) continue;
            tables.put(t, jdbc.queryForList("SELECT row_to_json(x)::text AS row FROM " + t + " x WHERE x.user_id = ?", String.class, user)
                    .stream().map(RawJson::new).toList());
        }
        tables.put("journal_entry_tags", jdbc.queryForList(
                "SELECT row_to_json(x)::text FROM journal_entry_tags x JOIN journal_entries e ON e.id = x.journal_entry_id WHERE e.user_id = ?",
                String.class, user).stream().map(RawJson::new).toList());
        out.put("data", tables);
        return out;
    }

    /** Deletes every row the signed-in user owns, then the user. Irreversible. */
    @Transactional
    public void deleteEverything() {
        UUID user = TenantContext.getCurrentUser();
        jdbc.update("DELETE FROM journal_entry_tags WHERE journal_entry_id IN (SELECT id FROM journal_entries WHERE user_id = ?)", user);
        for (String t : TABLES) jdbc.update("DELETE FROM " + t + " WHERE user_id = ?", user);
        jdbc.update("DELETE FROM users WHERE id = ?", user);
    }

    /** A row already serialised as JSON by Postgres, written into the export as-is. */
    public record RawJson(@com.fasterxml.jackson.annotation.JsonRawValue String json) {
        @com.fasterxml.jackson.annotation.JsonValue
        @com.fasterxml.jackson.annotation.JsonRawValue
        public String value() { return json; }
    }
}
