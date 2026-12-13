package com.moksh.walletwizzard.ai;

import com.moksh.walletwizzard.config.TenantContext;
import com.moksh.walletwizzard.mcp.tools.AccountTools;
import com.moksh.walletwizzard.mcp.tools.BudgetTools;
import com.moksh.walletwizzard.mcp.tools.DebtTools;
import com.moksh.walletwizzard.mcp.tools.ExpenseGroupTools;
import com.moksh.walletwizzard.mcp.tools.GuideTools;
import com.moksh.walletwizzard.mcp.tools.InvestmentTools;
import com.moksh.walletwizzard.mcp.tools.LoanScheduleTools;
import com.moksh.walletwizzard.mcp.tools.LoanTools;
import com.moksh.walletwizzard.mcp.tools.PeopleTools;
import com.moksh.walletwizzard.mcp.tools.ReportingTools;
import com.moksh.walletwizzard.mcp.tools.SharedLiabilityTools;
import com.moksh.walletwizzard.mcp.tools.SubscriptionTools;
import com.moksh.walletwizzard.mcp.tools.TransactionTools;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.ai.mcp.annotation.provider.tool.SyncMcpToolProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The MCP server's finance tools, offered to the in-app assistant. Only tools marked read-only: the assistant
 * can look things up but never record, edit or delete anything (admin and scheduler tools aren't even listed).
 */
@Component
public class ReadOnlyFinanceTools {

    private final List<SyncToolSpecification> specs;
    private final ObjectMapper json;

    public ReadOnlyFinanceTools(
            ObjectMapper json,
            AccountTools accountTools, BudgetTools budgetTools, DebtTools debtTools, ExpenseGroupTools expenseGroupTools,
            GuideTools guideTools, InvestmentTools investmentTools, LoanScheduleTools loanScheduleTools, LoanTools loanTools,
            PeopleTools peopleTools, ReportingTools reportingTools, SharedLiabilityTools sharedLiabilityTools,
            SubscriptionTools subscriptionTools, TransactionTools transactionTools
    ) {
        this.json = json;
        this.specs = readOnly(new SyncMcpToolProvider(List.of(
                accountTools, budgetTools, debtTools, expenseGroupTools, guideTools, investmentTools, loanScheduleTools,
                loanTools, peopleTools, reportingTools, sharedLiabilityTools, subscriptionTools, transactionTools
        )).getToolSpecifications());
    }

    static List<SyncToolSpecification> readOnly(List<SyncToolSpecification> all) {
        return all.stream()
                .filter(s -> s.tool().annotations() != null && Boolean.TRUE.equals(s.tool().annotations().readOnlyHint()))
                .toList();
    }

    public List<String> names() {
        return specs.stream().map(s -> s.tool().name()).toList();
    }

    /**
     * Callbacks that run as [userId]: the tenant is set around every call, so row-level security scopes the
     * data to this user even if the chat client runs tools on another thread.
     */
    public List<ToolCallback> forUser(UUID userId) {
        return specs.stream().<ToolCallback>map(s -> new McpBackedTool(s, json, userId)).toList();
    }

    /** Adapts one MCP tool to Spring AI's chat-client tool interface. */
    record McpBackedTool(SyncToolSpecification spec, ObjectMapper json, UUID userId) implements ToolCallback {

        @Override
        public ToolDefinition getToolDefinition() {
            McpSchema.Tool tool = spec.tool();
            return ToolDefinition.builder()
                    .name(tool.name())
                    .description(tool.description())
                    .inputSchema(json.writeValueAsString(tool.inputSchema()))
                    .build();
        }

        @Override
        @SuppressWarnings("unchecked")
        public String call(String input) {
            Map<String, Object> args = input == null || input.isBlank() ? Map.of() : json.readValue(input, Map.class);
            UUID previous = TenantContext.getCurrentUser();
            TenantContext.setCurrentUser(userId);
            try {
                McpSchema.CallToolResult result = spec.callHandler().apply(null, new McpSchema.CallToolRequest(spec.tool().name(), args));
                String text = result.content().stream()
                        .filter(c -> c instanceof McpSchema.TextContent)
                        .map(c -> ((McpSchema.TextContent) c).text())
                        .collect(Collectors.joining("\n"));
                return Boolean.TRUE.equals(result.isError()) ? "Error: " + text : text;
            } catch (RuntimeException e) {
                return "Error: " + e.getMessage(); // let the model see it and recover instead of failing the chat
            } finally {
                if (previous == null) TenantContext.clear(); else TenantContext.setCurrentUser(previous);
            }
        }
    }
}
