-- Egg events: an admin event acts on rank XP (as before) or on the PET eggs; species only for EGG_SPECIES.
ALTER TABLE student_rank_event
    ADD COLUMN kind varchar(16) NOT NULL DEFAULT 'XP' CHECK (kind IN ('XP', 'EGG_LEGEND', 'EGG_SPEED', 'EGG_SPECIES')),
    ADD COLUMN species varchar(16),
    ADD CONSTRAINT ck_student_rank_event_species CHECK ((kind = 'EGG_SPECIES') = (species IS NOT NULL));

-- The EGG_LEGEND event running when the egg's rarity was rolled, for support. No foreign key: the event may be deleted.
ALTER TABLE student_pet_egg ADD COLUMN legend_event_id varchar(64);

-- expires_at is copied to notification_messages.expires_at when the campaign is sent.
ALTER TABLE notification_campaigns
    ADD COLUMN expires_at timestamp with time zone,
    ADD COLUMN show_banner boolean NOT NULL DEFAULT true;
