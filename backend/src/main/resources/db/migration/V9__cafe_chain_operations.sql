-- SmartAttendance v2 — Migration V9: Coffee Shop Chain Operations (CAFE)
-- Additive & backward-compatible with V1..V8; strictly preserves OFFICE & M3 modules.

-- 1. Branches: optional closing time for CAFE branches
ALTER TABLE branches
    ADD COLUMN IF NOT EXISTS closing_time TIME;

-- 2. Users: branch lock (1-branch binding), join approval status, hourly rate & display job title
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS branch_locked BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS join_status VARCHAR(20) NOT NULL DEFAULT 'APPROVED',
    ADD COLUMN IF NOT EXISTS hourly_rate NUMERIC(14, 2),
    ADD COLUMN IF NOT EXISTS job_title VARCHAR(100);

DO $$
BEGIN
    ALTER TABLE users
        ADD CONSTRAINT chk_users_join_status
            CHECK (join_status IN ('APPROVED', 'PENDING_APPROVAL', 'REJECTED')),
        ADD CONSTRAINT chk_users_hourly_rate_non_negative
            CHECK (hourly_rate IS NULL OR hourly_rate >= 0);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

-- 3. Work Shifts: split shift group linking 2 customizable segments on the same day
ALTER TABLE work_shifts
    ADD COLUMN IF NOT EXISTS split_group_id UUID;

CREATE INDEX IF NOT EXISTS idx_work_shifts_split_group
    ON work_shifts(tenant_id, split_group_id)
    WHERE split_group_id IS NOT NULL;

-- 4. Branch Invites (1-hour expiry, traceable creator MANAGER/OWNER)
CREATE TABLE IF NOT EXISTS branch_invites (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL REFERENCES organizations(id),
    branch_id         UUID NOT NULL REFERENCES branches(id),
    code              VARCHAR(24) NOT NULL UNIQUE,
    created_by        UUID NOT NULL REFERENCES users(id),
    requires_approval BOOLEAN NOT NULL DEFAULT TRUE,
    expires_at        TIMESTAMPTZ NOT NULL,
    revoked_at        TIMESTAMPTZ,
    status            VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'EXPIRED', 'REVOKED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_branch_invites_expiry CHECK (expires_at > created_at),
    CONSTRAINT fk_branch_invites_branch_same_tenant
        FOREIGN KEY (tenant_id, branch_id) REFERENCES branches(tenant_id, id),
    CONSTRAINT fk_branch_invites_creator_same_tenant
        FOREIGN KEY (tenant_id, created_by) REFERENCES users(tenant_id, id)
);

CREATE INDEX IF NOT EXISTS idx_branch_invites_branch_status
    ON branch_invites(tenant_id, branch_id, status, expires_at DESC);

-- 5. Member Join Logs (trace invited_by, approved_by, unlink history)
CREATE TABLE IF NOT EXISTS member_join_logs (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL REFERENCES organizations(id),
    user_id      UUID NOT NULL REFERENCES users(id),
    branch_id    UUID NOT NULL REFERENCES branches(id),
    invite_code  VARCHAR(24),
    invited_by   UUID REFERENCES users(id),
    approved_by  UUID REFERENCES users(id),
    status       VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'UNLINKED')),
    joined_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    unlinked_at  TIMESTAMPTZ,
    unlinked_by  UUID REFERENCES users(id),
    reason       TEXT,
    CONSTRAINT fk_member_join_logs_user_same_tenant
        FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT fk_member_join_logs_branch_same_tenant
        FOREIGN KEY (tenant_id, branch_id) REFERENCES branches(tenant_id, id)
);

CREATE INDEX IF NOT EXISTS idx_member_join_logs_branch_status
    ON member_join_logs(tenant_id, branch_id, status, joined_at DESC);
CREATE INDEX IF NOT EXISTS idx_member_join_logs_user
    ON member_join_logs(tenant_id, user_id, joined_at DESC);

