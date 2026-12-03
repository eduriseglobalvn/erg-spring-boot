-- Student PET (owner's rules 03/12/2026): graded hand-ins warm an egg, the hatched PET grows and gives an LP bonus (PetEngine).
-- Like the rank ledger it is final: StudentPetService appends the facts of StudentRankService.FACTS not written yet (stable ids)
-- and never rewrites a row. Fullness is cosmetic and decays on read from (fullness, fed_at).

CREATE TABLE IF NOT EXISTS student_pet (
    tenant_id   varchar(255) NOT NULL,
    student_id  varchar(36)  NOT NULL,
    warmth      smallint     NOT NULL DEFAULT 0,
    hatched_at  timestamp with time zone,
    -- PetEngine.SPECIES; chosen once after the hatch.
    species     varchar(16),
    name        varchar(40),
    growth      integer      NOT NULL DEFAULT 0,
    seeds       integer      NOT NULL DEFAULT 0,
    fullness    smallint     NOT NULL DEFAULT 100,
    fed_at      timestamp with time zone,
    sad         boolean      NOT NULL DEFAULT false,
    updated_at  timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, student_id)
);

-- kind SUBMIT or MISSED (one per assignment), or FEED (assignment_id NULL). bonus_pct: the LP bonus of that SUBMIT, read by the rank.
CREATE TABLE IF NOT EXISTS student_pet_ledger (
    id            varchar(36)  PRIMARY KEY,
    tenant_id     varchar(255) NOT NULL,
    student_id    varchar(36)  NOT NULL,
    assignment_id varchar(36),
    kind          varchar(8)   NOT NULL,
    score10       double precision,
    late          boolean      NOT NULL DEFAULT false,
    early         boolean      NOT NULL DEFAULT false,
    warmth_delta  smallint     NOT NULL DEFAULT 0,
    growth_delta  smallint     NOT NULL DEFAULT 0,
    seeds_delta   smallint     NOT NULL DEFAULT 0,
    bonus_pct     smallint     NOT NULL DEFAULT 0,
    at            timestamp with time zone NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_student_pet_ledger_fact
    ON student_pet_ledger (tenant_id, student_id, assignment_id, kind) WHERE assignment_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_student_pet_ledger_student ON student_pet_ledger (tenant_id, student_id, at);

ALTER TABLE student_pet ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_pet_tenant_isolation ON student_pet
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
ALTER TABLE student_pet_ledger ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_pet_ledger_tenant_isolation ON student_pet_ledger
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- Tenant-leading lookup for the policy contract (its table parser stops at the first ")", before the primary key).
CREATE INDEX IF NOT EXISTS idx_student_pet_tenant ON student_pet (tenant_id);
