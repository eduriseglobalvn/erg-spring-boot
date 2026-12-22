-- The correct answers a self-study PET row (PRACTICE, PRACFIX) was written with. Rows from before this column keep NULL: those are the
-- ones the old code wrote as 0 for a hand-in without answer rows, and the only ones the PRACFIX top-up may repair.
ALTER TABLE student_pet_ledger ADD COLUMN IF NOT EXISTS correct integer;
