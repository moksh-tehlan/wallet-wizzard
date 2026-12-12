package com.moksh.walletwizzard.service;

import com.moksh.walletwizzard.dto.CardSummaryDto;
import com.moksh.walletwizzard.entity.Account;
import com.moksh.walletwizzard.enums.AccountSubType;
import com.moksh.walletwizzard.enums.AccountType;
import com.moksh.walletwizzard.exception.InvalidInputException;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Credit-card view on top of the ledger: billing cycle, bill, unbilled spend, limit. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CardService {

    private final AccountService accountService;
    private final EntityManager em;

    public List<CardSummaryDto> listCards() {
        return accountService.listAccounts(AccountType.LIABILITY).stream()
                .filter(a -> a.getSubType() == AccountSubType.CREDIT_CARD && a.isActive())
                .sorted(Comparator.comparing(Account::getName))
                .map(this::summarize)
                .toList();
    }

    public CardSummaryDto getCard(UUID id) {
        return summarize(requireCard(id));
    }

    @Transactional
    public CardSummaryDto updateCardDetails(UUID id, BigDecimal creditLimit, Integer statementDay, Integer dueDay) {
        Account card = requireCard(id);
        if (creditLimit != null && creditLimit.signum() < 0) throw new InvalidInputException("Credit limit can't be negative.");
        if (statementDay != null && (statementDay < 1 || statementDay > 28)) throw new InvalidInputException("Statement day must be between 1 and 28.");
        if (dueDay != null && (dueDay < 1 || dueDay > 28)) throw new InvalidInputException("Due day must be between 1 and 28.");
        card.setCreditLimit(creditLimit);
        card.setStatementDay(statementDay);
        card.setDueDay(dueDay);
        return summarize(card);
    }

    private Account requireCard(UUID id) {
        Account a = accountService.getById(id);
        if (a.getSubType() != AccountSubType.CREDIT_CARD) {
            throw new InvalidInputException("'" + a.getName() + "' isn't a credit card.");
        }
        return a;
    }

    private CardSummaryDto summarize(Account card) {
        LocalDate today = LocalDate.now();
        BigDecimal outstanding = accountService.getBalance(card.getId());

        LocalDate lastStatement = null;
        LocalDate dueDate = null;
        if (card.getStatementDay() != null) {
            LocalDate thisMonths = today.withDayOfMonth(card.getStatementDay());
            lastStatement = thisMonths.isAfter(today) ? thisMonths.minusMonths(1) : thisMonths;
            if (card.getDueDay() != null) {
                LocalDate due = lastStatement.withDayOfMonth(card.getDueDay());
                dueDate = due.isAfter(lastStatement) ? due : due.plusMonths(1);
            }
        }

        BigDecimal bill;
        BigDecimal unbilled;
        if (lastStatement != null) {
            BigDecimal statementBalance = accountService.getBalanceAsOf(card.getId(), lastStatement).max(BigDecimal.ZERO);
            BigDecimal[] since = spendsAndPaymentsAfter(card.getId(), lastStatement);
            bill = statementBalance.subtract(since[1]).max(BigDecimal.ZERO);
            unbilled = since[0];
        } else {
            // No billing cycle set: treat everything owed as the bill.
            bill = outstanding.max(BigDecimal.ZERO);
            unbilled = BigDecimal.ZERO;
        }

        BigDecimal limit = card.getCreditLimit();
        BigDecimal available = limit != null ? limit.subtract(outstanding.max(BigDecimal.ZERO)) : null;
        Double utilization = (limit != null && limit.signum() > 0)
                ? outstanding.max(BigDecimal.ZERO).multiply(BigDecimal.valueOf(100)).divide(limit, 1, RoundingMode.HALF_UP).doubleValue()
                : null;
        boolean overdue = dueDate != null && today.isAfter(dueDate) && bill.signum() > 0;

        return new CardSummaryDto(card.getId(), card.getName(), outstanding, bill, unbilled, lastStatement, dueDate, overdue,
                limit, available, utilization, card.getStatementDay(), card.getDueDay(), card.getNotes());
    }

    /** [spends (credits), payments (debits)] on the card after [after], ignoring voided entries and their reversals. */
    private BigDecimal[] spendsAndPaymentsAfter(UUID cardId, LocalDate after) {
        Object[] row = (Object[]) em.createNativeQuery("""
                SELECT COALESCE(SUM(CASE WHEN jel.side = 'CREDIT' THEN jel.amount ELSE 0 END), 0),
                       COALESCE(SUM(CASE WHEN jel.side = 'DEBIT'  THEN jel.amount ELSE 0 END), 0)
                FROM journal_entry_lines jel
                JOIN journal_entries je ON je.id = jel.journal_entry_id
                WHERE jel.account_id = :card
                  AND je.date > :after
                  AND NOT (je.entry_type = 'ADJUSTMENT' AND je.description LIKE 'VOID — %')
                  AND NOT EXISTS (SELECT 1 FROM journal_entries v
                                  WHERE v.reference_id = je.id AND v.entry_type = 'ADJUSTMENT'
                                    AND v.description LIKE 'VOID — %')
                """)
                .setParameter("card", cardId)
                .setParameter("after", after)
                .getSingleResult();
        return new BigDecimal[]{toDecimal(row[0]), toDecimal(row[1])};
    }

    private static BigDecimal toDecimal(Object o) {
        return o instanceof BigDecimal b ? b : new BigDecimal(o.toString());
    }
}
