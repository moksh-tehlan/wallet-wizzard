package com.moksh.walletwizzard.ai;

import com.openai.client.OpenAIClient;
import com.openai.core.JsonValue;
import com.openai.models.Reasoning;
import com.openai.models.ReasoningEffort;
import com.openai.models.responses.EasyInputMessage;
import com.openai.models.responses.FunctionTool;
import com.openai.models.responses.Response;
import com.openai.models.responses.ResponseCreateParams;
import com.openai.models.responses.ResponseFunctionToolCall;
import com.openai.models.responses.ResponseInputItem;
import com.openai.models.responses.ResponseOutputItem;
import com.openai.models.responses.ResponseOutputMessage;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.openai.setup.OpenAiSetup;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A tool-using conversation on OpenAI's Responses API: ask, run the tools the model calls, send their results back,
 * until it answers. Used for the assistant and insights because current reasoning models (e.g. gpt-6.2-sol) can't
 * combine tools with reasoning on /v1/chat/completions, which is all Spring AI's chat model speaks.
 */
@Component
public class ResponsesAgent {

    static final int MAX_ROUNDS = 8;
    /** A whole answer, tool calls included, must finish within this; a stalled model can't hang a request. */
    static final Duration DEADLINE = Duration.ofSeconds(120);

    private final String apiKey;
    private final String model;
    private final ReasoningEffort effort;
    private final ObjectMapper json;
    private final ObjectProvider<ObservationRegistry> observations;
    private final ObjectProvider<MeterRegistry> meters;
    private volatile OpenAIClient client;

    public ResponsesAgent(
            @Value("${spring.ai.openai.api-key:}") String apiKey,
            @Value("${spring.ai.openai.chat.options.model:}") String model,
            @Value("${spring.ai.openai.chat.options.reasoning-effort:low}") String effort,
            ObjectMapper json, ObjectProvider<ObservationRegistry> observations, ObjectProvider<MeterRegistry> meters
    ) {
        this.apiKey = apiKey;
        this.model = model;
        this.effort = ReasoningEffort.of(effort);
        this.json = json;
        this.observations = observations;
        this.meters = meters;
    }

    /** One turn of a conversation: returns the model's final text after any tool calls. */
    public String run(String instructions, List<ResponseInputItem> input, List<ToolCallback> tools) {
        Map<String, ToolCallback> byName = tools.stream().collect(Collectors.toMap(t -> t.getToolDefinition().name(), Function.identity()));
        List<FunctionTool> functions = tools.stream().map(this::function).toList();

        long deadline = System.nanoTime() + DEADLINE.toNanos();
        Response response = client().responses().create(params(instructions, input, functions, null));
        for (int round = 0; round < MAX_ROUNDS; round++) {
            if (System.nanoTime() > deadline) throw new IllegalStateException("The assistant took too long to answer.");
            List<ResponseFunctionToolCall> calls = response.output().stream()
                    .map(ResponseOutputItem::functionCall).flatMap(Optional::stream).toList();
            if (calls.isEmpty()) return text(response);
            List<ResponseInputItem> results = new ArrayList<>();
            for (ResponseFunctionToolCall call : calls) {
                ToolCallback tool = byName.get(call.name());
                String output = tool == null ? "Error: no tool named " + call.name() : tool.call(call.arguments());
                results.add(ResponseInputItem.ofFunctionCallOutput(
                        ResponseInputItem.FunctionCallOutput.builder().callId(call.callId()).output(output).build()));
            }
            // The stored previous response carries the conversation, its reasoning and the calls; send only results.
            response = client().responses().create(params(instructions, results, functions, response.id()));
        }
        throw new IllegalStateException("The assistant kept looking things up without answering.");
    }

    public static ResponseInputItem message(String role, String text) {
        return ResponseInputItem.ofEasyInputMessage(EasyInputMessage.builder()
                .role("assistant".equals(role) ? EasyInputMessage.Role.ASSISTANT : EasyInputMessage.Role.USER)
                .content(text)
                .build());
    }

    private ResponseCreateParams params(String instructions, List<ResponseInputItem> input, List<FunctionTool> functions, String previous) {
        ResponseCreateParams.Builder b = ResponseCreateParams.builder()
                .model(model)
                .instructions(instructions)
                .input(ResponseCreateParams.Input.ofResponse(input))
                .reasoning(Reasoning.builder().effort(effort).build())
                .maxOutputTokens(4000L);
        functions.forEach(b::addTool);
        if (previous != null) b.previousResponseId(previous);
        return b.build();
    }

    @SuppressWarnings("unchecked")
    private FunctionTool function(ToolCallback tool) {
        Map<String, Object> schema = json.readValue(tool.getToolDefinition().inputSchema(), Map.class);
        FunctionTool.Parameters.Builder params = FunctionTool.Parameters.builder();
        schema.forEach((k, v) -> params.putAdditionalProperty(k, JsonValue.from(v)));
        return FunctionTool.builder()
                .name(tool.getToolDefinition().name())
                .description(tool.getToolDefinition().description())
                .parameters(params.build())
                .strict(false) // the MCP tools' schemas have optional fields, which strict mode doesn't allow
                .build();
    }

    private static String text(Response response) {
        return response.output().stream()
                .map(ResponseOutputItem::message).flatMap(Optional::stream)
                .flatMap(m -> m.content().stream())
                .map(ResponseOutputMessage.Content::outputText).flatMap(Optional::stream)
                .map(t -> t.text())
                .collect(Collectors.joining("\n"))
                .trim();
    }

    private OpenAIClient client() {
        OpenAIClient c = client;
        if (c == null) {
            synchronized (this) {
                if (client == null) {
                    client = OpenAiSetup.setupSyncClient(
                            null, apiKey, null, null, null, null, false, false, model,
                            Duration.ofSeconds(60), 1, null, Map.of(),
                            observations.getIfAvailable(() -> ObservationRegistry.NOOP), meters.getIfAvailable(), List.of());
                }
                c = client;
            }
        }
        return c;
    }
}
