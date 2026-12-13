package com.moksh.walletwizzard.ai;

import com.moksh.walletwizzard.config.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.provider.tool.SyncMcpToolProvider;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ReadOnlyFinanceToolsTest {

    /** Stand-ins for the real tool classes: one read-only tool, one that writes. */
    static class FakeTools {
        @McpTool(name = "get_balance", description = "Reads a balance", annotations = @McpTool.McpAnnotations(readOnlyHint = true))
        public String getBalance(@McpArg(name = "account", description = "Account", required = true) String account) {
            return account + " for " + TenantContext.getCurrentUser();
        }

        @McpTool(name = "broken", description = "Always fails", annotations = @McpTool.McpAnnotations(readOnlyHint = true))
        public String broken() {
            throw new IllegalStateException("database is down");
        }

        @McpTool(name = "record_transaction", description = "Writes")
        public String record() {
            return "written";
        }
    }

    @AfterEach void clear() { TenantContext.clear(); }

    private List<ToolCallback> callbacks(UUID user) {
        var specs = ReadOnlyFinanceTools.readOnly(new SyncMcpToolProvider(List.of(new FakeTools())).getToolSpecifications());
        return specs.stream().<ToolCallback>map(s -> new ReadOnlyFinanceTools.McpBackedTool(s, JsonMapper.builder().build(), user)).toList();
    }

    @Test void onlyReadOnlyToolsAreOffered() {
        assertThat(callbacks(UUID.randomUUID())).extracting(t -> t.getToolDefinition().name())
                .containsExactlyInAnyOrder("get_balance", "broken");
    }

    @Test void toolRunsAsTheRequestingUserAndRestoresTheThread() {
        UUID user = UUID.randomUUID();
        ToolCallback balance = callbacks(user).stream().filter(t -> t.getToolDefinition().name().equals("get_balance")).findFirst().orElseThrow();
        assertThat(balance.getToolDefinition().inputSchema()).contains("\"account\"");
        assertThat(balance.call("{\"account\":\"HDFC\"}")).contains("HDFC for " + user);
        assertThat(TenantContext.getCurrentUser()).isNull();
    }

    @Test void aFailingToolReportsTheErrorInsteadOfThrowing() {
        ToolCallback broken = callbacks(UUID.randomUUID()).stream().filter(t -> t.getToolDefinition().name().equals("broken")).findFirst().orElseThrow();
        assertThat(broken.call("{}")).startsWith("Error").contains("database is down");
    }
}
