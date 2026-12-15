-- SmartAttendance v2 — Migration V8: Module 2 Core Platform Schema, Integrity Constraints, Indexes & Audit Immutability
-- Additive & backward-compatible with V1..V7 (M3 biometrics, attendance & payroll)

-- 1. Ensure tenant-scoped unique keys on parent entities (idempotent with V7__payroll.sql) (BR-003)
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'branches'::regclass AND contype = 'u'
          AND pg_get_constraintdef(oid) IN ('UNIQUE (tenant_id, id)', 'UNIQUE (tenant_id,id)')
    ) THEN
        ALTER TABLE branches ADD CONSTRAINT uq_branches_tenant_id UNIQUE (tenant_id, id);
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'users'::regclass AND contype = 'u'
          AND pg_get_constraintdef(oid) IN ('UNIQUE (tenant_id, id)', 'UNIQUE (tenant_id,id)')
    ) THEN
        ALTER TABLE users ADD CONSTRAINT uq_users_tenant_id UNIQUE (tenant_id, id);
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'work_shifts'::regclass AND contype = 'u'
          AND pg_get_constraintdef(oid) IN ('UNIQUE (tenant_id, id)', 'UNIQUE (tenant_id,id)')
    ) THEN
        ALTER TABLE work_shifts ADD CONSTRAINT uq_work_shifts_tenant_id UNIQUE (tenant_id, id);
    END IF;
END $$;

-- 2. Branches coordinate & geofence bounds checks (FR-001)
DO $$
BEGIN
    ALTER TABLE branches
        ADD CONSTRAINT chk_branches_latitude CHECK (latitude >= -90.0 AND latitude <= 90.0),
        ADD CONSTRAINT chk_branches_longitude CHECK (longitude >= -180.0 AND longitude <= 180.0),
        ADD CONSTRAINT chk_branches_geofence_upper CHECK (geofence_radius_meters <= 5000);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

-- 3. Users tenant-safe branch FK & lookup indexes (BR-003, FR-008)
DO $$
BEGIN
    ALTER TABLE users
        ADD CONSTRAINT fk_users_branch_same_tenant
            FOREIGN KEY (tenant_id, default_branch_id) REFERENCES branches(tenant_id, id);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

CREATE INDEX IF NOT EXISTS idx_users_lower_email ON users (lower(email));
CREATE INDEX IF NOT EXISTS idx_users_tenant_branch ON users (tenant_id, default_branch_id);

-- 4. Device Binding 1:1 enforcement + EC P-256 SPKI public key storage (BR-001, FR-002)
ALTER TABLE user_devices
    ADD COLUMN IF NOT EXISTS public_key_spki TEXT;

DO $$
BEGIN
    ALTER TABLE user_devices
        ADD CONSTRAINT fk_user_devices_user_same_tenant
            FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id),
        ADD CONSTRAINT chk_user_devices_revoked_timestamp
            CHECK (status <> 'REVOKED' OR revoked_at IS NOT NULL);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_user_devices_one_active_per_user
    ON user_devices(tenant_id, user_id)
    WHERE status = 'ACTIVE';

CREATE INDEX IF NOT EXISTS idx_user_devices_device_lookup
    ON user_devices(tenant_id, user_id, device_id, status);

-- 5. Refresh Tokens active-session revocation index & tenant-safe FK (REQ-SEC-01)
DO $$
BEGIN
    ALTER TABLE refresh_tokens
        ADD CONSTRAINT fk_refresh_tokens_user_same_tenant
            FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user_active
    ON refresh_tokens(tenant_id, user_id)
    WHERE revoked = FALSE;

-- 6. Branch-scoped Shift Templates + Attendance Policy parameters (FR-003, M3 AttendanceContextPort)
ALTER TABLE shift_templates
    ADD COLUMN IF NOT EXISTS branch_id UUID REFERENCES branches(id),
    ADD COLUMN IF NOT EXISTS branch_type VARCHAR(20)
        CHECK (branch_type IN ('OFFICE', 'CAFE')),
    ADD COLUMN IF NOT EXISTS late_grace_minutes INTEGER CHECK (late_grace_minutes >= 0),
    ADD COLUMN IF NOT EXISTS early_leave_grace_minutes INTEGER CHECK (early_leave_grace_minutes >= 0),
    ADD COLUMN IF NOT EXISTS max_temp_out_minutes INTEGER CHECK (max_temp_out_minutes >= 0),
    ADD COLUMN IF NOT EXISTS required_work_minutes INTEGER CHECK (required_work_minutes >= 0);

DO $$
BEGIN
    ALTER TABLE shift_templates
        ADD CONSTRAINT fk_shift_templates_branch_same_tenant
            FOREIGN KEY (tenant_id, branch_id) REFERENCES branches(tenant_id, id),
        ADD CONSTRAINT chk_shift_templates_heartbeat_interval
            CHECK (heartbeat_interval_minutes > 0),
        ADD CONSTRAINT chk_shift_templates_fixed_break_window
            CHECK (break_policy <> 'FIXED_WINDOW' OR (break_start_time IS NOT NULL AND break_end_time IS NOT NULL));
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

CREATE INDEX IF NOT EXISTS idx_shift_templates_branch ON shift_templates(tenant_id, branch_id);

