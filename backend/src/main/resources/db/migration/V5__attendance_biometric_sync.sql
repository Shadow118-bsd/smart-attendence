-- FR-004 and BR-005. Snapshot the assigned shift and persist replay-safe results.
ALTER TABLE attendance_sessions
    ADD COLUMN scheduled_start_at TIMESTAMPTZ,
    ADD COLUMN scheduled_end_at TIMESTAMPTZ,
    ADD COLUMN break_policy VARCHAR(30) CHECK (break_policy IN ('NONE', 'FIXED_WINDOW', 'FLEXIBLE_DURATION')),
    ADD COLUMN fixed_break_start_at TIMESTAMPTZ,
    ADD COLUMN fixed_break_end_at TIMESTAMPTZ,
    ADD COLUMN heartbeat_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN last_event_at TIMESTAMPTZ,
    ADD COLUMN auto_closed_at TIMESTAMPTZ,
    ADD COLUMN status_before_auto_close VARCHAR(30) CHECK (status_before_auto_close IN
        ('PRESENT', 'ON_BREAK', 'TEMPORARILY_AWAY', 'OUT_OF_BOUNDS')),
    ADD CHECK ((scheduled_end_at IS NULL AND scheduled_start_at IS NULL) OR
        (scheduled_start_at IS NOT NULL AND scheduled_end_at IS NOT NULL AND scheduled_end_at > scheduled_start_at)),
    ADD CHECK ((fixed_break_start_at IS NULL AND fixed_break_end_at IS NULL AND break_policy IS DISTINCT FROM 'FIXED_WINDOW')
        OR (fixed_break_start_at IS NOT NULL AND fixed_break_end_at IS NOT NULL
            AND fixed_break_end_at > fixed_break_start_at AND break_policy = 'FIXED_WINDOW'));

CREATE UNIQUE INDEX attendance_one_live_session ON attendance_sessions(tenant_id, user_id)
    WHERE scheduled_end_at IS NOT NULL AND status IN ('PRESENT', 'ON_BREAK', 'TEMPORARILY_AWAY', 'OUT_OF_BOUNDS');
CREATE UNIQUE INDEX attendance_one_session_per_shift ON attendance_sessions(tenant_id, user_id, work_shift_id)
    WHERE scheduled_end_at IS NOT NULL;
CREATE INDEX attendance_due_sessions ON attendance_sessions(tenant_id, scheduled_end_at, id)
    WHERE status IN ('PRESENT', 'ON_BREAK', 'TEMPORARILY_AWAY', 'OUT_OF_BOUNDS') AND scheduled_end_at IS NOT NULL;

ALTER TABLE attendance_events
    ADD COLUMN device_id UUID,
    ADD COLUMN request_fingerprint BYTEA CHECK (octet_length(request_fingerprint) = 32),
    ADD COLUMN result_status VARCHAR(30) CHECK (result_status IN
        ('PRESENT', 'ON_BREAK', 'TEMPORARILY_AWAY', 'OUT_OF_BOUNDS', 'CHECKED_OUT', 'PENDING_CORRECTION')),
    ADD COLUMN event_state VARCHAR(30) CHECK (event_state IN
        ('PRESENT', 'ON_BREAK', 'TEMPORARILY_AWAY', 'OUT_OF_BOUNDS', 'CHECKED_OUT')),
    ADD COLUMN outcome VARCHAR(20) CHECK (outcome IN ('ACCEPTED', 'CHECKED_OUT', 'PENDING_REVIEW')),
    ADD CHECK (request_fingerprint IS NULL OR (device_id IS NOT NULL AND result_status IS NOT NULL AND outcome IS NOT NULL));

CREATE UNIQUE INDEX attendance_one_recorded_checkout ON attendance_events(tenant_id, session_id)
    WHERE event_type = 'CHECK_OUT' AND outcome IN ('CHECKED_OUT', 'PENDING_REVIEW');

-- FR-005. A correction may refer to the assigned shift without an existing session.
ALTER TABLE attendance_corrections
    ADD COLUMN work_shift_id UUID REFERENCES work_shifts(id),
    ADD COLUMN branch_id UUID REFERENCES branches(id),
    ADD COLUMN request_id UUID,
    ADD COLUMN reason_kind VARCHAR(24) CHECK (reason_kind IN ('EXPIRED_OFFLINE_SYNC', 'LOST_PREVIOUS_DEVICE', 'OTHER')),
    ADD COLUMN evidence_id UUID,
    ADD CHECK (request_id IS NULL OR (work_shift_id IS NOT NULL AND branch_id IS NOT NULL AND reason_kind IS NOT NULL
        AND (requested_check_in IS NOT NULL OR requested_check_out IS NOT NULL)
        AND (evidence_id IS NOT NULL OR reason_kind <> 'OTHER')));

CREATE UNIQUE INDEX attendance_correction_request ON attendance_corrections(tenant_id, user_id, request_id)
    WHERE request_id IS NOT NULL;
