-- V10: Track assigned_position per work shift (e.g. Barista, Phục vụ, Thu ngân, Bếp, Quản lý ca)
-- so managers assign explicit working stations per shift rather than relying solely on user job_title.
ALTER TABLE work_shifts
    ADD COLUMN IF NOT EXISTS assigned_position VARCHAR(64);

CREATE INDEX IF NOT EXISTS idx_work_shifts_tenant_branch_position
    ON work_shifts (tenant_id, branch_id, assigned_position);
