package com.moksh.walletwizzard.reporting.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record LiquidNetWorthDto(
        LocalDate asOfDate,
        BigDecimal cashAndBanks,
        BigDecimal receivables,
        BigDecimal participantReceivables,
        BigDecimal investments,
        BigDecimal creditCardDebt,
        BigDecimal otherLiabilities,
        /** EMIs on borrowed loans that have fallen due and aren't paid: the only part of a loan that's short-term. */
        BigDecimal emisDue,
        BigDecimal liquidNetWorth
) {
    public static LiquidNetWorthDto of(LocalDate date,
                                       BigDecimal cashAndBanks,
                                       BigDecimal receivables,
                                       BigDecimal participantReceivables,
                                       BigDecimal investments,
                                       BigDecimal creditCardDebt,
                                       BigDecimal otherLiabilities,
                                       BigDecimal emisDue) {
        BigDecimal liquidNetWorth = cashAndBanks
                .add(receivables)
                .add(participantReceivables)
                .add(investments)
                .subtract(creditCardDebt)
                .subtract(otherLiabilities)
                .subtract(emisDue);
        return new LiquidNetWorthDto(date, cashAndBanks, receivables, participantReceivables,
                investments, creditCardDebt, otherLiabilities, emisDue, liquidNetWorth);
    }
}
