package com.moksh.walletwizzard.ai;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The assistant's tools for one question, kept small because every tool's description is sent with every request:
 * a core set for everyday questions, plus areas the model adds with {@code more_tools} when a question needs them.
 * {@link #current()} grows as areas are added; the agent reads it again each round.
 */
final class ChatToolbox {

    /** Never useful in a chat (setup guides, catalogue lookups, labelling helpers). */
    static final Set<String> HIDDEN = Set.of("get_account_types", "get_guide", "search_mutual_fund", "suggest_category_for_merchant");

    /** Loaded on request; everything not hidden and not listed here is core. */
    static final Map<String, List<String>> AREAS = areas();

    private static Map<String, List<String>> areas() {
        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("split_groups", List.of("list_groups", "list_group_expenses", "get_group_balance", "get_group_settlement"));
        m.put("loan_details", List.of("get_loan_schedule", "get_loan_summary", "get_loan_share_summary", "get_account_share_summary", "list_account_participants"));
        m.put("investments", List.of("get_portfolio", "get_upcoming_maturities"));
        m.put("history_and_trends", List.of("get_monthly_report", "get_monthly_trend", "get_spending_averages", "get_financial_year_summary",
                "get_net_worth_history", "get_cash_flow_projection", "get_financial_health_score"));
        m.put("recurring_and_people", List.of("list_recurring_transactions", "get_debt_summary", "list_people"));
        return m;
    }

    private static final String DESCRIPTION = """
            Adds more tools for this question. Call it only when the tools you have can't answer. Areas:
            split_groups (shared trips/flat expenses and who settles with whom), loan_details (a loan's full EMI schedule,
            co-borrower shares), investments (portfolio, FD/RD maturities), history_and_trends (monthly reports and trends,
            averages, financial-year totals, net-worth history, cash-flow projection, health score),
            recurring_and_people (all recurring payments incl. paused, one debt in detail, contacts).""";

    private final Map<String, ToolCallback> all;
    private final List<ToolCallback> current = new ArrayList<>();

    ChatToolbox(List<ToolCallback> tools, ObjectMapper json) {
        this.all = tools.stream().collect(Collectors.toMap(t -> t.getToolDefinition().name(), Function.identity(), (a, b) -> a, LinkedHashMap::new));
        Set<String> inAreas = AREAS.values().stream().flatMap(List::stream).collect(Collectors.toSet());
        all.values().stream()
                .filter(t -> !HIDDEN.contains(t.getToolDefinition().name()) && !inAreas.contains(t.getToolDefinition().name()))
                .forEach(current::add);
        current.add(new MoreTools(json));
    }

    List<ToolCallback> current() {
        return current;
    }

    private final class MoreTools implements ToolCallback {
        private final ObjectMapper json;

        MoreTools(ObjectMapper json) { this.json = json; }

        @Override
        public ToolDefinition getToolDefinition() {
            return ToolDefinition.builder()
                    .name("more_tools")
                    .description(DESCRIPTION)
                    .inputSchema("""
                            {"type":"object","properties":{"area":{"type":"string","enum":%s}},"required":["area"]}"""
                            .formatted(json.writeValueAsString(AREAS.keySet())))
                    .build();
        }

        @Override
        public String call(String input) {
            String area = String.valueOf(json.readValue(input == null || input.isBlank() ? "{}" : input, Map.class).get("area"));
            List<String> names = AREAS.get(area);
            if (names == null) return "Error: unknown area " + area + ". Areas: " + AREAS.keySet();
            Set<String> have = current.stream().map(t -> t.getToolDefinition().name()).collect(Collectors.toSet());
            List<String> added = names.stream().filter(all::containsKey).filter(n -> !have.contains(n)).toList();
            added.forEach(n -> current.add(all.get(n)));
            return added.isEmpty() ? "Those tools are already available." : "Added: " + String.join(", ", added) + ". Use them now.";
        }
    }
}
