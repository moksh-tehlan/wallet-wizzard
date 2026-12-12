package com.moksh.walletwizzard.dto;

import java.math.BigDecimal;
import com.moksh.walletwizzard.entity.Account;
import com.moksh.walletwizzard.enums.AccountSubType;
import com.moksh.walletwizzard.enums.AccountType;
import com.moksh.walletwizzard.enums.NormalBalance;

import java.time.Instant;
import java.util.UUID;

/**
 * API view of an {@link Account}. Same JSON shape the entity used to serialize to,
 * but built while the transaction is open so no lazy proxy reaches Jackson.
 */
public record AccountDto(
        UUID id,
        String name,
        AccountType type,
        NormalBalance normalBalance,
        AccountSubType subType,
        String notes,
        Long version,
        boolean active,
        boolean system,
        BigDecimal creditLimit,
        Integer statementDay,
        Integer dueDay,
        Instant createdAt,
        Instant updatedAt
) {
    public static AccountDto from(Account a) {
        if (a == null) return null;
        return new AccountDto(
                a.getId(), a.getName(), a.getType(), a.getNormalBalance(), a.getSubType(), a.getNotes(),
                a.getVersion(), a.isActive(), a.isSystem(), a.getCreditLimit(), a.getStatementDay(), a.getDueDay(),
                a.getCreatedAt(), a.getUpdatedAt());
    }
}
