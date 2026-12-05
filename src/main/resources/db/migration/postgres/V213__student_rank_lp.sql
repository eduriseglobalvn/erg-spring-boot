-- Student rank with league points ("Rank" kiểu LMHT): replaces the weekly percentile tier (student_tier_week stays, unused).
-- The ledger is final: StudentRankService appends the first graded hand-ins and missed deadlines not written yet (stable ids)
-- and never rewrites a written row, so later LMS edits do not change past LP and a replay only fills gaps.
-- season_key: "2026-2027-HK1".

-- One row per student and season: the state after the last counted assignment. tier_key NULL: still in placement
-- (placement_sum: the scores of the placement games so far).
CREATE TABLE IF NOT EXISTS student_rank (
    tenant_id           varchar(255) NOT NULL,
    student_id          varchar(36)  NOT NULL,
    season_key          varchar(16)  NOT NULL,
    tier_key            varchar(8),
    division            smallint,
    lp                  integer      NOT NULL DEFAULT 0,
    placement_remaining smallint     NOT NULL DEFAULT 3,
    placement_sum       double precision NOT NULL DEFAULT 0,
    shield_remaining   smallint     NOT NULL DEFAULT 0,
    -- The student has seen every move up to this time (acknowledgeRankMove); kept across recomputes.
    moves_seen_until    timestamp with time zone,
    updated_at          timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, student_id, season_key)
);

CREATE INDEX IF NOT EXISTS idx_student_rank_season ON student_rank (tenant_id, season_key, tier_key);

-- The LP ledger: one row per counted assignment (kind SUBMIT or MISSED) plus the SEASON_RESET row.
-- reasons: "SUBMIT:5,LATE:-20".
CREATE TABLE IF NOT EXISTS student_rank_lp_change (
    id            varchar(36)  PRIMARY KEY,
    tenant_id     varchar(255) NOT NULL,
    student_id    varchar(36)  NOT NULL,
    season_key    varchar(16)  NOT NULL,
    assignment_id varchar(36),
    kind          varchar(16)  NOT NULL,
    delta         integer      NOT NULL,
    reasons       varchar(200) NOT NULL,
    lp_after      integer      NOT NULL,
    tier_key      varchar(8),
    division      smallint,
    at            timestamp with time zone NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_student_rank_lp_change_fact
    ON student_rank_lp_change (tenant_id, student_id, season_key, coalesce(assignment_id, ''), kind);
CREATE INDEX IF NOT EXISTS idx_student_rank_lp_change_student ON student_rank_lp_change (tenant_id, student_id, at);

-- Tier or division changes: PROMOTED, DEMOTED, PLACED.
CREATE TABLE IF NOT EXISTS student_rank_move (
    id            varchar(36)  PRIMARY KEY,
    tenant_id     varchar(255) NOT NULL,
    student_id    varchar(36)  NOT NULL,
    season_key    varchar(16)  NOT NULL,
    kind          varchar(16)  NOT NULL,
    from_key      varchar(8),
    from_division smallint,
    to_key        varchar(8)   NOT NULL,
    to_division   smallint,
    at            timestamp with time zone NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_student_rank_move_student ON student_rank_move (tenant_id, student_id, season_key, at);

-- The 15-minute sweep reads, per tenant, hand-ins and deadlines of the last days (StudentRankService.FACTS windows).
CREATE INDEX IF NOT EXISTS idx_lms_attempts_tenant_submitted ON lms_attempts (tenant_id, submitted_at);
CREATE INDEX IF NOT EXISTS idx_lms_assignments_tenant_due ON lms_assignments (tenant_id, due_at);

-- One row per tenant once the deploy replay of the current season ran; delete the rows to replay again.
CREATE TABLE IF NOT EXISTS student_rank_replay (
    tenant_id   varchar(255) NOT NULL,
    name        varchar(32)  NOT NULL,
    season_key  varchar(16)  NOT NULL,
    students    integer      NOT NULL,
    finished_at timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, name)
);

ALTER TABLE student_rank ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_rank_tenant_isolation ON student_rank
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
ALTER TABLE student_rank_lp_change ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_rank_lp_change_tenant_isolation ON student_rank_lp_change
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
ALTER TABLE student_rank_move ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_rank_move_tenant_isolation ON student_rank_move
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
ALTER TABLE student_rank_replay ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_rank_replay_tenant_isolation ON student_rank_replay
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- Tenant-leading lookup for the policy contract (its table parser stops at the first ")", before the keys above).
CREATE INDEX IF NOT EXISTS idx_student_rank_replay_tenant ON student_rank_replay (tenant_id);
