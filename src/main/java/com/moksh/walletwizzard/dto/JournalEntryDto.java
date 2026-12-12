package com.moksh.walletwizzard.dto;

import com.moksh.walletwizzard.entity.JournalEntry;
import com.moksh.walletwizzard.entity.JournalEntryLine;
import com.moksh.walletwizzard.enums.EntrySide;
import com.moksh.walletwizzard.enums.EntryType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** API view of a {@link JournalEntry} with its lines; same JSON shape as the entity. */
public record JournalEntryDto(
        UUID id,
        LocalDate date,
        String description,
        String merchant,
        EntryType entryType,
        UUID referenceId,
        Long version,
        List<Line> lines,
        Instant createdAt,
        Instant updatedAt
) {
    public record Line(UUID id, AccountDto account, BigDecimal amount, EntrySide side, String memo) {
        public static Line from(JournalEntryLine l) {
            return new Line(l.getId(), AccountDto.from(l.getAccount()), l.getAmount(), l.getSide(), l.getMemo());
        }
    }

    public static JournalEntryDto from(JournalEntry e) {
        return new JournalEntryDto(
                e.getId(), e.getDate(), e.getDescription(), e.getMerchant(), e.getEntryType(), e.getReferenceId(),
                e.getVersion(), e.getLines().stream().map(Line::from).toList(), e.getCreatedAt(), e.getUpdatedAt());
    }
}
