-- Loan disbursements and new IOUs were recorded as OPENING_BALANCE, so clients labelled them
-- "Opening balance". They move money between a bank and a loan/receivable/payable account: TRANSFER.
-- A real opening balance always has a line on an equity account; anything without one is re-typed.

-- IOUs first: lead the description with who it's with ("Lent to Kabir — laptop repair"), matching new entries.
UPDATE journal_entries je
SET description = CASE dr.direction WHEN 'LENT' THEN 'Lent to ' ELSE 'Borrowed from ' END || p.name
                  || CASE WHEN je.description LIKE 'Lent to %' OR je.description LIKE 'Borrowed from %' THEN ''
                          ELSE ' — ' || je.description END
FROM journal_entry_lines l
JOIN debt_records dr ON dr.account_id = l.account_id
JOIN people p        ON p.id = dr.person_id
WHERE l.journal_entry_id = je.id
  AND je.entry_type = 'OPENING_BALANCE'
  AND NOT EXISTS (SELECT 1 FROM journal_entry_lines l2 JOIN accounts a ON a.id = l2.account_id
                  WHERE l2.journal_entry_id = je.id AND a.type = 'EQUITY');

UPDATE journal_entries je
SET entry_type = 'TRANSFER'
WHERE je.entry_type = 'OPENING_BALANCE'
  AND NOT EXISTS (SELECT 1 FROM journal_entry_lines l JOIN accounts a ON a.id = l.account_id
                  WHERE l.journal_entry_id = je.id AND a.type = 'EQUITY');
