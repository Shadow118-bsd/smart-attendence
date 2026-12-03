-- SmartAttendance v2 — Initial Multi-Tenant PostgreSQL 16 Schema (Flyway V1)
-- Covers 7 Bounded Modules: identity_tenant, biometrics, scheduling, attendance, requests_approvals, payroll, audit_notifications

-- 1. IDENTITY & TENANT (Multi-Tenant + Multi-Branch + Device Binding)
CREATE TABLE organizations (
    id              UUID PRIMARY KEY,
    name            VARCHAR(150) NOT NULL,
    org_type        VARCHAR(20)  NOT NULL CHECK (org_type IN ('OFFICE', 'CAFE', 'HYBRID')),
    timezone        VARCHAR(50)  NOT NULL DEFAULT 'Asia/Ho_Chi_Minh',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE branches (
    id                       UUID PRIMARY KEY,
    tenant_id                UUID NOT NULL REFERENCES organizations(id),
    name                     VARCHAR(150) NOT NULL,
    address                  TEXT,
    latitude                 DOUBLE PRECISION NOT NULL,
    longitude                DOUBLE PRECISION NOT NULL,
    geofence_radius_meters   INTEGER NOT NULL DEFAULT 200 CHECK (geofence_radius_meters > 0),
    emergency_gps_only_mode  BOOLEAN NOT NULL DEFAULT FALSE,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_branches_tenant ON branches(tenant_id);

CREATE TABLE branch_wifi_aps (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL REFERENCES organizations(id),
    branch_id   UUID NOT NULL REFERENCES branches(id) ON DELETE CASCADE,
    ssid        VARCHAR(128) NOT NULL,
    bssid       VARCHAR(32)  NOT NULL,
    active      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (branch_id, bssid)
);
CREATE INDEX idx_branch_wifi_tenant ON branch_wifi_aps(tenant_id, branch_id);

CREATE TABLE users (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL REFERENCES organizations(id),
    default_branch_id UUID REFERENCES branches(id),
    employee_code     VARCHAR(50)  NOT NULL,
    full_name         VARCHAR(150) NOT NULL,
    email             VARCHAR(150) NOT NULL,
    password_hash     VARCHAR(255) NOT NULL,
    role              VARCHAR(30)  NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'HR', 'ACCOUNTANT', 'MANAGER', 'EMPLOYEE')),
    employment_type   VARCHAR(20)  NOT NULL CHECK (employment_type IN ('MONTHLY_FIXED', 'HOURLY_SHIFT')),
    active            BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, email),
    UNIQUE (tenant_id, employee_code)
);
CREATE INDEX idx_users_tenant ON users(tenant_id);

CREATE TABLE user_devices (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL REFERENCES organizations(id),
    user_id      UUID NOT NULL REFERENCES users(id),
    device_id    VARCHAR(128) NOT NULL,
    device_name  VARCHAR(150),
    status       VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'REVOKED')),
    bound_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    revoked_at   TIMESTAMPTZ
);
CREATE INDEX idx_user_devices_lookup ON user_devices(tenant_id, user_id, status);

CREATE TABLE refresh_tokens (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL REFERENCES organizations(id),
    user_id     UUID NOT NULL REFERENCES users(id),
    token_hash  VARCHAR(255) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked     BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. BIOMETRICS (Face Enrollment & Encrypted 1:1 Embedding)
CREATE TABLE face_profiles (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL REFERENCES organizations(id),
    user_id             UUID NOT NULL REFERENCES users(id),
    encrypted_embedding BYTEA NOT NULL,
    model_version       VARCHAR(50) NOT NULL,
    status              VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'REVOKED')),
    enrolled_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, user_id)
);

