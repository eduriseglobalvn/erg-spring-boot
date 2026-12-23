-- PET (owner 24/12/2026: no correct answer is lost): answers that no egg could take wait here, at most 100, and the next bought
-- egg starts with them (PetEngine.fill).
ALTER TABLE student_pet ADD COLUMN IF NOT EXISTS answer_bank integer NOT NULL DEFAULT 0;
