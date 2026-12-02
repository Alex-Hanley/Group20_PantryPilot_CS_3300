-- Expiry triage (MMF 2): an optional best-by date per item, and a snooze that hides the
-- item from the action queue until a date. Both are calendar dates with no time zone, so
-- the same date shows the same status wherever the pantry is opened. Existing items keep
-- null for both, which means "undated" and "not snoozed".
alter table items add column best_by date;
alter table items add column snoozed_until date;
