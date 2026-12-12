package com.moksh.walletwizzard.dto;

import com.moksh.walletwizzard.entity.Subscription;
import com.moksh.walletwizzard.enums.BillingCycle;
import com.moksh.walletwizzard.enums.RecurringSide;
import com.moksh.walletwizzard.enums.ScheduleType;
import com.moksh.walletwizzard.enums.SubscriptionStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** API view of a {@link Subscription}; same JSON shape as the entity. */
public record SubscriptionDto(
        UUID id,
        String name,
        BigDecimal amount,
        BillingCycle billingCycle,
        LocalDate nextBillingDate,
        AccountDto paymentAccount,
        AccountDto categoryAccount,
        RecurringSide side,
        ScheduleType scheduleType,
        SubscriptionStatus status,
        String notes,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
    public static SubscriptionDto from(Subscription s) {
        return new SubscriptionDto(
                s.getId(), s.getName(), s.getAmount(), s.getBillingCycle(), s.getNextBillingDate(),
                AccountDto.from(s.getPaymentAccount()), AccountDto.from(s.getCategoryAccount()), s.getSide(),
                s.getScheduleType(), s.getStatus(), s.getNotes(), s.getVersion(), s.getCreatedAt(), s.getUpdatedAt());
    }
}
