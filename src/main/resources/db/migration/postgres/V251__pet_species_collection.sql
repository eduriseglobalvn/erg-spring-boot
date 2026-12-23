-- The PET collection (owner 24/12/2026): every species a student ever hatched, kept after a release or a swap.
CREATE TABLE IF NOT EXISTS student_pet_species (
    tenant_id   varchar(255) NOT NULL,
    student_id  varchar(36)  NOT NULL,
    species     varchar(16)  NOT NULL,
    first_at    timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, student_id, species)
);
-- Tenant-leading lookup for the policy contract (its table parser stops at the first ")", before the primary key).
CREATE INDEX IF NOT EXISTS idx_student_pet_species_tenant ON student_pet_species (tenant_id);

ALTER TABLE student_pet_species ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_pet_species_tenant_isolation ON student_pet_species
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- What is still known: the companion, the resting PET and the PET that left last.
INSERT INTO student_pet_species (tenant_id, student_id, species, first_at)
SELECT tenant_id, student_id, species, coalesce(hatched_at, now()) FROM student_pet WHERE species IS NOT NULL
ON CONFLICT DO NOTHING;
INSERT INTO student_pet_species (tenant_id, student_id, species, first_at)
SELECT tenant_id, student_id, species, hatched_at FROM student_pet_rest
ON CONFLICT DO NOTHING;
INSERT INTO student_pet_species (tenant_id, student_id, species, first_at)
SELECT tenant_id, student_id, left_species, coalesce(left_at, now()) FROM student_pet WHERE left_species IS NOT NULL
ON CONFLICT DO NOTHING;
