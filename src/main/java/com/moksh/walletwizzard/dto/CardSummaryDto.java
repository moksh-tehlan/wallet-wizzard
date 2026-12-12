package com.moksh.walletwizzard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A credit card as a person thinks about it: what the current bill is and when it's due,
 * what's been spent since the statement, and how much of the limit is left.
 */
public record CardSummaryDto(
        UUID id,
        String name,
        /** Everything owed right now (billed + unbilled). */
        BigDecimal outstanding,
        /** Owed on the last statement minus payments made since; 0 when paid. */
        BigDecimal billAmount,
        /** Spent since the last statement (goes on the next bill). */
        BigDecimal unbilledSpend,
        LocalDate lastStatementDate,
        LocalDate dueDate,
        boolean overdue,
        BigDecimal creditLimit,
        BigDecimal availableCredit,
        Double utilizationPercent,
        Integer statementDay,
        Integer dueDay,
        String notes
) {}