-- 3. SCHEDULING (Shift Templates, BreakPolicy, Split Shifts & Night Shifts)
CREATE TABLE shift_templates (
    id                         UUID PRIMARY KEY,
    tenant_id                  UUID NOT NULL REFERENCES organizations(id),
    name                       VARCHAR(120) NOT NULL,
    start_time                 TIME NOT NULL,
    end_time                   TIME NOT NULL,
    crosses_midnight           BOOLEAN NOT NULL DEFAULT FALSE,
    break_policy               VARCHAR(30) NOT NULL CHECK (break_policy IN ('NONE', 'FIXED_WINDOW', 'FLEXIBLE_DURATION')),
    break_start_time           TIME,
    break_end_time             TIME,
    max_break_minutes          INTEGER DEFAULT 0,
    heartbeat_enabled          BOOLEAN NOT NULL DEFAULT TRUE,
    heartbeat_interval_minutes INTEGER NOT NULL DEFAULT 3,
    created_at                 TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_shift_templates_tenant ON shift_templates(tenant_id);

CREATE TABLE work_shifts (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL REFERENCES organizations(id),
    branch_id           UUID NOT NULL REFERENCES branches(id),
    user_id             UUID NOT NULL REFERENCES users(id),
    shift_template_id   UUID REFERENCES shift_templates(id),
    scheduled_start_at  TIMESTAMPTZ NOT NULL,
    scheduled_end_at    TIMESTAMPTZ NOT NULL,
    status              VARCHAR(20) NOT NULL CHECK (status IN ('SCHEDULED', 'ACTIVE', 'COMPLETED', 'MISSED', 'CANCELLED')),
    version             BIGINT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (scheduled_end_at > scheduled_start_at)
);
CREATE INDEX idx_work_shifts_user_time ON work_shifts(tenant_id, user_id, scheduled_start_at);

-- 4. ATTENDANCE (Session-Anchored, Idempotent Events & Corrections)
CREATE TABLE attendance_sessions (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL REFERENCES organizations(id),
    client_session_id   UUID,
    work_shift_id       UUID REFERENCES work_shifts(id),
    branch_id           UUID NOT NULL REFERENCES branches(id),
    user_id             UUID NOT NULL REFERENCES users(id),
    status              VARCHAR(30) NOT NULL CHECK (status IN ('PRESENT', 'ON_BREAK', 'TEMPORARILY_AWAY', 'OUT_OF_BOUNDS', 'CHECKED_OUT', 'PENDING_CORRECTION')),
    check_in_at         TIMESTAMPTZ NOT NULL,
    check_out_at        TIMESTAMPTZ,
    worked_minutes      INTEGER NOT NULL DEFAULT 0,
    late_minutes        INTEGER NOT NULL DEFAULT 0,
    early_leave_minutes INTEGER NOT NULL DEFAULT 0,
    version             BIGINT NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, client_session_id)
);
CREATE INDEX idx_attendance_sessions_user ON attendance_sessions(tenant_id, user_id, check_in_at DESC);

CREATE TABLE attendance_events (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL REFERENCES organizations(id),
    session_id         UUID NOT NULL REFERENCES attendance_sessions(id),
    event_id           UUID NOT NULL,
    event_type         VARCHAR(30) NOT NULL CHECK (event_type IN ('CHECK_IN', 'CHECK_OUT', 'HEARTBEAT', 'BREAK_START', 'BREAK_END', 'TEMP_OUT', 'TEMP_IN')),
    client_timestamp   TIMESTAMPTZ NOT NULL,
    server_received_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    clock_skew_seconds INTEGER NOT NULL DEFAULT 0,
    evidence_json      JSONB NOT NULL,
    UNIQUE (tenant_id, event_id)
);
CREATE INDEX idx_attendance_events_session ON attendance_events(session_id, client_timestamp);

