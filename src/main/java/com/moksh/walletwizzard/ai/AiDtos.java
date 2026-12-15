package com.moksh.walletwizzard.ai;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** Request and response shapes for /api/ai. */
public final class AiDtos {
    private AiDtos() {}

    public record AiStatus(boolean enabled, String model) {}

    public record ChatTurn(@Pattern(regexp = "user|assistant") String role, @NotBlank @Size(max = 4000) String content) {}

    /**
     * summary: what the server folded earlier turns into (null at the start). messages: the turns since then.
     * The server keeps this short by folding, so a conversation can go on indefinitely.
     */
    public record ChatRequest(@Size(max = 12000) String summary, @NotEmpty @Size(max = 60) List<@Valid ChatTurn> messages) {}

    /** summarized: how many of the request's oldest messages are now inside summary (0 = none folded). */
    public record ChatReply(String reply, String summary, int summarized) {}

    public record ParseRequest(@NotBlank @Size(max = 500) String text) {}

    /**
     * A transaction filled in from a sentence, for the user to check before saving. Ids are only ever ones that
     * exist in the account (unknown ones are dropped); anything the text didn't say is null.
     */
    public record TransactionDraft(
            String type,          // EXPENSE | INCOME | TRANSFER
            BigDecimal amount,
            String description,
            String merchant,
            String categoryId,    // expense/income category
            String accountId,     // paid from / received into / transfer source
            String toAccountId,   // transfer destination
            String date           // YYYY-MM-DD
    ) {}

    public record Payee(@NotBlank String key, @NotBlank @Size(max = 120) String name, String kind, BigDecimal amount) {}

    public record CategorizeRequest(@NotEmpty @Size(max = 50) List<@Valid Payee> payees) {}

    /** categoryId null = a person or unclear: left for the user to choose. */
    /** title: what the payment was for, in the user's words where their past labels show it ("Cigarettes"). */
    public record CategoryGuess(String key, String categoryId, String title) {}

    /** A reminder to someone who owes the user: [since] is when the oldest amount was lent (optional). */
    public record NudgeRequest(@NotBlank @Size(max = 80) String name, @NotNull BigDecimal amount, LocalDate since, @Size(max = 200) String note) {}

    public record Nudge(String message) {}

    public record Profile(@Size(max = AiProfileStore.MAX_ABOUT) String about) {}

    public record CategoryGuesses(List<CategoryGuess> guesses) {}

    public record Insights(String month, List<String> points) {}
}
