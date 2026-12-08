-- Student ids are UUIDs (36 chars) since the Postgres move; these V140/V141 tables kept the 24-char Mongo width, so every
-- rank recompute that unlocks a frame failed ("value too long for type character varying(24)") and the xp-v2 replay never
-- finished. Widening a varchar does not rewrite the table.
ALTER TABLE student_tier_week    ALTER COLUMN student_id TYPE varchar(36);
ALTER TABLE student_frame        ALTER COLUMN student_id TYPE varchar(36);
ALTER TABLE student_frame_choice ALTER COLUMN student_id TYPE varchar(36);
ALTER TABLE student_tier_seen    ALTER COLUMN student_id TYPE varchar(36);
ALTER TABLE student_badge        ALTER COLUMN student_id TYPE varchar(36);
