-- FR-002, BR-001, BR-003, BR-005, BR-006
ALTER TABLE face_profiles
    ADD COLUMN revision BIGINT NOT NULL DEFAULT 1 CHECK (revision > 0),
    ADD COLUMN encryption_key_id VARCHAR(40);

CREATE TABLE biometric_captures (
    tenant_id      UUID NOT NULL,
    user_id        UUID NOT NULL,
    operation      VARCHAR(20) NOT NULL CHECK (operation IN ('ENROLL', 'CHECK_IN', 'CHECK_OUT', 'TEMP_OUT', 'TEMP_IN')),
    request_id     UUID NOT NULL,
    capture_id     UUID NOT NULL,
    device_id      UUID NOT NULL,
    proof_digest   BYTEA NOT NULL CHECK (octet_length(proof_digest) = 32),
    profile_id     UUID NOT NULL,
    model_version  VARCHAR(50) NOT NULL,
    enrolled_at    TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (tenant_id, user_id, operation, request_id),
    UNIQUE (tenant_id, user_id, capture_id),
    FOREIGN KEY (tenant_id, user_id) REFERENCES face_profiles(tenant_id, user_id)
);

CREATE TABLE biometric_reenrollment_grants (
    tenant_id        UUID NOT NULL,
    user_id          UUID NOT NULL,
    approval_id      UUID NOT NULL,
    approver_id      UUID NOT NULL REFERENCES users(id),
    profile_revision BIGINT NOT NULL CHECK (profile_revision > 0),
    approved_at      TIMESTAMPTZ NOT NULL,
    consumed_at      TIMESTAMPTZ CHECK (consumed_at >= approved_at),
    PRIMARY KEY (tenant_id, approval_id),
    FOREIGN KEY (tenant_id, user_id) REFERENCES face_profiles(tenant_id, user_id),
    CHECK (user_id <> approver_id)
);

CREATE UNIQUE INDEX biometric_single_pending_grant ON biometric_reenrollment_grants(tenant_id, user_id, profile_revision)
    WHERE consumed_at IS NULL;