-- 6. Branch Daily Revenues (OPEN -> LOCKED, overdue 3d/7d alert flags)
CREATE TABLE IF NOT EXISTS branch_daily_revenues (
    id             UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL REFERENCES organizations(id),
    branch_id      UUID NOT NULL REFERENCES branches(id),
    revenue_date   DATE NOT NULL,
    total_revenue  NUMERIC(16, 2) NOT NULL CHECK (total_revenue >= 0),
    order_count    INTEGER NOT NULL DEFAULT 0 CHECK (order_count >= 0),
    status         VARCHAR(20) NOT NULL CHECK (status IN ('OPEN', 'LOCKED')),
    alert_3d_sent  BOOLEAN NOT NULL DEFAULT FALSE,
    alert_7d_sent  BOOLEAN NOT NULL DEFAULT FALSE,
    note           TEXT,
    recorded_by    UUID NOT NULL REFERENCES users(id),
    locked_by      UUID REFERENCES users(id),
    locked_at      TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version        BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_branch_daily_revenues_day UNIQUE (tenant_id, branch_id, revenue_date),
    CONSTRAINT chk_branch_daily_revenues_locked_meta
        CHECK (status <> 'LOCKED' OR (locked_by IS NOT NULL AND locked_at IS NOT NULL)),
    CONSTRAINT fk_branch_daily_revenues_branch_same_tenant
        FOREIGN KEY (tenant_id, branch_id) REFERENCES branches(tenant_id, id),
    CONSTRAINT fk_branch_daily_revenues_recorder_same_tenant
        FOREIGN KEY (tenant_id, recorded_by) REFERENCES users(tenant_id, id)
);

CREATE INDEX IF NOT EXISTS idx_branch_daily_revenues_range
    ON branch_daily_revenues(tenant_id, branch_id, revenue_date DESC);

-- 7. Revenue Change Logs (append-only, immutable via DB trigger)
CREATE TABLE IF NOT EXISTS revenue_change_logs (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL REFERENCES organizations(id),
    revenue_id  UUID NOT NULL REFERENCES branch_daily_revenues(id),
    action      VARCHAR(32) NOT NULL CHECK (action IN (
        'CREATE', 'UPDATE_OPEN', 'LOCK', 'BLOCKED_EDIT_LOCKED',
        'EDIT_REQUESTED', 'EDIT_APPROVED', 'EDIT_REJECTED', 'ADJUSTMENT'
    )),
    old_value   NUMERIC(16, 2),
    new_value   NUMERIC(16, 2),
    reason      TEXT,
    actor_id    UUID NOT NULL REFERENCES users(id),
    approved_by UUID REFERENCES users(id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_revenue_change_logs_actor_same_tenant
        FOREIGN KEY (tenant_id, actor_id) REFERENCES users(tenant_id, id)
);

CREATE INDEX IF NOT EXISTS idx_revenue_change_logs_revenue
    ON revenue_change_logs(tenant_id, revenue_id, created_at DESC);

CREATE OR REPLACE FUNCTION prevent_revenue_change_logs_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'revenue_change_logs is immutable: % is forbidden', TG_OP;
END;
$$;

DROP TRIGGER IF EXISTS trg_revenue_change_logs_immutable ON revenue_change_logs;
CREATE TRIGGER trg_revenue_change_logs_immutable
    BEFORE UPDATE OR DELETE ON revenue_change_logs
    FOR EACH ROW
    EXECUTE FUNCTION prevent_revenue_change_logs_mutation();

-- 8. Revenue Edit Requests (ACCOUNTANT requests change on LOCKED revenue -> OWNER approves with mandatory reason)
CREATE TABLE IF NOT EXISTS revenue_edit_requests (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL REFERENCES organizations(id),
    revenue_id           UUID NOT NULL REFERENCES branch_daily_revenues(id),
    branch_id            UUID NOT NULL REFERENCES branches(id),
    requested_by         UUID NOT NULL REFERENCES users(id),
    proposed_revenue     NUMERIC(16, 2) NOT NULL CHECK (proposed_revenue >= 0),
    proposed_order_count INTEGER NOT NULL DEFAULT 0 CHECK (proposed_order_count >= 0),
    reason               TEXT NOT NULL,
    status               VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    decided_by           UUID REFERENCES users(id),
    decision_note        TEXT,
    decided_at           TIMESTAMPTZ,
    version              BIGINT NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_revenue_edit_requests_branch_same_tenant
        FOREIGN KEY (tenant_id, branch_id) REFERENCES branches(tenant_id, id),
    CONSTRAINT fk_revenue_edit_requests_requester_same_tenant
        FOREIGN KEY (tenant_id, requested_by) REFERENCES users(tenant_id, id)
);

CREATE INDEX IF NOT EXISTS idx_revenue_edit_requests_status
    ON revenue_edit_requests(tenant_id, status, created_at DESC);
