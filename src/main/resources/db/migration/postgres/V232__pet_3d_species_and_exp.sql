-- PET 3D set (owner 11/12/2026, PetEngine): 18 new species replace the flat 20, and growth becomes EXP (score x 2 per hand-in)
-- with stages at 0/200/600/1400/2800/5000 instead of 0/40/140/340/640/1040.
-- Nobody loses a PET: growth keeps its stage and its share of the way to the next one; an old species with a 3D counterpart
-- becomes it; one without loses only the species, so the student picks again among the four common ones (name, EXP and seeds
-- stay; StudentPetService.choose keeps the name). Egg warmth is already 0..10 steps and stays. The ledger is final: old rows keep
-- the old growth scale.
SELECT set_config('app.maintenance_mode', 'true', true);

UPDATE student_pet
SET growth = CASE
        WHEN growth >= 1040 THEN 5000 + (growth - 1040)
        WHEN growth >= 640 THEN 2800 + (growth - 640) * 2200 / 400
        WHEN growth >= 340 THEN 1400 + (growth - 340) * 1400 / 300
        WHEN growth >= 140 THEN 600 + (growth - 140) * 800 / 200
        WHEN growth >= 40 THEN 200 + (growth - 40) * 400 / 100
        ELSE growth * 200 / 40
    END,
    species = CASE species
        WHEN 'owl' THEN 'cu' WHEN 'cat' THEN 'meo' WHEN 'rabbit' THEN 'tho' WHEN 'dog' THEN 'shiba'
        WHEN 'fox' THEN 'caotuyet' WHEN 'panda' THEN 'gautrucdo' WHEN 'deer' THEN 'huou'
        WHEN 'tiger' THEN 'hotrang' WHEN 'lion' THEN 'sutu' WHEN 'dragon' THEN 'ronglua'
    END,
    -- The PET that left is only shown once in a dialog; one without a counterpart shows as the common owl.
    left_species = CASE WHEN left_species IS NULL THEN NULL ELSE CASE left_species
        WHEN 'owl' THEN 'cu' WHEN 'cat' THEN 'meo' WHEN 'rabbit' THEN 'tho' WHEN 'dog' THEN 'shiba'
        WHEN 'fox' THEN 'caotuyet' WHEN 'panda' THEN 'gautrucdo' WHEN 'deer' THEN 'huou'
        WHEN 'tiger' THEN 'hotrang' WHEN 'lion' THEN 'sutu' WHEN 'dragon' THEN 'ronglua'
        ELSE 'cu'
    END END,
    updated_at = now();
