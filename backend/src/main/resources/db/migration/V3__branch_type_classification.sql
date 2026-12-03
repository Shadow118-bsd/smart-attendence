-- SmartAttendance v2 — Migration V3: Branch Type Classification for HYBRID Multi-Branch Governance

ALTER TABLE branches
    ADD COLUMN branch_type VARCHAR(20) NOT NULL DEFAULT 'CAFE'
        CHECK (branch_type IN ('OFFICE', 'CAFE'));
