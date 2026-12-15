-- Existing V1 monetary columns are legacy only. Never populate them for encrypted rows.
ALTER TABLE users ADD UNIQUE (tenant_id,id);
ALTER TABLE branches ADD UNIQUE (tenant_id,id);
ALTER TABLE work_shifts ADD UNIQUE (tenant_id,id);
ALTER TABLE pay_policies ADD UNIQUE (tenant_id,id),
    ADD COLUMN version bigint NOT NULL DEFAULT 0 CHECK (version>=0),
    ADD COLUMN sealed bytea,
    ADD CHECK (sealed IS NULL OR base_rate=0);
ALTER TABLE payroll_runs ADD UNIQUE (tenant_id,id),
    ADD CHECK(period_end>=period_start);
ALTER TABLE payslips DROP CONSTRAINT payslips_payroll_run_id_user_id_key,
    ADD UNIQUE (tenant_id,user_id,id),
    ADD COLUMN period_start date, ADD COLUMN period_end date,
    ADD COLUMN version bigint NOT NULL DEFAULT 0,
    ADD COLUMN sealed bytea,
    ADD FOREIGN KEY (tenant_id,payroll_run_id) REFERENCES payroll_runs(tenant_id,id),
    ADD FOREIGN KEY (tenant_id,user_id) REFERENCES users(tenant_id,id),
    ADD CHECK (sealed IS NULL OR (period_start IS NOT NULL AND period_end IS NOT NULL AND period_end>=period_start
        AND gross_amount=0 AND net_amount=0 AND deduction_amount=0));
CREATE UNIQUE INDEX payroll_run_cycle ON payslips(tenant_id,payroll_run_id,user_id,period_start) NULLS NOT DISTINCT;
CREATE INDEX payroll_history ON payslips(tenant_id,user_id,period_end DESC);
CREATE TABLE payroll_assignments (
    tenant_id uuid NOT NULL, user_id uuid NOT NULL, policy_id uuid NOT NULL,
    valid_from date NOT NULL, valid_to date NOT NULL CHECK(valid_to>=valid_from),
    PRIMARY KEY(tenant_id,user_id,policy_id),
    FOREIGN KEY(tenant_id,user_id) REFERENCES users(tenant_id,id),
    FOREIGN KEY(tenant_id,policy_id) REFERENCES pay_policies(tenant_id,id)
);
CREATE INDEX payroll_assignment_dates ON payroll_assignments(tenant_id,user_id,valid_from,valid_to);
CREATE TABLE payroll_locked_days (
    tenant_id uuid NOT NULL, user_id uuid NOT NULL, work_date date NOT NULL, slip_id uuid NOT NULL,
    PRIMARY KEY(tenant_id,user_id,work_date),
    FOREIGN KEY(tenant_id,user_id,slip_id) REFERENCES payslips(tenant_id,user_id,id)
);
CREATE TABLE timesheets (
    id uuid PRIMARY KEY, tenant_id uuid NOT NULL, user_id uuid NOT NULL, slip_id uuid NOT NULL,
    branch_id uuid NOT NULL, shift_id uuid NOT NULL, work_date date NOT NULL,
    sealed bytea NOT NULL, version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY(tenant_id,user_id,slip_id) REFERENCES payslips(tenant_id,user_id,id),
    FOREIGN KEY(tenant_id,branch_id) REFERENCES branches(tenant_id,id),
    FOREIGN KEY(tenant_id,shift_id) REFERENCES work_shifts(tenant_id,id)
);
CREATE INDEX timesheet_period ON timesheets(tenant_id,user_id,work_date);
CREATE INDEX timesheet_shift ON timesheets(tenant_id,user_id,shift_id);
CREATE TABLE payroll_lines (
    id uuid PRIMARY KEY, tenant_id uuid NOT NULL, user_id uuid NOT NULL, slip_id uuid NOT NULL,
    sealed bytea NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY(tenant_id,user_id,slip_id) REFERENCES payslips(tenant_id,user_id,id)
);
CREATE TABLE payroll_receipts (
    tenant_id uuid NOT NULL, actor_id uuid NOT NULL, operation text NOT NULL, request_key uuid NOT NULL,
    fingerprint bytea NOT NULL, sealed bytea NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY(tenant_id,actor_id,operation,request_key),
    FOREIGN KEY(tenant_id,actor_id) REFERENCES users(tenant_id,id)
);
CREATE INDEX payroll_receipt_age ON payroll_receipts(created_at);
