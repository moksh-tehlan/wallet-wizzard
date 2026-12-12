package com.moksh.walletwizzard.dto;

import com.moksh.walletwizzard.entity.Investment;
import com.moksh.walletwizzard.enums.InvestmentType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** API view of an {@link Investment}; same JSON shape as the entity. */
public record InvestmentDto(
        UUID id,
        AccountDto account,
        InvestmentType type,
        String name,
        BigDecimal investedAmount,
        BigDecimal currentValue,
        BigDecimal units,
        String schemeCode,
        BigDecimal interestRate,
        BigDecimal monthlyContribution,
        LocalDate startDate,
        LocalDate maturityDate,
        LocalDate lastRefreshedAt,
        String notes,
        AccountDto defaultBankAccount,
        LocalDate nextContributionDate,
        LocalDate closedAt,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
    public static InvestmentDto from(Investment i) {
        return new InvestmentDto(
                i.getId(), AccountDto.from(i.getAccount()), i.getType(), i.getName(), i.getInvestedAmount(),
                i.getCurrentValue(), i.getUnits(), i.getSchemeCode(), i.getInterestRate(), i.getMonthlyContribution(),
                i.getStartDate(), i.getMaturityDate(), i.getLastRefreshedAt(), i.getNotes(),
                AccountDto.from(i.getDefaultBankAccount()), i.getNextContributionDate(), i.getClosedAt(), i.getVersion(),
                i.getCreatedAt(), i.getUpdatedAt());
    }
}
