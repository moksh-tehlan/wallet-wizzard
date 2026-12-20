package com.moksh.walletwizzard.ai;

import com.moksh.walletwizzard.ai.AiDtos.ChatReply;
import com.moksh.walletwizzard.ai.AiDtos.ChatRequest;
import com.moksh.walletwizzard.config.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The assistant's answer as server-sent events, so the app can show it as it's written:
 * {@code status} {label} while it looks things up, {@code delta} {text} pieces of the answer,
 * then {@code done} (the {@link ChatReply}) or {@code error} {detail}.
 * If the app goes away (e.g. the person taps Stop), the answer is abandoned so no more tokens are spent on it.
 */
@Slf4j
@Component
public class AiChatStream {

    static final long TIMEOUT_MS = 150_000;

    private final AiService ai;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    public AiChatStream(AiService ai) {
        this.ai = ai;
    }

    public SseEmitter start(UUID user, ChatRequest request) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        workers.submit(() -> {
            TenantContext.setCurrentUser(user);
            Sender send = new Sender(emitter);
            try {
                ChatReply reply = ai.chat(user, request.summary(), request.messages(), new ResponsesAgent.Listener() {
                    @Override public void onTool(String toolName) {
                        if (!"more_tools".equals(toolName)) send.event("status", Map.of("label", label(toolName))); // loading tools isn't news
                    }
                    @Override public void onText(String delta) { send.event("delta", Map.of("text", delta)); }
                });
                send.event("done", reply);
                emitter.complete();
            } catch (Gone e) {
                emitter.complete(); // the app left; nothing to tell it
            } catch (ResponseStatusException e) {
                send.finalError(e.getReason());
            } catch (RuntimeException e) {
                log.warn("Assistant stream failed: {}", e.toString());
                send.finalError("The AI service didn't answer. Try again in a moment.");
            } finally {
                TenantContext.clear();
            }
        });
        return emitter;
    }

    /** What the person sees while a tool runs ("Checking your cards…"), from the tool's name. */
    static String label(String tool) {
        String t = tool.toLowerCase();
        if (t.contains("card")) return "Checking your cards…";
        if (t.contains("loan") || t.contains("emi") || t.contains("installment")) return "Looking at your loans…";
        if (t.contains("debt") || t.contains("iou") || t.contains("person") || t.contains("people")) return "Checking who owes what…";
        if (t.contains("budget")) return "Checking your budgets…";
        if (t.contains("subscription") || t.contains("recurring") || t.contains("upcoming")) return "Checking upcoming payments…";
        if (t.contains("invest")) return "Looking at your investments…";
        if (t.contains("group") || t.contains("split")) return "Checking your split groups…";
        if (t.contains("transaction") || t.contains("spend") || t.contains("expense") || t.contains("categor")) return "Going through your transactions…";
        if (t.contains("trend") || t.contains("history") || t.contains("average") || t.contains("projection") || t.contains("health")) return "Looking at your trends…";
        if (t.contains("report") || t.contains("cash") || t.contains("net") || t.contains("summary")) return "Adding up the numbers…";
        return "Looking at your accounts…";
    }

    /** Thrown out of the model's stream once the app has disconnected, to stop the work. */
    static final class Gone extends RuntimeException {
        Gone(Throwable cause) { super("client went away", cause, false, false); }
    }

    private record Sender(SseEmitter emitter) {
        void event(String name, Object data) {
            try {
                emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                throw new Gone(e);
            }
        }

        void finalError(String detail) {
            try {
                event("error", Map.of("detail", detail == null ? "Something went wrong." : detail));
                emitter.complete();
            } catch (Gone ignored) {
                emitter.complete();
            }
        }
    }
}
