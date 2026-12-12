package com.moksh.walletwizzard.service;

import com.moksh.walletwizzard.config.TenantContext;
import com.moksh.walletwizzard.dto.CreateAccountRequest;
import com.moksh.walletwizzard.enums.AccountSubType;
import com.moksh.walletwizzard.dto.CreateDebtRequest;
import com.moksh.walletwizzard.dto.DebtSummary;
import com.moksh.walletwizzard.dto.LineRequest;
import com.moksh.walletwizzard.dto.RecordTransactionRequest;
import com.moksh.walletwizzard.entity.Account;
import com.moksh.walletwizzard.entity.DebtRecord;
import com.moksh.walletwizzard.entity.Person;
import com.moksh.walletwizzard.entity.User;
import com.moksh.walletwizzard.enums.AccountType;
import com.moksh.walletwizzard.enums.DebtDirection;
import com.moksh.walletwizzard.enums.EntrySide;
import com.moksh.walletwizzard.enums.EntryType;
import com.moksh.walletwizzard.exception.ResourceNotFoundException;
import com.moksh.walletwizzard.repository.DebtRecordRepository;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@Validated
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class DebtService {

    private final DebtRecordRepository debtRecordRepository;
    private final PersonService personService;
    private final AccountService accountService;
    private final AccountingService accountingService;
    private final EntityManager entityManager;

    @Transactional
    public DebtRecord createDebt(@Valid CreateDebtRequest request) {
        Person person = personService.getById(request.personId());

        AccountType debtAccountType = request.direction() == DebtDirection.LENT
                ? AccountType.ASSET : AccountType.LIABILITY;
        String prefix = request.direction() == DebtDirection.LENT ? "Receivable" : "Payable";
        String accountName = prefix + " — " + person.getName();

        AccountSubType debtSubType = request.direction() == DebtDirection.LENT
                ? AccountSubType.RECEIVABLE : AccountSubType.OTHER_LIABILITY;

        Account debtAccount = accountService.findOrCreateAccount(
                new CreateAccountRequest(accountName, debtAccountType, debtSubType, null,
                        "Auto-created for " + request.direction().name().toLowerCase()
                        + " to " + person.getName()));

        LocalDate entryDate = request.date() != null ? request.date() : LocalDate.now();
        // "Lent to Kabir — laptop repair": who first, so transaction lists can show the person.
        String who = request.direction() == DebtDirection.LENT
                ? "Lent to " + person.getName()
                : "Borrowed from " + person.getName();
        String description = request.description() != null && !request.description().isBlank()
                ? who + " — " + request.description().trim()
                : who;

        // Against Opening Balance Equity it's an existing IOU being brought into the books, not money moving.
        boolean opening = accountService.getById(request.bankAccountId()).getType() == AccountType.EQUITY;
        accountingService.record(new RecordTransactionRequest(
                entryDate, opening ? "Opening balance — " + who : description,
                opening ? EntryType.OPENING_BALANCE : EntryType.TRANSFER, null,
                buildDebtLines(request, debtAccount.getId()), null));

        User userRef = entityManager.getReference(User.class, TenantContext.getCurrentUser());
        DebtRecord record = DebtRecord.builder()
                .user(userRef)
                .person(person)
                .account(debtAccount)
                .direction(request.direction())
                .originalAmount(request.amount())
                .description(description)
                .dueDate(request.dueDate())
                .build();

        log.info("Recording debt {} {} with {}", request.direction(), person.getName(), request.amount());
        return debtRecordRepository.save(record);
    }

    public List<DebtSummary> listDebts(DebtDirection direction, UUID personId) {
        List<DebtRecord> records;
        if (personId != null) {
            records = debtRecordRepository.findByPersonWithDetails(personId);
        } else if (direction != null) {
            records = debtRecordRepository.findByDirectionWithDetails(direction);
        } else {
            records = debtRecordRepository.findAllWithDetails();
        }

        // batch-fetch all balances in one query to avoid N+1
        List<UUID> accountIds = records.stream().map(r -> r.getAccount().getId()).toList();
        Map<UUID, BigDecimal> balances = accountService.getBalancesForAccounts(accountIds);

        Map<UUID, BigDecimal> outstanding = outstandingPerDebt(records, balances);
        return records.stream().map(r -> toSummary(r, outstanding)).toList();
    }

    /**
     * Several IOUs with one person share one receivable/payable account, so the account balance has to be
     * shared out between them: repayments clear the oldest IOU first, and what's left sits on the newest.
     * Each IOU never shows more than its original amount, and they add up to the account balance.
     */
    public static Map<UUID, BigDecimal> outstandingPerDebt(List<DebtRecord> records, Map<UUID, BigDecimal> accountBalances) {
        Map<UUID, BigDecimal> out = new java.util.HashMap<>();
        records.stream()
                .collect(java.util.stream.Collectors.groupingBy(r -> r.getAccount().getId()))
                .forEach((accountId, group) -> {
                    BigDecimal remaining = accountBalances.getOrDefault(accountId, BigDecimal.ZERO).max(BigDecimal.ZERO);
                    List<DebtRecord> newestFirst = group.stream()
                            .sorted(java.util.Comparator.comparing(DebtRecord::getCreatedAt).reversed())
                            .toList();
                    for (DebtRecord r : newestFirst) {
                        BigDecimal share = remaining.min(r.getOriginalAmount());
                        out.put(r.getId(), share);
                        remaining = remaining.subtract(share);
                    }
                    if (remaining.signum() > 0) out.merge(newestFirst.get(0).getId(), remaining, BigDecimal::add);
                });
        return out;
    }

    @Transactional
    public DebtSummary settleDebt(UUID debtId, UUID bankAccountId, BigDecimal amount, LocalDate date) {
        DebtRecord record = debtRecordRepository.findByIdWithDetails(debtId)
                .orElseThrow(() -> new ResourceNotFoundException("Debt record", debtId));

        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new com.moksh.walletwizzard.exception.InvalidInputException(
                    "Settlement amount must be greater than zero.");
        }

        LocalDate settleDate = date != null ? date : LocalDate.now();
        UUID debtAccountId = record.getAccount().getId();

        List<LineRequest> lines;
        if (record.getDirection() == DebtDirection.LENT) {
            // You lent money → receiving repayment: bank ↑, receivable ↓
            lines = List.of(
                    new LineRequest(bankAccountId, amount, EntrySide.DEBIT, "Repayment received"),
                    new LineRequest(debtAccountId, amount, EntrySide.CREDIT, "Receivable reduced")
            );
        } else {
            // You borrowed money → making repayment: payable ↓, bank ↓
            lines = List.of(
                    new LineRequest(debtAccountId, amount, EntrySide.DEBIT, "Payable reduced"),
                    new LineRequest(bankAccountId, amount, EntrySide.CREDIT, "Repayment made")
            );
        }

        // Use null referenceId so the same debt can be partially settled multiple times.
        // The old behaviour (using record.getId()) blocked any second settlement call.
        accountingService.record(new RecordTransactionRequest(
                settleDate,
                "Debt settlement — " + record.getPerson().getName(),
                EntryType.DEBT_SETTLEMENT,
                null,
                lines, null
        ));

        log.info("Settled {}  debt {} amount={}", record.getDirection(), debtId, amount);
        return getDebtSummary(debtId);
    }

    public DebtSummary getDebtSummary(UUID debtId) {
        DebtRecord record = debtRecordRepository.findById(debtId)
                .orElseThrow(() -> new ResourceNotFoundException("Debt record", debtId));
        UUID accountId = record.getAccount().getId();
        // Share the account's balance with this person's other IOUs on it.
        List<DebtRecord> siblings = debtRecordRepository.findByPersonWithDetails(record.getPerson().getId()).stream()
                .filter(r -> r.getAccount().getId().equals(accountId))
                .toList();
        return toSummary(record, outstandingPerDebt(siblings, Map.of(accountId, accountService.getBalance(accountId))));
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private List<LineRequest> buildDebtLines(CreateDebtRequest request, UUID debtAccountId) {
        if (request.direction() == DebtDirection.LENT) {
            return List.of(
                    new LineRequest(debtAccountId, request.amount(), EntrySide.DEBIT, "Receivable created"),
                    new LineRequest(request.bankAccountId(), request.amount(), EntrySide.CREDIT, null)
            );
        } else {
            return List.of(
                    new LineRequest(request.bankAccountId(), request.amount(), EntrySide.DEBIT, null),
                    new LineRequest(debtAccountId, request.amount(), EntrySide.CREDIT, "Payable created")
            );
        }
    }

    private DebtSummary toSummary(DebtRecord record, Map<UUID, BigDecimal> outstanding) {
        BigDecimal balance = outstanding.getOrDefault(record.getId(), BigDecimal.ZERO);
        return new DebtSummary(
                record.getId(),
                record.getPerson().getId(),
                record.getPerson().getName(),
                record.getDirection(),
                record.getOriginalAmount(),
                balance,
                record.getDueDate(),
                record.getDescription()
        );
    }
}
