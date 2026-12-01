ALTER TABLE timetable_version
    ADD COLUMN IF NOT EXISTS constraint_report JSONB;