-- 7. Work Shifts tenant-safe FKs & branch-range index (BR-003, BR-007, TC-002)
DO $$
BEGIN
    ALTER TABLE work_shifts
        ADD CONSTRAINT fk_work_shifts_branch_same_tenant
            FOREIGN KEY (tenant_id, branch_id) REFERENCES branches(tenant_id, id),
        ADD CONSTRAINT fk_work_shifts_user_same_tenant
            FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

CREATE INDEX IF NOT EXISTS idx_work_shifts_branch_time
    ON work_shifts(tenant_id, branch_id, scheduled_start_at, scheduled_end_at);

-- 8. Shift Swaps table owned by scheduling (BR-007 Optimistic Locking + anti self-swap)
CREATE TABLE IF NOT EXISTS shift_swaps (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL REFERENCES organizations(id),
    work_shift_id   UUID NOT NULL REFERENCES work_shifts(id),
    requester_id    UUID NOT NULL REFERENCES users(id),
    target_user_id  UUID REFERENCES users(id),
    reason          TEXT NOT NULL,
    status          VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    version         BIGINT NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_shift_swaps_shift_same_tenant
        FOREIGN KEY (tenant_id, work_shift_id) REFERENCES work_shifts(tenant_id, id),
    CONSTRAINT fk_shift_swaps_requester_same_tenant
        FOREIGN KEY (tenant_id, requester_id) REFERENCES users(tenant_id, id),
    CONSTRAINT fk_shift_swaps_target_same_tenant
        FOREIGN KEY (tenant_id, target_user_id) REFERENCES users(tenant_id, id),
    CONSTRAINT chk_shift_swaps_no_self_swap
        CHECK (target_user_id IS NULL OR target_user_id <> requester_id)
);

CREATE INDEX IF NOT EXISTS idx_shift_swaps_tenant_shift ON shift_swaps(tenant_id, work_shift_id);
CREATE INDEX IF NOT EXISTS idx_shift_swaps_tenant_status ON shift_swaps(tenant_id, status);

-- 9. Notification reference & idempotent deduplication (M3 geofence & missing checkout notices)
ALTER TABLE notifications
    ADD COLUMN IF NOT EXISTS reference_id VARCHAR(120),
    ADD COLUMN IF NOT EXISTS dedupe_key VARCHAR(160);

DO $$
BEGIN
    ALTER TABLE notifications
        ADD CONSTRAINT fk_notifications_user_same_tenant
            FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS idx_notifications_dedupe
    ON notifications(tenant_id, user_id, dedupe_key)
    WHERE dedupe_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_notifications_ref_lookup
    ON notifications(tenant_id, user_id, type, reference_id)
    WHERE reference_id IS NOT NULL;

-- 10. HR Requests & Approval Logs integration fields + indexes (FR-005, BR-007)
ALTER TABLE hr_requests
    ADD COLUMN IF NOT EXISTS external_ref_id UUID,
    ADD COLUMN IF NOT EXISTS dedupe_key VARCHAR(160);

ALTER TABLE hr_requests
    DROP CONSTRAINT IF EXISTS hr_requests_request_type_check;

ALTER TABLE hr_requests
    ADD CONSTRAINT hr_requests_request_type_check
        CHECK (request_type IN (
            'LEAVE', 'OVERTIME', 'SHIFT_SWAP', 'CORRECTION', 'RESIGNATION',
            'FACE_REENROLLMENT', 'LATE_CHECKOUT_REVIEW', 'LOCKED_PERIOD_ADJUSTMENT'
        ));

DO $$
BEGIN
    ALTER TABLE hr_requests
        ADD CONSTRAINT fk_hr_requests_user_same_tenant
            FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS idx_hr_requests_dedupe
    ON hr_requests(tenant_id, dedupe_key)
    WHERE dedupe_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_hr_requests_tenant_user
    ON hr_requests(tenant_id, user_id, created_at DESC);

DO $$
BEGIN
    ALTER TABLE approval_logs
        ADD CONSTRAINT fk_approval_logs_approver_same_tenant
            FOREIGN KEY (tenant_id, approver_id) REFERENCES users(tenant_id, id);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

CREATE INDEX IF NOT EXISTS idx_approval_logs_request
    ON approval_logs(tenant_id, request_id, decided_at DESC);

-- 11. Evidence attachment ownership metadata (M3 AttendanceCorrectionWorkflow ownsEvidence / ownsPhoto)
CREATE TABLE IF NOT EXISTS evidence_attachments (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL REFERENCES organizations(id),
    user_id     UUID NOT NULL REFERENCES users(id),
    media_type  VARCHAR(20) NOT NULL CHECK (media_type IN ('PHOTO', 'DOCUMENT')),
    file_name   VARCHAR(200) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_evidence_attachments_user_same_tenant
        FOREIGN KEY (tenant_id, user_id) REFERENCES users(tenant_id, id)
);

CREATE INDEX IF NOT EXISTS idx_evidence_attachments_owner
    ON evidence_attachments(tenant_id, user_id, id);

-- 12. Database-level Immutable Audit Trail enforcement (BR-006: forbid UPDATE and DELETE on audit_logs)
CREATE INDEX IF NOT EXISTS idx_audit_logs_actor
    ON audit_logs(tenant_id, actor_id, created_at DESC);

CREATE OR REPLACE FUNCTION prevent_audit_logs_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is immutable (BR-006): % is forbidden', TG_OP;
END;
$$;

DROP TRIGGER IF EXISTS trg_audit_logs_immutable ON audit_logs;
CREATE TRIGGER trg_audit_logs_immutable
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW
    EXECUTE FUNCTION prevent_audit_logs_mutation();
