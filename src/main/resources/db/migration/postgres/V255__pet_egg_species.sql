-- The species inside an egg is drawn when the egg is bought or given, so an EGG_SPECIES event reaches every species of the rarity: at the
-- hatch only those of the egg's element were left, one for most eggs. Null (older and weekly eggs): drawn when opened.
ALTER TABLE student_pet_egg ADD COLUMN species varchar(16);
