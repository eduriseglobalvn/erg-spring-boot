-- Every hatched PET is kept and the student picks which ones are on screen, two at most (owner 30/12/2026, StudentPetService).
-- student_pet stays the companion; the others move from student_pet_rest (one place) to student_pet_kept (any number).
-- student_pet_rest is left as it is, unread, so that a rollback of the app finds its rows; drop it in a later release.
SELECT set_config('app.maintenance_mode', 'true', true);

ALTER TABLE student_pet ADD COLUMN IF NOT EXISTS shown boolean NOT NULL DEFAULT true;

CREATE TABLE IF NOT EXISTS student_pet_kept (
    id          varchar(36)  NOT NULL PRIMARY KEY,
    tenant_id   varchar(255) NOT NULL,
    student_id  varchar(36)  NOT NULL,
    species     varchar(16)  NOT NULL,
    name        varchar(40),
    growth      integer      NOT NULL DEFAULT 0,
    hatched_at  timestamp with time zone NOT NULL DEFAULT now(),
    fullness    integer      NOT NULL DEFAULT 100,
    sad         boolean      NOT NULL DEFAULT false,
    shown       boolean      NOT NULL DEFAULT false
);
CREATE INDEX IF NOT EXISTS idx_student_pet_kept_student ON student_pet_kept (tenant_id, student_id);

ALTER TABLE student_pet_kept ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_pet_kept_tenant_isolation ON student_pet_kept
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- The resting PET keeps its name and growth, and joins the companion on screen.
INSERT INTO student_pet_kept (id, tenant_id, student_id, species, name, growth, hatched_at, fullness, sad, shown)
SELECT gen_random_uuid()::text, tenant_id, student_id, species, name, growth, hatched_at, fullness, sad, true
FROM student_pet_rest;

-- A species in the collection whose PET was released or left comes back at level 1, hidden: the collection now shows what is kept.
INSERT INTO student_pet_kept (id, tenant_id, student_id, species, hatched_at)
SELECT gen_random_uuid()::text, c.tenant_id, c.student_id, c.species, c.first_at
FROM student_pet_species c
WHERE NOT EXISTS (SELECT 1 FROM student_pet p WHERE p.tenant_id = c.tenant_id AND p.student_id = c.student_id AND p.species = c.species)
  AND NOT EXISTS (SELECT 1 FROM student_pet_rest r WHERE r.tenant_id = c.tenant_id AND r.student_id = c.student_id AND r.species = c.species);
