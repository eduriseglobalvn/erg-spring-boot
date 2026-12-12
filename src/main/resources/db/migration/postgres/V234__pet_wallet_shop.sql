-- PET shop (owner 11/12/2026, WalletEngine): coins (xu) and gems (ngọc) a student earns by handing work in, the wearables
-- bought with them and what the PET wears. The ledger is final like student_rank_ledger; its id is the idempotency key
-- (StudentRankService.id of the hand-in), so a second append writes nothing.

CREATE TABLE IF NOT EXISTS student_wallet (
    tenant_id   varchar(255) NOT NULL,
    student_id  varchar(255) NOT NULL,
    coins       integer      NOT NULL DEFAULT 0 CHECK (coins >= 0),
    gems        integer      NOT NULL DEFAULT 0 CHECK (gems >= 0),
    -- Comma-separated WalletEngine.ITEMS keys the PET wears, one per slot.
    worn        varchar(255),
    updated_at  timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, student_id)
);

-- kind EARN (first hand-in), REDO (improving redo), STREAK (streak reward; correct = the streak length) or BUY (item, negative deltas).
CREATE TABLE IF NOT EXISTS student_wallet_ledger (
    id            varchar(36)  NOT NULL PRIMARY KEY,
    tenant_id     varchar(255) NOT NULL,
    student_id    varchar(255) NOT NULL,
    kind          varchar(8)   NOT NULL,
    assignment_id varchar(255),
    attempt_id    varchar(255),
    item          varchar(32),
    correct       integer,
    coins_delta   integer      NOT NULL DEFAULT 0,
    gems_delta    integer      NOT NULL DEFAULT 0,
    -- Local (Asia/Ho_Chi_Minh) day of the row; the daily cap sums EARN and REDO by it.
    day           date         NOT NULL,
    at            timestamp with time zone NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_student_wallet_ledger_student ON student_wallet_ledger (tenant_id, student_id, at DESC);

CREATE TABLE IF NOT EXISTS student_pet_item (
    tenant_id   varchar(255) NOT NULL,
    student_id  varchar(255) NOT NULL,
    item        varchar(32)  NOT NULL,
    bought_at   timestamp with time zone NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, student_id, item)
);

ALTER TABLE student_wallet ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_wallet_tenant_isolation ON student_wallet
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

ALTER TABLE student_wallet_ledger ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_wallet_ledger_tenant_isolation ON student_wallet_ledger
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

ALTER TABLE student_pet_item ENABLE ROW LEVEL SECURITY;
CREATE POLICY student_pet_item_tenant_isolation ON student_pet_item
    USING ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
    WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
           OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));

-- Tenant-leading lookups for the policy contract (its table parser stops at the first ")", before the primary key).
CREATE INDEX IF NOT EXISTS idx_student_wallet_tenant ON student_wallet (tenant_id);
CREATE INDEX IF NOT EXISTS idx_student_pet_item_tenant ON student_pet_item (tenant_id);
