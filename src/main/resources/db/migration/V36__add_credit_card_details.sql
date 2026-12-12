-- Credit cards need more than a balance: a limit and a billing cycle (statement + due day of month).
ALTER TABLE accounts ADD COLUMN credit_limit  NUMERIC(18, 2);
ALTER TABLE accounts ADD COLUMN statement_day SMALLINT CHECK (statement_day BETWEEN 1 AND 28);
ALTER TABLE accounts ADD COLUMN due_day       SMALLINT CHECK (due_day BETWEEN 1 AND 28);
