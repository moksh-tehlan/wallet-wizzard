-- V36 created these as SMALLINT; the entity maps them to Integer and Hibernate's schema validation requires INTEGER.
ALTER TABLE accounts ALTER COLUMN statement_day TYPE INTEGER;
ALTER TABLE accounts ALTER COLUMN due_day       TYPE INTEGER;
