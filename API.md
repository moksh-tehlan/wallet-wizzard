# WalletWizzard REST API

Personal finance backend — double-entry bookkeeping, multi-user PostgreSQL RLS, JWT auth.  
Base URL (local): `http://localhost:8080`

## Auth

All endpoints require `Authorization: Bearer <token>` except `/api/auth/**`.

Tokens are HS256 JWTs, 24 h expiry.

### POST /api/auth/register
Body: `{ email, name, password (min 8 chars) }`  
Returns: `{ token, tokenType, expiresIn, userId, email, name }`

### POST /api/auth/login
Body: `{ email, password }`  
Returns: same as register

---

## Accounts

Chart of accounts. Types: `ASSET | LIABILITY | INCOME | EXPENSE | EQUITY`

| Method | Path | Description |
|--------|------|-------------|
| GET | /api/accounts | List all accounts with live balances. Query: `type`, `subType` |
| POST | /api/accounts | Create account. Body: `{ name, type, subType?, parentId?, notes? }` |
| GET | /api/accounts/{id} | Get account by ID |
| GET | /api/accounts/{id}/balance | Get balance. Query: `asOfDate?` |
| PATCH | /api/accounts/{id}/name | Rename. Query: `name` |
| PATCH | /api/accounts/{id}/notes | Update notes. Query: `notes` |
| DELETE | /api/accounts/{id} | Deactivate |
| POST | /api/accounts/{accountId}/participants | Add co-owner. Query: `personId`, `sharePercent`, `notes?` |
| GET | /api/accounts/{accountId}/participants | Get share summary |
| DELETE | /api/accounts/{accountId}/participants/{personId} | Remove participant |

---

## Transactions

Double-entry journal entries — the core ledger.

| Method | Path | Description |
|--------|------|-------------|
| POST | /api/transactions | Record a balanced journal entry |
| GET | /api/transactions | List. Query: `from?`, `to?`, `entryType?`, `accountId?`, `limit?` (default 50, max 500) |
| GET | /api/transactions/{id} | Get single entry with all debit/credit lines |
| POST | /api/transactions/{id}/void | Void (reverse) a transaction |

POST body:
```json
{
  "date": "2024-12-01",
  "description": "Groceries",
  "entryType": "EXPENSE",
  "merchant": "BigBasket",
  "lines": [
    { "accountId": "<expense-account-id>", "amount": 1500, "side": "DEBIT" },
    { "accountId": "<bank-account-id>", "amount": 1500, "side": "CREDIT" }
  ]
}
```

entryType values: `EXPENSE | INCOME | TRANSFER | LOAN_PAYMENT | SUBSCRIPTION | ADJUSTMENT`

---

## Debts

Track IOUs — money lent to or borrowed from people.

| Method | Path | Description |
|--------|------|-------------|
| POST | /api/debts | Create debt. Body: `{ personId, amount, direction, description?, date?, bankAccountId? }` |
| GET | /api/debts | List. Query: `direction?` (LENT/BORROWED), `personId?` |
| GET | /api/debts/{id} | Get debt detail |
| POST | /api/debts/{id}/settle | Settle. Query: `bankAccountId`, `amount`, `date?` |

---

## People

Contact book used across debts, loans, and groups.

| Method | Path | Description |
|--------|------|-------------|
| POST | /api/people | Create. Body: `{ name, phone?, notes? }` |
| GET | /api/people | List all |
| PUT | /api/people/{id} | Update. Body: `{ name, phone?, notes? }` |
| GET | /api/people/{id}/balance | Net balance owed by/to this person across loans |

---

## Loans

EMI schedules, installment tracking, shared liability splits (co-borrowers with % shares).

| Method | Path | Description |
|--------|------|-------------|
| POST | /api/loans | Create. Body: `{ name, principal, interestRate, bankAccountId?, notes? }` |
| GET | /api/loans | List all |
| GET | /api/loans/{id} | Get loan summary |
| POST | /api/loans/{id}/payment | Ad-hoc payment. Body: `{ loanId, amount, bankAccountId, date?, notes? }` |
| POST | /api/loans/{id}/schedule/generate | Generate EMI schedule. Query: `installments`, `firstDueDate` |
| GET | /api/loans/{id}/schedule | Get installment schedule |
| POST | /api/loans/{id}/schedule/{installmentId}/pay | Pay installment. Query: `bankAccountId`, `date?` |
| POST | /api/loans/{id}/auto-pay | Set default bank account. Query: `bankAccountId` |
| POST | /api/loans/{id}/participants | Add co-borrower. Query: `personId`, `sharePercent`, `notes?` |
| GET | /api/loans/{id}/participants | Get share summary |
| POST | /api/loans/{id}/participants/settle | Settle participant share. Query: `personId`, `amount` |
| GET | /api/loans/upcoming-payments | Due within N days. Query: `days` (default 30) |

---

## Investments

EPF, PPF, FD, Mutual Funds — portfolio with NAV refresh.

