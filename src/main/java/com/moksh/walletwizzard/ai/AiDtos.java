package com.moksh.walletwizzard.ai;

import java.util.UUID;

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

    /**
     * A bank transaction plus what the user typed about it ("cigarette from panwari", "paid back himanshu").
     * Amount, direction, account and date come from the bank SMS and are never changed.
     */
    public record ResolveRequest(
            @NotBlank @Size(max = 300) String text,
            @NotNull BigDecimal amount,
            @NotNull @jakarta.validation.constraints.Pattern(regexp = "DEBIT|CREDIT") String direction,
            UUID accountId,
            @Size(max = 120) String payee) {}

    /**
     * What to record. action: EXPENSE | INCOME | TRANSFER | SETTLE_IOU | NEW_IOU | UNKNOWN.
     * TRANSFER: otherAccountId is where the money went (DEBIT) or came from (CREDIT).
     * SETTLE_IOU: debtId. NEW_IOU: personId, or personName for someone new. UNKNOWN: reason, and when the note
     * could mean a few things (lent? paid for something? a gift?), choices: up to 3 clear notes to pick from.
     */
    public record Resolution(String action, String title, String categoryId, String otherAccountId,
                             String debtId, String personId, String personName, String reason, List<String> choices) {
        public Resolution(String action, String title, String categoryId, String otherAccountId,
                          String debtId, String personId, String personName, String reason) {
            this(action, title, categoryId, otherAccountId, debtId, personId, personName, reason, null);
        }
        static Resolution unknown(String reason) { return unknown(reason, null); }
        static Resolution unknown(String reason, List<String> choices) {
            return new Resolution("UNKNOWN", null, null, null, null, null, null, reason, choices);
        }

        /** The model's suggestions, tidied: at most 3, short, distinct, none empty. */
        static List<String> cleanChoices(List<String> raw) {
            if (raw == null) return null;
            List<String> out = raw.stream().filter(java.util.Objects::nonNull).map(String::trim)
                    .filter(c -> !c.isEmpty() && c.length() <= 60).distinct().limit(3).toList();
            return out.isEmpty() ? null : out;
        }
    }

    public record Profile(@Size(max = AiProfileStore.MAX_ABOUT) String about) {}

    public record CategoryGuesses(List<CategoryGuess> guesses) {}

    public record Insights(String month, List<String> points) {}
}
