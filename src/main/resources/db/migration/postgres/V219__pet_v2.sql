-- PET v2 (design boards 08/12/2026, PetEngine): a hand-in streak, hunger by day and a PET that leaves after 3 hungry days.
-- Existing PETs keep their numbers (no history replay): fullness is frozen at the value it decayed to on read, and the new
-- day counters start today. The ledger stays final; STREAK and LEFT rows are new kinds, streak only fills on STREAK rows.
SELECT set_config('app.maintenance_mode', 'true', true);

ALTER TABLE student_pet
    ADD COLUMN IF NOT EXISTS streak       integer NOT NULL DEFAULT 0,
    -- Local (Asia/Ho_Chi_Minh) day of the last hand-in that counted for the streak.
    ADD COLUMN IF NOT EXISTS streak_day   date,
    -- The last local day whose hunger is settled (fullness -20 when it had open work).
    ADD COLUMN IF NOT EXISTS hunger_day   date,
    -- Days in a row with open work that ended at 0% fullness; 3 makes the PET leave.
    ADD COLUMN IF NOT EXISTS hungry_days  integer NOT NULL DEFAULT 0,
    -- The PET that left last, for the one-time "đã rời đi" dialog.
    ADD COLUMN IF NOT EXISTS left_species varchar(16),
    ADD COLUMN IF NOT EXISTS left_name    varchar(40),
    ADD COLUMN IF NOT EXISTS left_stage   integer,
    ADD COLUMN IF NOT EXISTS left_days    integer,
    ADD COLUMN IF NOT EXISTS left_at      timestamp with time zone;

ALTER TABLE student_pet_ledger ADD COLUMN IF NOT EXISTS streak integer;

UPDATE student_pet
SET fullness = GREATEST(0, fullness - FLOOR(EXTRACT(EPOCH FROM (now() - fed_at)) / 3600) * 20 / 24),
    hunger_day = CAST(timezone('Asia/Ho_Chi_Minh', now()) AS date),
    updated_at = now()
WHERE hatched_at IS NOT NULL AND fed_at IS NOT NULL;

UPDATE student_pet SET hunger_day = CAST(timezone('Asia/Ho_Chi_Minh', now()) AS date)
WHERE hatched_at IS NOT NULL AND hunger_day IS NULL;
