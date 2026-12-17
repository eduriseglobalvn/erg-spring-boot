-- PET eggs (design board "Trứng PET", 16/12/2026; PetEngine): an egg has an element and a rarity (C 30, B 45, A 60, S 100 correct
-- answers), eggs are bought in the shop, and a second PET can rest. student_pet stays the companion or the egg before it; its first
-- egg keeps egg_rarity null (30 answers, then the free starter pick).
SELECT set_config('app.maintenance_mode', 'true', true);

ALTER TABLE student_pet
    ADD COLUMN IF NOT EXISTS egg_element varchar(8),
    ADD COLUMN IF NOT EXISTS egg_rarity varchar(1);

CREATE TABLE IF NOT EXISTS student_pet_egg (
    id          varchar(36)  NOT NULL PRIMARY KEY,
    tenant_id   varchar(255) NOT NULL,
    student_id  varchar(36)  NOT NULL,
    element     varchar(8)   NOT NULL,
    rarity      varchar(1)   NOT NULL,
    need        integer      NOT NULL,
    warmth      integer      NOT NULL DEFAULT 0,
    incubating  boolean      NOT NULL DEFAULT false,
    created_at  timestamp with time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_student_pet_egg_student ON student_pet_egg (tenant_id, student_id);
-- The correct answers go to one egg at a time.
CREATE UNIQUE INDEX IF NOT EXISTS uq_student_pet_egg_incubating ON student_pet_egg (tenant_id, student_id) WHERE incubating;

CREATE TABLE IF NOT EXISTS student_pet_rest (
    tenant_id   varchar(255) NOT NULL,
    student_id  varchar(36)  NOT NULL,
    species     varchar(16)  NOT NULL,
    name        varchar(40),
    growth      integer      NOT NULL DEFAULT 0,
    hatched_at  timestamp with time zone NOT NULL DEFAULT now(),
    fullness    integer      NOT NULL DEFAULT 100,
    sad         boolean      NOT NULL DEFAULT false,
    PRIMARY KEY (tenant_id, student_id)
);
-- Tenant-leading lookup for the policy contract (its table parser stops at the first ")", before the primary key).
CREATE INDEX IF NOT EXISTS idx_student_pet_rest_tenant ON student_pet_rest (tenant_id);

ALTER TABLE student_pet_egg ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_pet_egg_tenant_isolation ON student_pet_egg
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

ALTER TABLE student_pet_rest ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_pet_rest_tenant_isolation ON student_pet_rest
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- First eggs still unhatched restart from an empty PET ledger, so the next append refills them with the season's correct answers
-- (as V236 did). The streak and its rows stay: folded again under the streak rule of 17/12 a reward length could land on another
-- day and pay twice. Hatched PETs keep everything.
DELETE FROM student_pet_ledger l
USING student_pet p
WHERE p.tenant_id = l.tenant_id AND p.student_id = l.student_id AND p.hatched_at IS NULL AND p.left_at IS NULL
  AND l.kind <> 'STREAK';

UPDATE student_pet
SET warmth = 0, seeds = 0, sad = false, fullness = 100, hunger_day = NULL, hungry_days = 0,
    updated_at = now()
WHERE hatched_at IS NULL AND left_at IS NULL;

-- An egg that followed a lost PET becomes a random egg (60/28/10/2, elements as PetEngine.ELEMENTS) with the same share of its bar.
WITH rolled AS MATERIALIZED (
    SELECT tenant_id, student_id, random() * 100 AS r, random() AS e
    FROM student_pet WHERE left_at IS NOT NULL AND species IS NULL
), egg AS (
    SELECT tenant_id, student_id,
           CASE WHEN r < 60 THEN 'C' WHEN r < 88 THEN 'B' WHEN r < 98 THEN 'A' ELSE 'S' END AS rarity,
           CASE WHEN r < 60 THEN 30 WHEN r < 88 THEN 45 WHEN r < 98 THEN 60 ELSE 100 END AS need,
           CASE WHEN r < 60 THEN (ARRAY['gio', 'gio', 'dat', 'lua'])[1 + floor(e * 4)::int]
                WHEN r < 88 THEN (ARRAY['gio', 'dat', 'lua', 'nuoc'])[1 + floor(e * 4)::int]
                WHEN r < 98 THEN (ARRAY['gio', 'lua', 'lua', 'sam'])[1 + floor(e * 4)::int]
                ELSE (ARRAY['lua', 'lua', 'nuoc', 'nuoc', 'sam', 'anhsang'])[1 + floor(e * 6)::int] END AS element
    FROM rolled
)
UPDATE student_pet p
SET egg_element = egg.element, egg_rarity = egg.rarity,
    warmth = CASE WHEN p.hatched_at IS NULL THEN egg.need * least(p.warmth, 50) / 50 ELSE p.warmth END, updated_at = now()
FROM egg
WHERE egg.tenant_id = p.tenant_id AND egg.student_id = p.student_id;
