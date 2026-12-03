-- SmartAttendance v2 — Migration V2: Decouple Shift Patterns (6 models), Fair Pay Rules (BLLĐ 2019), and Resignation Requests

ALTER TABLE shift_templates
    ADD COLUMN shift_pattern VARCHAR(30) NOT NULL DEFAULT 'FIXED'
        CHECK (shift_pattern IN ('FIXED', 'ROTATING', 'SPLIT_SHIFT', 'MINI_SHIFT', 'OPEN_SHIFT', 'FLEXTIME')),
    ADD COLUMN min_rest_minutes_between_shifts INTEGER NOT NULL DEFAULT 480 CHECK (min_rest_minutes_between_shifts >= 0);

ALTER TABLE pay_policies
    ADD COLUMN rounding_rule VARCHAR(30) NOT NULL DEFAULT 'ACTUAL_MINUTES'
        CHECK (rounding_rule IN ('ACTUAL_MINUTES', 'ROUND_15_MIN', 'PER_SHIFT_FLAT')),
    ADD COLUMN weekend_multiplier NUMERIC(4, 2) NOT NULL DEFAULT 2.00,
    ADD COLUMN holiday_multiplier NUMERIC(4, 2) NOT NULL DEFAULT 3.00;

ALTER TABLE hr_requests
    DROP CONSTRAINT IF EXISTS hr_requests_request_type_check;

ALTER TABLE hr_requests
    ADD CONSTRAINT hr_requests_request_type_check
        CHECK (request_type IN ('LEAVE', 'OVERTIME', 'SHIFT_SWAP', 'CORRECTION', 'RESIGNATION'));