| Method | Path | Description |
|--------|------|-------------|
| POST | /api/investments | Create. Body: `{ name, type, amount, units?, nav?, maturityDate?, bankAccountId?, schemeCode? }` |
| GET | /api/investments | List portfolio. Query: `type?` |
| POST | /api/investments/{id}/contribute | Contribute. Query: `amount`, `units?`, `bankAccountId?` |
| POST | /api/investments/{id}/close | Close/redeem. Query: `bankAccountId`, `date?` |
| POST | /api/investments/{id}/auto-contribute | Set auto-contribute bank account. Query: `bankAccountId` |
| POST | /api/investments/refresh | Refresh NAV for all investments |
| GET | /api/investments/upcoming-maturities | Maturing within N days. Query: `days` (default 30) |
| GET | /api/investments/mutual-funds/search | Search MF schemes. Query: `query` |

Investment types: `EPF | PPF | FD | MUTUAL_FUND | STOCKS | GOLD | REAL_ESTATE | OTHER`

---

## Reports

| Method | Path | Description |
|--------|------|-------------|
| GET | /api/reports/cash-flow | Income vs expenses. Query: `from?`, `to?` |
| GET | /api/reports/net-worth | Total assets minus liabilities. Query: `asOf?` |
| GET | /api/reports/liquid-net-worth | Net worth excluding participant receivables |
| GET | /api/reports/spending/by-category | Spending by expense account. Query: `from?`, `to?` |
| GET | /api/reports/spending/by-merchant | Spending by merchant. Query: `from?`, `to?` |
| GET | /api/reports/monthly/{year}/{month} | Full monthly report |
| GET | /api/reports/monthly-trend | Last N months trend. Query: `months` (default 6) |
| GET | /api/reports/spending-averages | Avg monthly spend per category. Query: `months` (default 3) |
| GET | /api/reports/cash-flow-projection | Project N months ahead. Query: `months` (default 6) |
| GET | /api/reports/health-score | Financial health score 0–100 |
| GET | /api/reports/merchant-category-suggestion | Suggest category for merchant. Query: `merchant` |

---

## Subscriptions

| Method | Path | Description |
|--------|------|-------------|
| POST | /api/subscriptions | Create. Body: `{ name, amount, billingCycle?, nextBillingDate?, bankAccountId?, expenseAccountId?, notes? }` |
| GET | /api/subscriptions | List. Query: `status?` (ACTIVE/PAUSED/CANCELLED) |
| GET | /api/subscriptions/upcoming | Due within N days. Query: `days` (default 30) |
| POST | /api/subscriptions/{id}/pay | Record payment. Query: `date?` |
| PATCH | /api/subscriptions/{id}/status | Update status. Query: `status` |

billingCycle values: `MONTHLY | QUARTERLY | ANNUAL`

---

## Budgets

| Method | Path | Description |
|--------|------|-------------|
| PUT | /api/budgets/{accountId} | Set monthly budget. Query: `amount` |
| GET | /api/budgets | Budget status (actual vs budget). Query: `year?`, `month?` |
| DELETE | /api/budgets/{id} | Remove budget |

---

## Expense Groups

Split group expenses (trips, shared housing) with Splitwise-style settlement.

| Method | Path | Description |
|--------|------|-------------|
| POST | /api/groups | Create. Query: `name`, `notes?`. Body: `[personId, ...]` (optional initial members) |
| GET | /api/groups | List groups |
| POST | /api/groups/{id}/members | Add member. Query: `personId` |
| POST | /api/groups/{id}/expenses | Add expense. Query: `description`, `amount`, `paidByPersonId?`, `expenseAccountId?`, `bankAccountId?`, `date?` |
| GET | /api/groups/{id}/expenses | List expenses |
| GET | /api/groups/{id}/balance | Balance owed by/to each member |
| GET | /api/groups/{id}/settlement | Simplified minimum-transaction settlement plan |
| POST | /api/groups/{id}/settle/{personId} | Record settlement. Query: `bankAccountId`, `amount?`, `date?` |
| DELETE | /api/groups/{id}/expenses/{expenseId} | Delete an expense |
| DELETE | /api/groups/{id} | Delete group |

---

## Error Responses

All errors use RFC 9457 Problem Details format:
```json
{ "status": 400, "title": "Bad Request", "detail": "...", "instance": "/api/..." }
```

| Status | Meaning |
|--------|---------|
| 400 | Validation error or bad input |
| 404 | Resource not found |
| 409 | Duplicate (e.g. email already registered) |
| 422 | Unbalanced journal entry (debits ≠ credits) |

---

## Key Domain Concepts

- **Double-entry**: every transaction has debit lines and credit lines that must balance. ASSET/EXPENSE accounts increase on DEBIT; LIABILITY/INCOME/EQUITY increase on CREDIT.
- **RLS**: each user's data is fully isolated via PostgreSQL Row Level Security — no cross-user data leakage.
- **People**: a shared contact list used by debts, loan participants, and expense groups.
- **Shared liabilities**: a loan or account can have multiple participants (co-borrowers) each with a `sharePercent`. Their contributions are tracked and can be settled individually.
- **UUIDs**: all IDs are UUID v7 (time-ordered).
