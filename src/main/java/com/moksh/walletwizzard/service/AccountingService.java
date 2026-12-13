package com.moksh.walletwizzard.service;

import com.moksh.walletwizzard.config.TenantContext;
import com.moksh.walletwizzard.dto.LineRequest;
import com.moksh.walletwizzard.dto.RecordTransactionRequest;
import com.moksh.walletwizzard.dto.TransactionFilter;
import com.moksh.walletwizzard.dto.UpdateTransactionRequest;
import com.moksh.walletwizzard.enums.AccountSubType;
import com.moksh.walletwizzard.entity.Account;
import com.moksh.walletwizzard.entity.JournalEntry;
import com.moksh.walletwizzard.entity.JournalEntryLine;
import com.moksh.walletwizzard.entity.User;
import com.moksh.walletwizzard.enums.EntryType;
import com.moksh.walletwizzard.exception.InvalidInputException;
import com.moksh.walletwizzard.enums.EntrySide;
import com.moksh.walletwizzard.exception.DuplicateReferenceException;
import com.moksh.walletwizzard.exception.ResourceNotFoundException;
import com.moksh.walletwizzard.exception.UnbalancedEntryException;
import com.moksh.walletwizzard.repository.JournalEntryRepository;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@Validated
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class AccountingService {

    private final JournalEntryRepository journalEntryRepository;
    private final EntityManager entityManager;

    @Transactional
    public JournalEntry record(@Valid RecordTransactionRequest request) {
        validateBalance(request.lines());

        if (request.referenceId() != null
                && journalEntryRepository.existsByReferenceIdAndEntryType(request.referenceId(), request.entryType())) {
            throw new DuplicateReferenceException(request.referenceId());
        }

        User userRef = entityManager.getReference(User.class, TenantContext.getCurrentUser());

        JournalEntry entry = JournalEntry.builder()
                .user(userRef)
                .date(request.date())
                .description(request.description())
                .merchant(request.merchant())
                .entryType(request.entryType())
                .referenceId(request.referenceId())
                .build();

        List<JournalEntryLine> lines = request.lines().stream()
                .map(l -> buildLine(l, entry, userRef))
                .toList();

        entry.getLines().addAll(lines);

        log.info("Recording {} journal entry '{}' with {} lines", request.entryType(), request.description(), lines.size());
        return journalEntryRepository.save(entry);
    }

    public JournalEntry getById(UUID id) {
        return journalEntryRepository.findByIdWithLines(id)
                .orElseThrow(() -> new ResourceNotFoundException("Journal entry", id));
    }

    // Open-ended date filters use these bounds instead of null: PostgreSQL can't infer the type of a
    // null bind parameter in "(:from IS NULL OR ...)" and fails with "could not determine data type".
    private static final LocalDate MIN_DATE = LocalDate.of(1900, 1, 1);
    private static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

    public List<JournalEntry> getTransactions(TransactionFilter filter) {
        var pageable = PageRequest.of(filter.offset() / filter.limit(), filter.limit());
        LocalDate from = filter.from() != null ? filter.from() : MIN_DATE;
        LocalDate to = filter.to() != null ? filter.to() : MAX_DATE;
        if (filter.accountId() != null) {
            return journalEntryRepository.findByAccountWithLines(filter.accountId(), from, to, pageable);
        }
        if (filter.entryType() != null) {
            return journalEntryRepository.findByFiltersAndTypeWithLines(from, to, filter.entryType(), pageable);
        }
        return journalEntryRepository.findByFiltersWithLines(from, to, pageable);
    }

    public List<JournalEntry> getByReference(UUID referenceId) {
        return journalEntryRepository.findByReferenceIdWithLines(referenceId);
    }

    @Transactional
    public JournalEntry voidEntry(UUID entryId) {
        JournalEntry original = getById(entryId);
        // The reversal links back to the original via referenceId, so clients can pair them
        // and a second void is rejected instead of double-reversing the balances.
        if (original.getEntryType() == EntryType.ADJUSTMENT && original.getDescription().startsWith("VOID — ")) {
            throw new InvalidInputException("This entry is itself a void reversal and can't be voided.");
        }
        if (journalEntryRepository.existsByReferenceIdAndEntryType(entryId, EntryType.ADJUSTMENT)) {
            throw new InvalidInputException("This transaction has already been voided.");
        }
        List<LineRequest> reversed = original.getLines().stream()
                .map(l -> new LineRequest(
                        l.getAccount().getId(),
                        l.getAmount(),
                        l.getSide() == EntrySide.DEBIT ? EntrySide.CREDIT : EntrySide.DEBIT,
                        l.getMemo() != null ? "Void: " + l.getMemo() : null))
                .toList();
        log.info("Voiding journal entry '{}' ({})", original.getDescription(), entryId);
        return record(new RecordTransactionRequest(
                LocalDate.now(),
                "VOID — " + original.getDescription(),
                EntryType.ADJUSTMENT,
                entryId,
                reversed, null));
    }

    /** Accounts a plain transaction moves money between; anything else belongs to a loan, IOU or opening balance. */
    private static final Set<AccountSubType> PLAIN_ACCOUNTS = Set.of(
            AccountSubType.BANK_ACCOUNT, AccountSubType.CASH_AND_WALLET, AccountSubType.CREDIT_CARD,
            AccountSubType.EXPENSE_ACCOUNT, AccountSubType.INCOME_ACCOUNT);

    /**
     * Edits a transaction in place. Date, description and merchant always; the lines (amount, category,
     * accounts) only for a plain expense/income/transfer, so loans, IOUs and group splits can't drift
     * from the records that point at them.
     */
    @Transactional
    public JournalEntry update(UUID entryId, @Valid UpdateTransactionRequest request) {
        JournalEntry entry = getById(entryId);
        if (isVoidReversal(entry)) {
            throw new InvalidInputException("A void reversal can't be edited.");
        }
        entry.setDate(request.date());
        entry.setDescription(request.description().trim());
        entry.setMerchant(request.merchant() == null || request.merchant().isBlank() ? null : request.merchant().trim());

        if (request.lines() != null && !sameLines(entry, request)) {
            String reason = moneyLockedReason(entry);
            if (reason != null) throw new InvalidInputException(reason);
            validateBalance(request.lines());
            if (request.lines().size() != 2) {
                throw new InvalidInputException("A simple transaction has exactly two lines.");
            }
            for (LineRequest l : request.lines()) {
                Account account = entityManager.find(Account.class, l.accountId());
                if (account == null) throw new ResourceNotFoundException("Account", l.accountId());
                if (!PLAIN_ACCOUNTS.contains(account.getSubType())) {
                    throw new InvalidInputException("'" + account.getName() + "' can't be used here; use the loan or IOU screens instead.");
                }
            }
            User userRef = entityManager.getReference(User.class, TenantContext.getCurrentUser());
            entry.getLines().clear();
            entityManager.flush(); // delete the old lines before inserting their replacements
            request.lines().forEach(l -> entry.getLines().add(buildLine(l, entry, userRef)));
        }
        log.info("Updated journal entry '{}' ({})", entry.getDescription(), entryId);
        return journalEntryRepository.save(entry);
    }

    /** Why the amount/accounts of this entry can't change, or null if they can. */
    private String moneyLockedReason(JournalEntry entry) {
        EntryType type = entry.getEntryType();
        if (type != EntryType.EXPENSE && type != EntryType.INCOME && type != EntryType.TRANSFER) {
            return "Only the description and date of this kind of entry can be edited.";
        }
        if (entry.getLines().size() != 2
                || entry.getLines().stream().anyMatch(l -> !PLAIN_ACCOUNTS.contains(l.getAccount().getSubType()))) {
            return "This entry belongs to a loan, IOU or opening balance; only its description and date can be edited.";
        }
        if (journalEntryRepository.existsByReferenceIdAndEntryType(entry.getId(), EntryType.ADJUSTMENT)) {
            return "This transaction was voided; its amount can't be edited.";
        }
        Number links = (Number) entityManager.createNativeQuery("""
                SELECT (SELECT count(*) FROM loan_installments WHERE journal_entry_id = :id)
                     + (SELECT count(*) FROM group_expenses WHERE journal_entry_id = :id)
                """).setParameter("id", entry.getId()).getSingleResult();
        if (links.longValue() > 0) {
            return "This entry is part of a loan EMI or a group expense; edit it there.";
        }
        return null;
    }

    /** True when the requested lines are the ones already recorded (so a text-only edit never trips the money rules). */
    private static boolean sameLines(JournalEntry entry, UpdateTransactionRequest request) {
        if (entry.getLines().size() != request.lines().size()) return false;
        return request.lines().stream().allMatch(r -> entry.getLines().stream().anyMatch(l ->
                l.getAccount().getId().equals(r.accountId()) && l.getSide() == r.side() && l.getAmount().compareTo(r.amount()) == 0));
    }

    private static boolean isVoidReversal(JournalEntry e) {
        return e.getEntryType() == EntryType.ADJUSTMENT && e.getDescription().startsWith("VOID — ");
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private void validateBalance(List<LineRequest> lines) {
        if (lines.size() < 2) {
            throw new IllegalArgumentException(
                    "A journal entry must have at least 2 lines (one DEBIT and one CREDIT).");
        }

        BigDecimal totalDebit = lines.stream()
                .filter(l -> l.side() == EntrySide.DEBIT)
                .map(LineRequest::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCredit = lines.stream()
                .filter(l -> l.side() == EntrySide.CREDIT)
                .map(LineRequest::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalDebit.compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException("Entry must have at least one DEBIT line.");
        }
        if (totalCredit.compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException("Entry must have at least one CREDIT line.");
        }
        if (totalDebit.compareTo(totalCredit) != 0) {
            throw new UnbalancedEntryException(totalDebit, totalCredit);
        }
    }

    private JournalEntryLine buildLine(LineRequest request, JournalEntry entry, User userRef) {
        Account accountRef = entityManager.getReference(Account.class, request.accountId());
        return JournalEntryLine.builder()
                .user(userRef)
                .journalEntry(entry)
                .account(accountRef)
                .amount(request.amount())
                .side(request.side())
                .memo(request.memo())
                .build();
    }
}
