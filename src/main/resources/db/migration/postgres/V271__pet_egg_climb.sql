-- A rolled egg climbs through the rarities as it warms and no new egg tells its element (owner 30/12/2026, PetEngine.shownRarity).
-- Eggs already held keep the old rule: their student has seen the rarity and the element.
SELECT set_config('app.maintenance_mode', 'true', true);

ALTER TABLE student_pet_egg
    ADD COLUMN climbs boolean NOT NULL DEFAULT false,
    ADD COLUMN element_hidden boolean NOT NULL DEFAULT false;

-- Eggs hatch at 20, 30, 40 and 60 degrees instead of 30, 45, 60 and 100, the first one at 20 instead of 30 (PetEngine.NEED), those being
-- warmed too. What a full egg holds over its new need goes to the bank, so no degree is lost.
UPDATE student_pet_egg
SET need = CASE rarity WHEN 'C' THEN 20 WHEN 'B' THEN 30 WHEN 'A' THEN 40 ELSE 60 END;

WITH spare AS (
    SELECT tenant_id, student_id, sum(degrees) AS degrees
    FROM (
        SELECT tenant_id, student_id, warmth - need AS degrees FROM student_pet_egg WHERE warmth > need
        UNION ALL
        SELECT tenant_id, student_id, warmth - CASE egg_rarity WHEN 'B' THEN 30 WHEN 'A' THEN 40 WHEN 'S' THEN 60 ELSE 20 END
        FROM student_pet WHERE hatched_at IS NULL
    ) held
    WHERE degrees > 0
    GROUP BY tenant_id, student_id
)
UPDATE student_pet p
SET answer_bank = least(100, p.answer_bank + spare.degrees), updated_at = now()
FROM spare
WHERE spare.tenant_id = p.tenant_id AND spare.student_id = p.student_id;

UPDATE student_pet_egg SET warmth = need WHERE warmth > need;

UPDATE student_pet
SET warmth = CASE egg_rarity WHEN 'B' THEN 30 WHEN 'A' THEN 40 WHEN 'S' THEN 60 ELSE 20 END, hatched_at = now(), updated_at = now()
WHERE hatched_at IS NULL
  AND warmth >= CASE egg_rarity WHEN 'B' THEN 30 WHEN 'A' THEN 40 WHEN 'S' THEN 60 ELSE 20 END;
