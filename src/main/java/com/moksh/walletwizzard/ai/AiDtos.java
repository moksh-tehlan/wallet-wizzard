package com.moksh.walletwizzard.ai;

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

    public record ChatRequest(@NotEmpty @Size(max = 40) List<@Valid ChatTurn> messages) {}

    public record ChatReply(String reply) {}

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
    public record CategoryGuess(String key, String categoryId) {}

    public record CategoryGuesses(List<CategoryGuess> guesses) {}

    public record Insights(String month, List<String> points) {}
}
