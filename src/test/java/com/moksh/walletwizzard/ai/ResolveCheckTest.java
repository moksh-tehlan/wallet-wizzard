package com.moksh.walletwizzard.ai;

import com.moksh.walletwizzard.dto.DebtSummary;
import com.moksh.walletwizzard.entity.Account;
import com.moksh.walletwizzard.entity.Person;
import com.moksh.walletwizzard.enums.AccountSubType;
import com.moksh.walletwizzard.enums.DebtDirection;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The model only proposes; these checks decide. Money's direction always wins. */
class ResolveCheckTest {
    private final Account bank = Account.builder().id(UUID.randomUUID()).name("HDFC Bank").subType(AccountSubType.BANK_ACCOUNT).build();
    private final Account sbi = Account.builder().id(UUID.randomUUID()).name("SBI Bank").subType(AccountSubType.BANK_ACCOUNT).build();
    private final Account food = Account.builder().id(UUID.randomUUID()).name("Food").subType(AccountSubType.EXPENSE_ACCOUNT).build();
    private final Account salary = Account.builder().id(UUID.randomUUID()).name("Salary").subType(AccountSubType.INCOME_ACCOUNT).build();
    private final Map<String, Account> byId = Map.of(bank.getId().toString(), bank, sbi.getId().toString(), sbi,
            food.getId().toString(), food, salary.getId().toString(), salary);
    private final UUID himanshu = UUID.randomUUID();
    private final DebtSummary iOwe = new DebtSummary(UUID.randomUUID(), himanshu, "Himanshu", DebtDirection.BORROWED, new BigDecimal("500"), new BigDecimal("500"), null, null);
    private final DebtSummary owedToMe = new DebtSummary(UUID.randomUUID(), himanshu, "Himanshu", DebtDirection.LENT, new BigDecimal("900"), new BigDecimal("900"), null, null);
    private final List<Person> people = List.of(Person.builder().id(himanshu).name("Himanshu").build());

    private AiDtos.Resolution check(AiDtos.Resolution m, boolean out) {
        var req = new AiDtos.ResolveRequest("x", new BigDecimal("100"), out ? "DEBIT" : "CREDIT", bank.getId(), null);
        return AiService.check(m, out, req, byId, List.of(iOwe, owedToMe), people);
    }

    private static AiDtos.Resolution r(String action, String cat, String other, String debt) {
        return new AiDtos.Resolution(action, "T", cat, other, debt, null, null, null);
    }

    @Test void moneyOutIsNeverIncome() {
        assertEquals("UNKNOWN", check(r("INCOME", salary.getId().toString(), null, null), true).action());
        assertEquals("UNKNOWN", check(r("EXPENSE", salary.getId().toString(), null, null), true).action()); // income category on a spend
        assertEquals("EXPENSE", check(r("EXPENSE", food.getId().toString(), null, null), true).action());
    }

    @Test void moneyInIsNeverAnExpense() {
        assertEquals("UNKNOWN", check(r("EXPENSE", food.getId().toString(), null, null), false).action());
        assertEquals("INCOME", check(r("INCOME", salary.getId().toString(), null, null), false).action());
    }

    @Test void debtsSettleOnlyInTheirDirection() {
        assertEquals("SETTLE_IOU", check(r("SETTLE_IOU", null, null, iOwe.id().toString()), true).action());      // you pay back what you owe
        assertEquals("UNKNOWN", check(r("SETTLE_IOU", null, null, owedToMe.id().toString()), true).action());    // you can't pay "their" debt
        assertEquals("SETTLE_IOU", check(r("SETTLE_IOU", null, null, owedToMe.id().toString()), false).action()); // they pay you back
        assertEquals("UNKNOWN", check(r("SETTLE_IOU", null, null, UUID.randomUUID().toString()), false).action()); // invented id
    }

    @Test void transfersNeedAnotherOfYourAccounts() {
        assertEquals("TRANSFER", check(r("TRANSFER", null, sbi.getId().toString(), null), true).action());
        assertEquals("UNKNOWN", check(r("TRANSFER", null, bank.getId().toString(), null), true).action());  // to itself
        assertEquals("UNKNOWN", check(r("TRANSFER", null, food.getId().toString(), null), true).action());  // a category isn't an account
    }
}
