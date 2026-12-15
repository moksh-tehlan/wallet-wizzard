package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.UpdateTransactionRequest;
import com.moksh.walletwizzard.dto.JournalEntryDto;
import com.moksh.walletwizzard.dto.RecordTransactionRequest;
import com.moksh.walletwizzard.dto.TransactionFilter;
import com.moksh.walletwizzard.entity.JournalEntry;
import com.moksh.walletwizzard.enums.EntryType;
import com.moksh.walletwizzard.service.AccountingService;
import com.moksh.walletwizzard.service.TransactionSearchService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final AccountingService accountingService;
    private final TransactionSearchService transactionSearch;

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping
    public ResponseEntity<JournalEntryDto> record(@Valid @RequestBody RecordTransactionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(JournalEntryDto.from(accountingService.record(request)));
    }

    @GetMapping
    public List<JournalEntry> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) EntryType entryType,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        return accountingService.getTransactions(new TransactionFilter(accountId, from, to, entryType, limit, offset));
    }

    /**
     * Search with filters, paged by cursor: pass the previous page's nextCursor to get the next one.
     * kind = SPENT | RECEIVED | TRANSFER; voided entries and their reversals are left out.
     * count/spent/received cover every match (only computed for the first page).
     */
    @GetMapping("/search")
    public TransactionSearchService.Page search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) TransactionSearchService.Kind kind,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "30") int limit) {
        return transactionSearch.search(new TransactionSearchService.Search(
                q, kind, null, accountId, categoryId, from, to, minAmount, maxAmount, true, cursor, 0, Math.min(limit, 100)), cursor == null);
    }

    @GetMapping("/{id}")
    public JournalEntry get(@PathVariable UUID id) {
        return accountingService.getById(id);
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PatchMapping("/{id}")
    public JournalEntryDto update(@PathVariable UUID id, @Valid @RequestBody UpdateTransactionRequest request) {
        return JournalEntryDto.from(accountingService.update(id, request));
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping("/{id}/void")
    public JournalEntryDto voidEntry(@PathVariable UUID id) {
        return JournalEntryDto.from(accountingService.voidEntry(id));
    }
}
