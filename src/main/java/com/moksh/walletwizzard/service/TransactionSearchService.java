package com.moksh.walletwizzard.service;

import com.moksh.walletwizzard.config.TenantContext;
import com.moksh.walletwizzard.entity.JournalEntry;
import com.moksh.walletwizzard.enums.EntryType;
import com.moksh.walletwizzard.exception.InvalidInputException;
import com.moksh.walletwizzard.repository.JournalEntryRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Finds transactions with filters, paging in the database: a page of ids is chosen in SQL (keyset cursor or offset),
 * then only those entries are loaded with their lines. (Fetch-joining lines while paging would make Hibernate load
 * every matching entry and page in memory.)
 */
@Service
public class TransactionSearchService {

    public enum Kind { SPENT, RECEIVED, TRANSFER }

    public record Search(
            String q, Kind kind, EntryType entryType, UUID accountId, UUID categoryId,
            LocalDate from, LocalDate to, BigDecimal minAmount, BigDecimal maxAmount,
            boolean hideVoided, String cursor, int offset, int limit) {
        public Search {
            if (limit <= 0 || limit > 500) limit = 50;
            if (offset < 0) offset = 0;
        }
    }

    /** One page; [nextCursor] is null on the last page. [count], [spent], [received] cover every match, not just this page. */
    public record Page(List<JournalEntry> items, String nextCursor, long count, BigDecimal spent, BigDecimal received) {}

    private static final String VOID_PREFIX = "VOID — %";

    private final NamedParameterJdbcTemplate jdbc;
    private final JournalEntryRepository entries;

    public TransactionSearchService(NamedParameterJdbcTemplate jdbc, JournalEntryRepository entries) {
        this.jdbc = jdbc;
        this.entries = entries;
    }

    /** The page of entries only (for the plain list endpoint). */
    public List<JournalEntry> list(Search s) {
        return load(ids(s, new MapSqlParameterSource()).stream().limit(s.limit()).toList());
    }

    public Page search(Search s, boolean withTotals) {
        List<Row> rows = ids(s, new MapSqlParameterSource());
        boolean more = rows.size() > s.limit();
        List<Row> page = more ? rows.subList(0, s.limit()) : rows;
        String next = more ? encode(page.getLast()) : null;
        long count = 0;
        BigDecimal spent = BigDecimal.ZERO, received = BigDecimal.ZERO;
        if (withTotals) {
            MapSqlParameterSource p = new MapSqlParameterSource();
            String where = where(s, p, false);
            Map<String, Object> t = jdbc.queryForMap("""
                    WITH m AS (SELECT je.id FROM journal_entries je WHERE %s)
                    SELECT (SELECT count(*) FROM m) AS count,
                           COALESCE(SUM(CASE WHEN a.type = 'EXPENSE' THEN CASE WHEN l.side = 'DEBIT' THEN l.amount ELSE -l.amount END END), 0) AS spent,
                           COALESCE(SUM(CASE WHEN a.type = 'INCOME' THEN CASE WHEN l.side = 'CREDIT' THEN l.amount ELSE -l.amount END END), 0) AS received
                    FROM m JOIN journal_entry_lines l ON l.journal_entry_id = m.id JOIN accounts a ON a.id = l.account_id
                    """.formatted(where), p);
            count = ((Number) t.get("count")).longValue();
            spent = (BigDecimal) t.get("spent");
            received = (BigDecimal) t.get("received");
        }
        return new Page(load(page), next, count, spent, received);
    }

    private record Row(UUID id, LocalDate date, OffsetDateTime createdAt) {}

    /** limit + 1 ids (the extra one says whether there's another page). */
    private List<Row> ids(Search s, MapSqlParameterSource p) {
        String where = where(s, p, true);
        p.addValue("lim", s.limit() + 1).addValue("off", s.cursor() == null ? s.offset() : 0);
        return jdbc.query("""
                SELECT je.id, je.date, je.created_at FROM journal_entries je
                WHERE %s
                ORDER BY je.date DESC, je.created_at DESC, je.id DESC
                LIMIT :lim OFFSET :off
                """.formatted(where), p,
                (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("date", LocalDate.class), rs.getObject("created_at", OffsetDateTime.class)));
    }

