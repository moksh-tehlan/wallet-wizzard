-- Questions asked while on Pro or trial, counted apart from the Free plan's allowance (so a trial's questions
-- don't use up the free ones after it), for Pro's monthly fair-use limit.
ALTER TABLE plan_usage ADD COLUMN assistant_pro INT NOT NULL DEFAULT 0;
