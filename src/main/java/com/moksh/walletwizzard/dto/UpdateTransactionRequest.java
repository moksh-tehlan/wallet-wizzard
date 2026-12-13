package com.moksh.walletwizzard.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;
import java.util.List;

/**
 * Edit a recorded transaction. Date, description and merchant can always change. {@code lines} (amount,
 * category, accounts) is optional and only accepted for a plain expense/income/transfer between your
 * own accounts and categories; leave it null to keep the money side as it is.
 */
public record UpdateTransactionRequest(
        @NotNull LocalDate date,
        @NotBlank String description,
        String merchant,
        List<@Valid LineRequest> lines
) {}