    private String where(Search s, MapSqlParameterSource p, boolean withCursor) {
        List<String> w = new ArrayList<>();
        UUID user = TenantContext.getCurrentUser();
        w.add("je.user_id = :user");
        p.addValue("user", user);
        if (s.from() != null) { w.add("je.date >= :from"); p.addValue("from", s.from()); }
        if (s.to() != null) { w.add("je.date <= :to"); p.addValue("to", s.to()); }
        if (s.entryType() != null) { w.add("je.entry_type = :entryType"); p.addValue("entryType", s.entryType().name()); }
        if (s.accountId() != null) { w.add(touches("acc")); p.addValue("acc", s.accountId()); }
        if (s.categoryId() != null) { w.add(touches("cat")); p.addValue("cat", s.categoryId()); }
        if (s.kind() != null) {
            w.add(switch (s.kind()) {
                case SPENT -> touchesType("EXPENSE");
                case RECEIVED -> touchesType("INCOME");
                case TRANSFER -> "je.entry_type = 'TRANSFER'";
            });
        }
        if (s.minAmount() != null) { w.add("(SELECT COALESCE(SUM(l.amount), 0) FROM journal_entry_lines l WHERE l.journal_entry_id = je.id AND l.side = 'DEBIT') >= :min"); p.addValue("min", s.minAmount()); }
        if (s.maxAmount() != null) { w.add("(SELECT COALESCE(SUM(l.amount), 0) FROM journal_entry_lines l WHERE l.journal_entry_id = je.id AND l.side = 'DEBIT') <= :max"); p.addValue("max", s.maxAmount()); }
        String q = s.q() == null ? "" : s.q().strip();
        if (!q.isEmpty()) {
            String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            p.addValue("q", like);
            String text = """
                    (je.description ILIKE :q OR je.merchant ILIKE :q OR EXISTS (
                        SELECT 1 FROM journal_entry_lines l JOIN accounts a ON a.id = l.account_id
                        WHERE l.journal_entry_id = je.id AND a.name ILIKE :q))""";
            String digits = q.replace(",", "");
            if (digits.matches("\\d+(\\.\\d*)?")) {
                p.addValue("amt", digits + "%");
                text = "(" + text + " OR EXISTS (SELECT 1 FROM journal_entry_lines l WHERE l.journal_entry_id = je.id AND trim(trailing '.' from trim(trailing '0' from l.amount::text)) LIKE :amt))";
            }
            w.add(text);
        }
        if (s.hideVoided()) {
            p.addValue("voidPrefix", VOID_PREFIX);
            w.add("NOT (je.entry_type = 'ADJUSTMENT' AND je.description LIKE :voidPrefix)");
            w.add("NOT EXISTS (SELECT 1 FROM journal_entries v WHERE v.reference_id = je.id AND v.entry_type = 'ADJUSTMENT' AND v.description LIKE :voidPrefix)");
        }
        if (withCursor && s.cursor() != null) {
            Row c = decode(s.cursor());
            w.add("(je.date, je.created_at, je.id) < (:cDate, :cCreated, :cId)");
            p.addValue("cDate", c.date()).addValue("cCreated", c.createdAt()).addValue("cId", c.id());
        }
        return String.join("\n  AND ", w);
    }

    private static String touches(String param) {
        return "EXISTS (SELECT 1 FROM journal_entry_lines l WHERE l.journal_entry_id = je.id AND l.account_id = :" + param + ")";
    }

    private static String touchesType(String type) {
        return "EXISTS (SELECT 1 FROM journal_entry_lines l JOIN accounts a ON a.id = l.account_id WHERE l.journal_entry_id = je.id AND a.type = '" + type + "')";
    }

    private List<JournalEntry> load(List<Row> rows) {
        if (rows.isEmpty()) return List.of();
        Map<UUID, Integer> order = new java.util.HashMap<>();
        for (int i = 0; i < rows.size(); i++) order.put(rows.get(i).id(), i);
        return entries.findAllWithLinesByIdIn(order.keySet()).stream()
                .sorted(Comparator.comparingInt(e -> order.get(e.getId())))
                .toList();
    }

    private static String encode(Row r) {
        String raw = r.date() + "|" + r.createdAt() + "|" + r.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static Row decode(String cursor) {
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|");
            return new Row(UUID.fromString(parts[2]), LocalDate.parse(parts[0]), OffsetDateTime.parse(parts[1]));
        } catch (RuntimeException e) {
            throw new InvalidInputException("Invalid cursor");
        }
    }
}
