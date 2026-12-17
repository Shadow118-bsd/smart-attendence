-- Branch-level TEMP_OUT (temporary leave) limits: max count per shift & max minutes per trip.
ALTER TABLE branches
    ADD COLUMN IF NOT EXISTS max_temp_out_count INTEGER DEFAULT 2,
    ADD COLUMN IF NOT EXISTS max_temp_out_minutes INTEGER DEFAULT 15;

DO $$
BEGIN
    ALTER TABLE branches
        ADD CONSTRAINT chk_branches_max_temp_out_count
            CHECK (max_temp_out_count IS NULL OR max_temp_out_count >= 0),
        ADD CONSTRAINT chk_branches_max_temp_out_minutes
            CHECK (max_temp_out_minutes IS NULL OR max_temp_out_minutes > 0);
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;