CREATE TABLE attendance_corrections (
    id                   UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL REFERENCES organizations(id),
    session_id           UUID REFERENCES attendance_sessions(id),
    user_id              UUID NOT NULL REFERENCES users(id),
    requested_check_in   TIMESTAMPTZ,
    requested_check_out  TIMESTAMPTZ,
    reason               TEXT NOT NULL,
    status               VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    version              BIGINT NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 5. REQUESTS & APPROVALS (Optimistic Locking)
CREATE TABLE hr_requests (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL REFERENCES organizations(id),
    user_id      UUID NOT NULL REFERENCES users(id),
    request_type VARCHAR(30) NOT NULL CHECK (request_type IN ('LEAVE', 'OVERTIME', 'SHIFT_SWAP', 'CORRECTION')),
    payload_json JSONB NOT NULL,
    status       VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    version      BIGINT NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_hr_requests_tenant_status ON hr_requests(tenant_id, status);

CREATE TABLE approval_logs (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL REFERENCES organizations(id),
    request_id  UUID NOT NULL REFERENCES hr_requests(id),
    approver_id UUID NOT NULL REFERENCES users(id),
    decision    VARCHAR(20) NOT NULL CHECK (decision IN ('APPROVED', 'REJECTED')),
    comment     TEXT,
    decided_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 6. PAYROLL (Dual-Mode: MONTHLY_FIXED vs HOURLY_SHIFT)
CREATE TABLE pay_policies (
    id                       UUID PRIMARY KEY,
    tenant_id                UUID NOT NULL REFERENCES organizations(id),
    name                     VARCHAR(120) NOT NULL,
    employment_type          VARCHAR(20) NOT NULL CHECK (employment_type IN ('MONTHLY_FIXED', 'HOURLY_SHIFT')),
    base_rate                NUMERIC(14, 2) NOT NULL CHECK (base_rate >= 0),
    ot_multiplier            NUMERIC(4, 2) NOT NULL DEFAULT 1.50,
    night_shift_multiplier   NUMERIC(4, 2) NOT NULL DEFAULT 1.30,
    grace_late_minutes       INTEGER NOT NULL DEFAULT 5,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE payroll_runs (
    id           UUID PRIMARY KEY,
    tenant_id    UUID NOT NULL REFERENCES organizations(id),
    period_start DATE NOT NULL,
    period_end   DATE NOT NULL,
    status       VARCHAR(20) NOT NULL CHECK (status IN ('DRAFT', 'LOCKED', 'PAID')),
    version      BIGINT NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE payslips (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL REFERENCES organizations(id),
    payroll_run_id   UUID NOT NULL REFERENCES payroll_runs(id),
    user_id          UUID NOT NULL REFERENCES users(id),
    regular_minutes  INTEGER NOT NULL DEFAULT 0,
    ot_minutes       INTEGER NOT NULL DEFAULT 0,
    night_minutes    INTEGER NOT NULL DEFAULT 0,
    gross_amount     NUMERIC(14, 2) NOT NULL DEFAULT 0,
    deduction_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
    net_amount       NUMERIC(14, 2) NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (payroll_run_id, user_id)
);

-- 7. IMMUTABLE 6-FIELD AUDIT LOGS & NOTIFICATIONS
CREATE TABLE audit_logs (
    id            UUID PRIMARY KEY,
    tenant_id     UUID NOT NULL REFERENCES organizations(id),
    actor_id      UUID,
    action        VARCHAR(80) NOT NULL,
    resource_type VARCHAR(80) NOT NULL,
    resource_id   VARCHAR(100) NOT NULL,
    result        VARCHAR(20) NOT NULL CHECK (result IN ('SUCCESS', 'DENIED', 'FAILED')),
    context_json  JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_audit_logs_tenant_time ON audit_logs(tenant_id, created_at DESC);

CREATE TABLE notifications (
    id         UUID PRIMARY KEY,
    tenant_id  UUID NOT NULL REFERENCES organizations(id),
    user_id    UUID NOT NULL REFERENCES users(id),
    type       VARCHAR(40) NOT NULL,
    title      VARCHAR(150) NOT NULL,
    body       TEXT NOT NULL,
    read_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_notifications_user ON notifications(tenant_id, user_id, created_at DESC);
