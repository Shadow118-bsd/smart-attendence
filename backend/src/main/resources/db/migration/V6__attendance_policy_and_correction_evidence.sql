-- NULL on legacy sessions means the policy in effect at check-in is unknown.
ALTER TABLE attendance_sessions
    ADD COLUMN heartbeat_interval_minutes integer CHECK (heartbeat_interval_minutes > 0),
    ADD COLUMN late_grace_minutes integer CHECK (late_grace_minutes >= 0),
    ADD COLUMN early_leave_grace_minutes integer CHECK (early_leave_grace_minutes >= 0),
    ADD COLUMN max_break_minutes integer CHECK (max_break_minutes >= 0),
    ADD COLUMN max_temp_out_minutes integer CHECK (max_temp_out_minutes >= 0),
    ADD COLUMN required_work_minutes integer CHECK (required_work_minutes >= 0);

ALTER TABLE attendance_corrections
    ADD COLUMN notification_visible_at timestamptz,
    ADD COLUMN supplement_requested boolean NOT NULL DEFAULT false,
    ADD COLUMN supplied_check_in timestamptz,
    ADD COLUMN supplied_check_out timestamptz,
    ADD COLUMN decision_reason text,
    ADD COLUMN late_submission_reason text,
    ADD CONSTRAINT attendance_correction_tenant_id UNIQUE (tenant_id, id);

CREATE TABLE attendance_correction_evidence (
    tenant_id uuid NOT NULL,
    correction_id uuid NOT NULL,
    evidence_id uuid NOT NULL,
    PRIMARY KEY (tenant_id, correction_id, evidence_id),
    FOREIGN KEY (tenant_id, correction_id) REFERENCES attendance_corrections (tenant_id, id)
);

INSERT INTO attendance_correction_evidence (tenant_id, correction_id, evidence_id)
SELECT tenant_id, id, evidence_id FROM attendance_corrections WHERE evidence_id IS NOT NULL;

CREATE TABLE attendance_geofence_alerts (
    tenant_id uuid NOT NULL, id uuid NOT NULL, session_id uuid NOT NULL REFERENCES attendance_sessions(id),
    started_at timestamptz NOT NULL, last_outside_at timestamptz NOT NULL,
    signal_count bigint NOT NULL DEFAULT 1, ended_at timestamptz, PRIMARY KEY (tenant_id,id)
);
CREATE UNIQUE INDEX attendance_one_open_geofence_alert ON attendance_geofence_alerts(tenant_id,session_id)
    WHERE ended_at IS NULL;

-- Recover confirmed history from V5 receipts without emitting fresh notifications for old events.
WITH timeline AS (
    SELECT e.tenant_id, e.session_id, e.event_id, e.client_timestamp AS at,
           e.server_received_at, e.id, 1 AS tie_order,
           e.event_type = 'HEARTBEAT' AND coalesce(e.event_state,e.result_status) = 'OUT_OF_BOUNDS' AS outside
    FROM attendance_events e
    WHERE e.result_status IS NOT NULL AND e.outcome IS DISTINCT FROM 'PENDING_REVIEW'
    UNION ALL
    SELECT tenant_id,id,NULL,fixed_break_start_at,fixed_break_start_at,id,0,false
    FROM attendance_sessions
    WHERE fixed_break_start_at IS NOT NULL
      AND fixed_break_start_at BETWEEN check_in_at AND coalesce(check_out_at,last_event_at)
), segments AS (
    SELECT *, count(*) FILTER (WHERE outside IS NOT TRUE) OVER ordered AS segment,
           lead(at) OVER ordered AS next_at, lead(outside) OVER ordered AS next_outside
    FROM timeline
    WINDOW ordered AS (PARTITION BY tenant_id,session_id ORDER BY at,tie_order,server_received_at,id
                       ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW)
)
INSERT INTO attendance_geofence_alerts(tenant_id,id,session_id,started_at,last_outside_at,signal_count,ended_at)
SELECT tenant_id,(array_agg(event_id ORDER BY at,server_received_at,id))[1],session_id,
       min(at),max(at),count(*),max(next_at) FILTER (WHERE next_outside IS NOT TRUE)
FROM segments WHERE outside GROUP BY tenant_id,session_id,segment;

CREATE TABLE attendance_verified_intervals (
    forwarded boolean NOT NULL DEFAULT false,
    tenant_id uuid NOT NULL, decision_id uuid NOT NULL, alert_id uuid NOT NULL,
    session_id uuid NOT NULL REFERENCES attendance_sessions(id), approver_id uuid NOT NULL,
    started_at timestamptz NOT NULL, ended_at timestamptz NOT NULL CHECK (ended_at > started_at),
    PRIMARY KEY (tenant_id, decision_id), UNIQUE (tenant_id,alert_id),
    FOREIGN KEY (tenant_id,alert_id) REFERENCES attendance_geofence_alerts(tenant_id,id)
);

CREATE TABLE attendance_absence_confirmations (
    tenant_id uuid NOT NULL, work_shift_id uuid NOT NULL, user_id uuid NOT NULL, branch_id uuid NOT NULL,
    decision_id uuid NOT NULL, approver_id uuid NOT NULL, confirmed_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id,work_shift_id,user_id), UNIQUE (tenant_id,decision_id)
);

CREATE TABLE attendance_correction_notices (
    tenant_id uuid NOT NULL, user_id uuid NOT NULL, work_shift_id uuid NOT NULL,
    first_visible_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id,user_id,work_shift_id)
);
